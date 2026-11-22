package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.subject.SeedType;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.contract.ActionLifecyclePort;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Gateway điều phối mỏng của module Chatbot:
 * - Luồng Online (Model khả dụng): điều phối qua {@link UnifiedAgentOrchestrator} (Tool Calling).
 * - Luồng Offline (không có Model hoặc fallback): phân tích trực tiếp trong hệ thống qua cùng lõi
 *   Vertical Entity Query Engine + Action Engine + Policy RAG Engine.
 * Mọi đường đều fill nội dung chuẩn duy nhất vào {@link CanonicalTurnBundle}.
 */
@Slf4j
@Service
public class PolicyChatService {

    private static final double SIMILARITY_THRESHOLD = 0.55;
    private static final int TOP_K = 3;

    private final PolicyEmbeddingService embeddingService;
    private ChatModelClient chatClient;
    private final PolicyRepository policyRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final QueryPlanExecutor queryPlanExecutor;

    @Autowired(required = false)
    private ChatConversationService chatConversationService;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    @Autowired(required = false)
    private GenericActionOrchestrator genericActionOrchestrator;

    @Autowired(required = false)
    private ActionLifecyclePort actionLifecyclePort;

    @Autowired(required = false)
    private UnifiedAgentOrchestrator unifiedAgentOrchestrator;

    @Value("${attendance.chatbot.agent-mode:auto}")
    private String agentMode = "auto";

    @Autowired
    public PolicyChatService(
            PolicyEmbeddingService embeddingService,
            @Autowired(required = false) ChatModelClientFactory chatModelClientFactory,
            PolicyRepository policyRepository,
            AuthenticatedUserService authenticatedUserService,
            @Autowired(required = false) QueryPlanExecutor queryPlanExecutor,
            @Autowired(required = false) UnifiedAgentOrchestrator unifiedAgentOrchestrator) {
        this.embeddingService = embeddingService;
        this.chatClient = chatModelClientFactory != null ? chatModelClientFactory.getClient() : null;
        this.policyRepository = policyRepository;
        this.authenticatedUserService = authenticatedUserService;
        this.queryPlanExecutor = queryPlanExecutor;
        this.unifiedAgentOrchestrator = unifiedAgentOrchestrator;
    }

    public PolicyChatService(
            PolicyEmbeddingService embeddingService,
            ChatModelClient chatClient,
            PolicyRepository policyRepository,
            AuthenticatedUserService authenticatedUserService,
            QueryPlanExecutor queryPlanExecutor) {
        this.embeddingService = embeddingService;
        this.chatClient = chatClient;
        this.policyRepository = policyRepository;
        this.authenticatedUserService = authenticatedUserService;
        this.queryPlanExecutor = queryPlanExecutor;
    }

    public PolicyChatService(
            PolicyEmbeddingService embeddingService,
            ChatModelClient chatClient,
            PolicyRepository policyRepository,
            AuthenticatedUserService authenticatedUserService) {
        this(embeddingService, chatClient, policyRepository, authenticatedUserService, null);
    }

    @Transactional
    public ChatResponse chat(ChatRequest request) {
        User owner = resolveCurrentUser();
        if (owner == null || owner.getId() == null || chatConversationService == null || conversationEntityMemory == null) {
            return chatInternal(request);
        }
        String conversationId = chatConversationService.open(request.getConversationId(), owner.getId());
        conversationEntityMemory.useConversation(conversationId);
        try {
            if (conversationEntityMemory.getSnapshot(owner.getId()).isEmpty()) {
                conversationEntityMemory.restore(owner.getId(), chatConversationService.loadFocus(conversationId, owner.getId()));
            }
            List<ChatTurnItem> history = chatConversationService.history(conversationId, owner.getId());
            conversationEntityMemory.setRecentTurns(owner.getId(), history);

            ChatResponse response = chatInternal(request);
            response.setConversationId(conversationId);
            chatConversationService.append(conversationId, owner.getId(), request.getMessage(), response.getReply());
            conversationEntityMemory.getSnapshot(owner.getId())
                    .ifPresent(focus -> chatConversationService.saveFocus(conversationId, owner.getId(), focus));
            return response;
        } finally {
            conversationEntityMemory.useConversation(null);
        }
    }

    private ChatResponse chatInternal(ChatRequest request) {
        String userMessage = request != null && request.getMessage() != null ? request.getMessage().trim() : "";
        if (userMessage.isBlank()) {
            return ChatResponse.builder()
                    .reply("Mình có thể giúp bạn tra cứu chấm công, quy chế hoặc thông tin công vụ. Bạn đang cần hỗ trợ việc gì?")
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .build();
        }

        String socialReply = ConversationReplyComposer.socialReply(userMessage);
        if (socialReply != null) {
            return ChatResponse.builder()
                    .reply(socialReply)
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .build();
        }

        User currentUser = resolveCurrentUser();
        String contactAdvice = resolveContactAdvice(currentUser);
        Set<Long> authorizedPolicyIds = resolveAuthorizedPolicyIds(currentUser);

        boolean forceOffline = "offline".equalsIgnoreCase(agentMode);

        // 1. LUỒNG ONLINE (Tool Calling): Model điều phối gọi các Tool của Core để fill CanonicalTurnBundle
        if (!forceOffline && unifiedAgentOrchestrator != null && unifiedAgentOrchestrator.isModelAvailable()) {
            Optional<ChatResponse> onlineResponse = unifiedAgentOrchestrator.runLoop(
                    userMessage, currentUser, authorizedPolicyIds, contactAdvice);
            if (onlineResponse.isPresent()) {
                return onlineResponse.get();
            }
            log.info("[POLICY_CHAT_GATEWAY] Online Tool Calling không trả kết quả, chuyển sang lõi Offline chuẩn.");
        }

        // 2. LUỒNG OFFLINE (In-System Core): Phân tích trực tiếp trên cùng lõi trục dọc -> CanonicalTurnBundle
        OfflineExecutionOutcome outcome = executeCanonicalOfflineTurnDetailed(userMessage, currentUser, authorizedPolicyIds, contactAdvice);
        CanonicalTurnBundle bundle = outcome.bundle();

        if (!bundle.hasDataOrPolicyOrAction() || bundle.canonicalReply() == null || bundle.canonicalReply().isBlank()) {
            boolean policyQuestion = userMessage.matches("(?iu).*(?:quy chế|quy định|nội quy|chính sách|điều khoản|quy che|quy dinh|noi quy|chinh sach|dieu khoan).*");
            String fallbackReply = policyQuestion
                    ? "Mình chưa tìm được quy định phù hợp để trả lời chắc chắn. Bạn có thể nêu rõ vấn đề hoặc tên quy chế muốn hỏi không?"
                    : "Mình chưa có đủ thông tin để trả lời câu này. Mình có thể giúp tra cứu chấm công, quy chế và thông tin công vụ; bạn đang cần hỗ trợ vấn đề nào?";
            return ChatResponse.builder()
                    .reply(fallbackReply)
                    .fallback(true)
                    .contactAdvice(contactAdvice)
                    .sources(Collections.emptyList())
                    .build();
        }

        // 3. Nếu Online nhưng không có UnifiedAgentOrchestrator (chế độ direct model refiner):
        //    Model chỉ căn chỉnh lại văn phong từ bundle.canonicalReply() cho các câu không phải trạng thái tất định
        //    (không bao giờ cho Model viết lại CLARIFICATION, DATA_CONFLICT, danh bạ công vụ hoặc dữ liệu riêng tư người khác).
        if (!forceOffline && !outcome.deterministicOnly()
                && chatClient != null && chatClient.isAvailable() && bundle.actionEnvelope() == null) {
            String refined = refineWithModel(userMessage, bundle);
            if (refined != null && !refined.isBlank()) {
                return ChatResponse.builder()
                        .reply(refined)
                        .fallback(false)
                        .actionDraft(bundle.actionDraft())
                        .sources(bundle.sources())
                        .contactAdvice(bundle.contactAdvice())
                        .build();
            }
        }

        return bundle.toChatResponse(false);
    }

    private record OfflineExecutionOutcome(CanonicalTurnBundle bundle, boolean deterministicOnly) {}

    /**
     * Lõi phân tích Offline tất định trong hệ thống: chạy tuần tự Action Engine, Vertical Entity Query Engine
     * và Policy RAG Engine rồi lắp ghép {@link CanonicalTurnBundle} chuẩn duy nhất.
     */
    public CanonicalTurnBundle executeCanonicalOfflineTurn(
            String userMessage,
            User currentUser,
            Set<Long> authorizedPolicyIds,
            String contactAdvice) {
        return executeCanonicalOfflineTurnDetailed(userMessage, currentUser, authorizedPolicyIds, contactAdvice).bundle();
    }

    private OfflineExecutionOutcome executeCanonicalOfflineTurnDetailed(
            String userMessage,
            User currentUser,
            Set<Long> authorizedPolicyIds,
            String contactAdvice) {

        // A. Action Lifecycle Engine (Schema-Driven State Machine)
        ActionLifecyclePort lifecyclePort = resolveActionLifecyclePort();
        if (lifecyclePort != null) {
            Optional<ActionStateEnvelope> stateOpt = lifecyclePort.evaluateTurn(userMessage, currentUser, contactAdvice);
            if (stateOpt.isPresent()) {
                ActionStateEnvelope state = stateOpt.get();
                return new OfflineExecutionOutcome(
                        ConversationReplyComposer.buildCanonicalBundle(
                                Collections.emptyList(),
                                state,
                                Collections.emptyList(),
                                Collections.emptyList(),
                                state.draft(),
                                contactAdvice
                        ),
                        true
                );
            }
        }

        boolean hasBusinessOrDataKeyword = containsBusinessOrDataKeyword(userMessage);
        boolean isPurePolicyOrHypothetical = isPurePolicyOrHypothetical(userMessage);
        boolean hasPendingDisambiguation = conversationEntityMemory != null && currentUser != null
                && conversationEntityMemory.getPendingDisambiguation(currentUser.getId()).isPresent();

        List<String> databaseFactBlocks = new ArrayList<>();
        QueryPlanExecutor.ExecutionResult queryExecution = null;

        // B. Vertical Entity Query Engine (EntityType -> AttributeKey + TimeWindow + RBAC)
        if ((hasBusinessOrDataKeyword || hasPendingDisambiguation)
                && !isPurePolicyOrHypothetical
                && queryPlanExecutor != null && currentUser != null) {
            try {
                queryExecution = queryPlanExecutor.execute(userMessage, currentUser);
            } catch (Exception e) {
                log.warn("[CANONICAL_OFFLINE] QueryPlanExecutor bỏ qua do lỗi: {}", e.getMessage());
            }
        }

        if (queryExecution != null && queryExecution.status() != QueryPlanExecutor.ResolutionStatus.ANSWER) {
            String specialReply = ConversationReplyComposer.compose(queryExecution);
            return new OfflineExecutionOutcome(
                    ConversationReplyComposer.buildCanonicalBundle(
                            specialReply != null ? List.of(specialReply) : Collections.emptyList(),
                            null,
                            Collections.emptyList(),
                            Collections.emptyList(),
                            null,
                            contactAdvice
                    ),
                    true
            );
        }

        if (queryExecution != null && queryExecution.renderedAnswer() != null && !queryExecution.renderedAnswer().isBlank()) {
            String composed = ConversationReplyComposer.compose(queryExecution);
            if (composed != null && !composed.isBlank()) {
                databaseFactBlocks.add(composed);
            }
        }

        // C. Policy RAG Engine (dùng cùng ConversationReplyComposer.formatPolicyChunks với PolicySearchTool)
        List<String> policyChunkBlocks = Collections.emptyList();
        List<ChatResponse.SourceItem> sourceItems = Collections.emptyList();

        boolean authoritativeDbOnly = isAuthoritativeDbOnlyQuery(queryExecution, userMessage);
        if (!authoritativeDbOnly && embeddingService != null && (hasBusinessOrDataKeyword || databaseFactBlocks.isEmpty())) {
            String searchQuery = buildNeutralRagQuery(userMessage);
            List<PolicyEmbeddingService.ScoredChunk> relevantChunks = embeddingService.searchRelevantChunks(
                    searchQuery, authorizedPolicyIds, TOP_K, SIMILARITY_THRESHOLD);
            if (relevantChunks.isEmpty() && !searchQuery.equals(userMessage)) {
                relevantChunks = embeddingService.searchRelevantChunks(
                        userMessage, authorizedPolicyIds, TOP_K, SIMILARITY_THRESHOLD);
            }
            if (!relevantChunks.isEmpty()) {
                Map<Long, Policy> policyMap = policyRepository != null
                        ? policyRepository.findAllById(
                                relevantChunks.stream().map(PolicyEmbeddingService.ScoredChunk::getPolicyId).collect(Collectors.toSet()))
                                .stream().collect(Collectors.toMap(Policy::getId, p -> p))
                        : Collections.emptyMap();
                ConversationReplyComposer.FormattedPolicyResult formatted =
                        ConversationReplyComposer.formatPolicyChunks(relevantChunks, policyMap);
                policyChunkBlocks = formatted.chunkBlocks();
                sourceItems = formatted.sources();
            }
        }

        return new OfflineExecutionOutcome(
                ConversationReplyComposer.buildCanonicalBundle(
                        databaseFactBlocks,
                        null,
                        policyChunkBlocks,
                        sourceItems,
                        null,
                        contactAdvice
                ),
                authoritativeDbOnly
        );
    }

    private String refineWithModel(String userMessage, CanonicalTurnBundle bundle) {
        try {
            String systemInstruction = """
                    Bạn là Trợ lý AI Chấm công & Nhân sự nội bộ. Trả lời bằng tiếng Việt ngắn gọn, lịch sự, tự nhiên.
                    Ngày hiện tại: %s.
                    NGUYÊN TẮC BẮT BUỘC:
                    1. Chỉ căn chỉnh lại văn phong dựa trên DỮ KIỆN CHUẨN (GROUND TRUTH) bên dưới; tuyệt đối không bịa thêm hoặc lược bỏ bất kỳ sự thật, con số, tên văn bản hay ngày hiệu lực nào.
                    2. Nếu câu hỏi người dùng chứa giả định/con số sai lệch với Ground Truth, hãy đính chính rõ ràng.
                    3. Dùng cụm "thời gian linh hoạt đầu giờ" thay cho "thời gian ân hạn".
                    """.formatted(LocalDate.now());
            String userPrompt = "Câu hỏi của người dùng: " + userMessage
                    + "\n\n=== DỮ KIỆN CHUẨN TỪ HỆ THỐNG (GROUND TRUTH) ===\n"
                    + bundle.canonicalReply();
            return chatClient.generateResponse(systemInstruction, userPrompt);
        } catch (Exception e) {
            log.warn("[POLICY_CHAT_GATEWAY] Model refiner lỗi, trả nguyên bản canonicalReply: {}", e.getMessage());
            return null;
        }
    }

    private ActionLifecyclePort resolveActionLifecyclePort() {
        return actionLifecyclePort != null ? actionLifecyclePort : genericActionOrchestrator;
    }

    private boolean containsBusinessOrDataKeyword(String userMessage) {
        return userMessage.matches(
                "(?iu).*(?:chấm công|check[- ]?in|check[- ]?out|đi muộn|về sớm|ca làm|lịch làm|phân ca|đổi ca|đăng ký ca|nghỉ phép|phép năm|ngày phép|lương|bảng lương|phiếu lương|tăng ca|ot|làm thêm|giải trình|đơn|quy chế|quy định|nội quy|chính sách|phúc lợi|chế độ|điều khoản|thủ tục|phòng ban|phòng |chi nhánh|trụ sở|trưởng phòng|quản lý|giám đốc|nhân viên|nhân sự|danh bạ|danh sách|bao nhiêu|mấy|quân số|chức năng|nhiệm vụ|địa chỉ|hôm qua|ngày mai|tuần|tháng|năm|202\\d|\\d{1,2}/\\d{1,2}).*"
        );
    }

    private boolean isPurePolicyOrHypothetical(String userMessage) {
        return userMessage.matches("(?iu).*(?:quy định|quy chế|nội quy|chính sách|phúc lợi|chế độ|điều khoản|hướng dẫn|nếu như|giả sử|lỡ như).*")
                && !userMessage.matches("(?iu).*(?:danh sách|nhân viên|của tôi|của mình|hôm nay tôi|tôi đã|quân số|ai làm|ai đi muộn).*");
    }

    private boolean isAuthoritativeDbOnlyQuery(QueryPlanExecutor.ExecutionResult execution, String userMessage) {
        if (execution == null || execution.plan() == null
                || execution.renderedAnswer() == null || execution.renderedAnswer().isBlank()) {
            return false;
        }
        boolean asksPolicy = userMessage.matches("(?iu).*(?:quy định|quy chế|nội quy|chính sách|phạt|chế độ|phúc lợi|điều khoản|nếu như|giả sử).*");
        if (asksPolicy) {
            return false;
        }
        var plan = execution.plan();
        boolean nonSelfSeed = plan.subjectPipeline() != null
                && plan.subjectPipeline().seed() != null
                && plan.subjectPipeline().seed().type() != SeedType.SELF;
        List<AttributeKey> projectedAttrs = plan.projections() != null
                ? plan.projections().stream()
                        .map(com.attendance.module.chatbot.engine.logic.ProjectionClause::attribute)
                        .filter(Objects::nonNull)
                        .toList()
                : Collections.emptyList();
        boolean hasProtectedAttr = projectedAttrs.stream().anyMatch(AttributeKey::isProtected);
        boolean allPublicDir = !projectedAttrs.isEmpty()
                && projectedAttrs.stream().allMatch(AttributeKey::isPublic);
        return (nonSelfSeed && hasProtectedAttr) || allPublicDir;
    }

    private String buildNeutralRagQuery(String userMessage) {
        String lower = userMessage.toLowerCase(Locale.ROOT);
        if (lower.contains("muộn") || lower.contains("phạt") || lower.contains("check in") || lower.contains("check-in")) {
            return userMessage + " quy định thời gian làm việc, thời gian linh hoạt đầu ca, check-in đúng giờ và mức tiền phạt khi đi muộn";
        }
        return userMessage;
    }

    private User resolveCurrentUser() {
        try {
            return authenticatedUserService != null ? authenticatedUserService.getCurrentUser() : null;
        } catch (Exception e) {
            log.debug("Could not resolve authenticated user for chatbot: {}", e.getMessage());
            return null;
        }
    }

    private String resolveContactAdvice(User currentUser) {
        if (currentUser == null) {
            return "Vui lòng liên hệ Phòng Nhân sự để được hỗ trợ thêm.";
        }
        Department dept = currentUser.getDepartmentEntity();
        if (dept != null && dept.getManager() != null && !Objects.equals(dept.getManager().getId(), currentUser.getId())) {
            User manager = dept.getManager();
            String email = manager.getEmail() != null ? " (" + manager.getEmail() + ")" : "";
            return "Bạn có thể liên hệ Trưởng phòng " + manager.getFullName() + email + " hoặc Phòng Nhân sự.";
        }
        return "Bạn có thể liên hệ Phòng Nhân sự để được hỗ trợ thêm.";
    }

    private Set<Long> resolveAuthorizedPolicyIds(User currentUser) {
        if (policyRepository == null) {
            return Collections.emptySet();
        }
        List<Policy> activePolicies = policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc();
        if (activePolicies == null || activePolicies.isEmpty()) {
            return Collections.emptySet();
        }
        String role = currentUser != null && currentUser.getRole() != null ? currentUser.getRole() : "ROLE_EMPLOYEE";
        boolean isPrivileged = "ROLE_ADMIN".equals(role) || "ROLE_HR".equals(role) || "ROLE_DIRECTOR".equals(role);
        boolean isManager = isPrivileged || "ROLE_MANAGER".equals(role);
        Long userDeptId = (currentUser != null && currentUser.getDepartmentEntity() != null)
                ? currentUser.getDepartmentEntity().getId()
                : null;

        return activePolicies.stream()
                .filter(p -> isPolicyVisibleToUser(p, isPrivileged, isManager, userDeptId))
                .map(Policy::getId)
                .collect(Collectors.toSet());
    }

    private boolean isPolicyVisibleToUser(Policy p, boolean isPrivileged, boolean isManager, Long userDeptId) {
        if (p == null) return false;
        PolicyVisibility vis = p.getVisibility();
        if (vis == null || vis == PolicyVisibility.PUBLIC) {
            return true;
        }
        if (isPrivileged) {
            return true;
        }
        if (vis == PolicyVisibility.PRIVATE) {
            if (p.getDepartment() != null) {
                return userDeptId != null && Objects.equals(userDeptId, p.getDepartment().getId());
            }
            return isManager;
        }
        return false;
    }
}
