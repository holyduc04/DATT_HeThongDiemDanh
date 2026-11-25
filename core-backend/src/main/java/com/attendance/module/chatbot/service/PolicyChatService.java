package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.cache.PublicPolicyAnswerCache;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.DialogueSession;
import com.attendance.module.chatbot.engine.context.DialogueState;
import com.attendance.module.chatbot.engine.context.DraftSlot;
import com.attendance.module.chatbot.engine.context.InquiryResolutionMode;
import com.attendance.module.chatbot.engine.context.SituationalContextResolver;
import com.attendance.module.chatbot.engine.context.TurnDraftBoard;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.learning.ChatbotTurnCompletedEvent;
import com.attendance.module.chatbot.engine.learning.LearnedResponseRenderer;
import com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker;
import com.attendance.module.chatbot.engine.subject.SeedType;
import com.attendance.module.chatbot.engine.tool.PolicySearchTool;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.contract.ActionLifecyclePort;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import com.attendance.module.chatbot.service.contract.UserContextSnapshot;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.regex.Pattern;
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
    private static final double LEARNED_FAST_PATH_THRESHOLD = 0.92;
    private static final int TOP_K = 3;
    private static final Pattern DETERMINISTIC_SESSION_CMD = Pattern.compile(
            "(?iu)^(?:(?:thôi\\s+)?(?:hủy|huỷ|thôi|bỏ qua|không tạo nữa|không cần nữa|cancel|dừng lại)(?:\\s+(?:đi|nhé|ạ|nha))?"
                    + "|(?:có|ừ|ok|đồng ý|đúng|tạo đi|ok tạo đi|xác nhận|tạo giúp tôi|gửi đi|đồng ý tạo))\\s*[.!]?$"
    );
    private static final Pattern ACTION_INTENT_CUE = Pattern.compile(
            "(?iu).*(?:(?:tạo|lập|làm|nộp|gửi).*?đơn|xin nghỉ|đổi ca|đăng ký|giải trình|đặt lịch|hẹn gặp|book lịch|điều chỉnh lương).*"
    );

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

    // [PERF] Cache câu trả lời quy chế PUBLIC trong RAM (< 15ms, 0 LLM call)
    @Autowired(required = false)
    private PublicPolicyAnswerCache publicPolicyAnswerCache;

    // [SELF_LEARNING] Render câu trả lời từ khuôn đã học của Model (nếu đã xác minh)
    @Autowired(required = false)
    private LearnedResponseRenderer learnedResponseRenderer;

    // [PERF] Virtual Threads executor cho chạy song song Query DB + Policy RAG
    @Autowired(required = false)
    @Qualifier("chatbotParallelExecutor")
    private Executor parallelExecutor;

    // [PERF] Pool bất đồng bộ để lưu lịch sử ChatTurn & focus sau khi đã trả HTTP response
    @Autowired(required = false)
    @Qualifier("chatbotAsyncExecutor")
    private Executor asyncExecutor;

    // [SELF_LEARNING] Phát event cho Implicit Negative Feedback & học nền
    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    // [RESILIENCE] Cầu dao tự ngắt Online khi API LLM chậm/lỗi liên tiếp + Soft Deadline (mặc định 3.5s)
    @Autowired(required = false)
    private OnlineModelCircuitBreaker circuitBreaker;

    // [RESILIENCE] Soft Deadline Online mặc định 8s (đủ cho 2 lượt Tool Calling thật khi đã cắt LLM lồng nhau,
    // vẫn chặn đứng tình trạng treo 30-60s khi mạng/API sập)
    @Value("${attendance.chatbot.online-timeout-ms:12000}")
    private long onlineTimeoutMs = 12000L;

    // [SELF_LEARNING] Kho Exemplar đã xác minh để kích hoạt Tầng 3 LEARNED_FAST_PATH (< 50ms, 0 LLM)
    @Autowired(required = false)
    private ChatbotExemplarService chatbotExemplarService;

    // [ROUTER] Tầng quyết định điều hướng duy nhất (OFFLINE / ONLINE) kèm bộ đánh giá bác bỏ
    @Autowired(required = false)
    private ChatbotExecutionRouter executionRouter;

    // [GENERIC_ENTITY_MEMORY] Quét tổng quát mọi thực thể hệ thống (User/Department/Branch/Shift/Policy/...) trong câu trả lời
    @Autowired(required = false)
    private com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry entitySchemaRegistry;

    // [SCRATCHPAD_2_PASS] Bộ giải quyết ngữ cảnh tình huống & bồi phụ thuộc hành động Nhịp 2
    @Autowired(required = false)
    private SituationalContextResolver situationalContextResolver;

    @Autowired(required = false)
    private ActionRegistry actionRegistry;

    @Autowired(required = false)
    private DataScopeService dataScopeService;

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

    // [PERF] Đã gỡ @Transactional khỏi chat(...) để KHÔNG khóa kết nối MySQL trong lúc chờ HTTP LLM.
    // Các thao tác DB ngắn tự chạy trong transaction riêng của từng repository/service.
    public ChatResponse chat(ChatRequest request) {
        User owner = resolveCurrentUser();
        if (owner == null || owner.getId() == null || chatConversationService == null || conversationEntityMemory == null) {
            ChatResponse res = chatInternal(request);
            if (owner != null && owner.getId() != null) {
                captureMentionedEntities(owner.getId(), request != null ? request.getMessage() : null, res);
            }
            return res;
        }
        String conversationId = chatConversationService.open(request.getConversationId(), owner.getId());
        conversationEntityMemory.useConversation(conversationId);
        try {
            Long ownerId = owner.getId();
            // [WRITE_BEHIND_CACHE] Nếu RAM cache lịch sử chuẩn hóa đang còn hiệu lực (TTL 30p) -> đọc thẳng từ RAM (0 query MySQL)!
            // Chỉ nạp 1 lần từ MySQL khi cache miss (ví dụ lượt đầu sau khi restart server).
            if (!conversationEntityMemory.hasValidTurnsCache(ownerId)) {
                if (conversationEntityMemory.getSnapshot(ownerId).isEmpty()) {
                    conversationEntityMemory.restore(ownerId, chatConversationService.loadFocus(conversationId, ownerId));
                }
                List<ChatTurnItem> history = chatConversationService.history(conversationId, ownerId);
                conversationEntityMemory.setRecentTurns(ownerId, history);
                conversationEntityMemory.markTurnsCacheLoaded(ownerId);
            }

            ChatResponse response = chatInternal(request);
            response.setConversationId(conversationId);

            // [WRITE_BEHIND_CACHE + GENERIC_ENTITY_MEMORY] Cập nhật NGAY RAM cache chuẩn hóa (< 1ms) trước khi trả user:
            // Lượt kế tiếp (kể cả sau 10ms trên Virtual Thread khác) luôn thấy đủ 100% lịch sử & thực thể mới nhất!
            String reqMsg = request.getMessage();
            String respReply = response.getReply();
            conversationEntityMemory.appendTurnToCache(ownerId, reqMsg, respReply);
            captureMentionedEntities(ownerId, reqMsg, response);

            // [PERF - ASYNC DB WRITE] Đẩy việc ghi bền vững (chat_turns + focus_json) xuống MySQL bất đồng bộ (0ms block user)
            var focusSnapshot = conversationEntityMemory.getSnapshot(ownerId);
            if (asyncExecutor != null) {
                asyncExecutor.execute(() -> {
                    try {
                        chatConversationService.append(conversationId, ownerId, reqMsg, respReply);
                        focusSnapshot.ifPresent(focus -> chatConversationService.saveFocus(conversationId, ownerId, focus));
                    } catch (Exception e) {
                        log.debug("[CHAT_ASYNC_SAVE] Lỗi lưu lịch sử hội thoại bất đồng bộ: {}", e.getMessage());
                    }
                });
            } else {
                chatConversationService.append(conversationId, ownerId, reqMsg, respReply);
                focusSnapshot.ifPresent(focus -> chatConversationService.saveFocus(conversationId, ownerId, focus));
            }
            return response;
        } finally {
            conversationEntityMemory.useConversation(null);
        }
    }

    private ChatResponse chatInternal(ChatRequest request) {
        long startNanos = System.nanoTime();
        String userMessage = request != null && request.getMessage() != null ? request.getMessage().trim() : "";
        if (userMessage.isBlank()) {
            logRoute("INSTANT_SOCIAL", startNanos);
            return ChatResponse.builder()
                    .reply("Mình có thể giúp bạn tra cứu chấm công, quy chế hoặc thông tin công vụ. Bạn đang cần hỗ trợ việc gì?")
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .build();
        }

        // TẦNG 1: INSTANT_SOCIAL (< 1ms, 0 LLM)
        String socialReply = ConversationReplyComposer.socialReply(userMessage);
        if (socialReply != null) {
            logRoute("INSTANT_SOCIAL", startNanos);
            return ChatResponse.builder()
                    .reply(socialReply)
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .build();
        }

        User currentUser = resolveCurrentUser();
        // [PERF] Chụp UserContextSnapshot bất biến 1 lần để truyền an toàn qua Virtual Threads (không dính LazyInitializationException)
        UserContextSnapshot userSnapshot = UserContextSnapshot.from(currentUser);
        String contactAdvice = userSnapshot.toContactAdvice();
        AuthorizedPolicyScope policyScope = resolveAuthorizedPolicyScope(currentUser, userSnapshot);
        Set<Long> authorizedPolicyIds = policyScope.policyIds();
        boolean purePolicyQuery = isPurePolicyOrHypothetical(userMessage);

        boolean forceOffline = "offline".equalsIgnoreCase(agentMode);
        boolean activeActionSessionCmd = isDeterministicActiveSessionCommand(userMessage, userSnapshot.userId());
        boolean hasContextualCarryOver = SituationalContextResolver.hasContextualCarryOverCue(userMessage);
        Optional<ChatResponse> cachedPolicyOpt = (purePolicyQuery && !hasContextualCarryOver && publicPolicyAnswerCache != null)
                ? publicPolicyAnswerCache.get(userMessage, authorizedPolicyIds, policyScope.versionStamp(), contactAdvice)
                : Optional.empty();
        boolean onlineAvailable = unifiedAgentOrchestrator != null && unifiedAgentOrchestrator.isModelAvailable();
        boolean circuitAllowed = (circuitBreaker == null) || circuitBreaker.allowRequest();

        // TẦNG QUYẾT ĐỊNH DUY NHẤT: ChatbotExecutionRouter -> chỉ trả về 2 đích thực thi (OFFLINE / ONLINE) kèm lý do
        ChatbotExecutionRouter.RoutingDecision decision = resolveRoutingDecision(
                userSnapshot.userId(),
                userMessage,
                activeActionSessionCmd,
                cachedPolicyOpt.isPresent(),
                onlineAvailable,
                !circuitAllowed,
                forceOffline
        );

        // NHÁNH 1: OFFLINE (PublicPolicyCache / Active Action / Learned Fast-Path)
        if (decision.target() == ChatbotExecutionRouter.ExecutionTarget.OFFLINE) {
            if ("PUBLIC_POLICY_CACHE".equals(decision.reason()) && cachedPolicyOpt.isPresent()) {
                recordRouterLastTurn(userSnapshot.userId(), userMessage, null, Collections.emptyList());
                logRoute("PUBLIC_POLICY_CACHE", startNanos);
                return cachedPolicyOpt.get();
            }

            if ("ACTIVE_ACTION_SESSION".equals(decision.reason())) {
                OfflineExecutionOutcome sessionOutcome = executeCanonicalOfflineTurnDetailed(
                        userMessage, currentUser, authorizedPolicyIds, contactAdvice);
                if (sessionOutcome.bundle().hasDataOrPolicyOrAction() && sessionOutcome.bundle().canonicalReply() != null) {
                    recordRouterLastTurn(userSnapshot.userId(), userMessage, null, Collections.emptyList());
                    logRoute("DETERMINISTIC_FAST_PATH", startNanos);
                    return sessionOutcome.bundle().toChatResponse(false);
                }
            }

            if (decision.matchedExemplarId() != null) {
                OfflineExecutionOutcome learnedOutcome = executeCanonicalOfflineTurnDetailed(
                        userMessage, currentUser, authorizedPolicyIds, contactAdvice);
                CanonicalTurnBundle learnedBundle = learnedOutcome.bundle();
                if (learnedBundle.hasDataOrPolicyOrAction()) {
                    String fastReply = learnedBundle.canonicalReply();
                    List<Long> usedPatternIds = Collections.emptyList();

                    if (learnedResponseRenderer != null) {
                        var styleOpt = learnedOutcome.queryExecution() != null
                                ? learnedResponseRenderer.renderFromExecution(
                                        userSnapshot.userId(),
                                        learnedOutcome.queryExecution(),
                                        resolveTargetNameForStyle(learnedOutcome.queryExecution(), userSnapshot.fullName()),
                                        null
                                )
                                : Optional.<LearnedResponseRenderer.ComposedStyleResult>empty();
                        if (styleOpt.isPresent() && styleOpt.get().reply() != null && !styleOpt.get().reply().isBlank()) {
                            fastReply = appendActionGuidancesIfMissing(styleOpt.get().reply(), learnedOutcome.draftBoard());
                            usedPatternIds = styleOpt.get().usedPatternIds();
                        } else if (!learnedOutcome.deterministicOnly()) {
                            var legacyRendered = learnedResponseRenderer.render(learnedBundle);
                            if (legacyRendered.usedPatternId() != null && legacyRendered.reply() != null && !legacyRendered.reply().isBlank()) {
                                fastReply = appendActionGuidancesIfMissing(legacyRendered.reply(), learnedOutcome.draftBoard());
                                usedPatternIds = List.of(legacyRendered.usedPatternId());
                            }
                        }
                    }

                    if (fastReply != null && !fastReply.isBlank()) {
                        Long primaryPatternId = usedPatternIds.isEmpty() ? null : usedPatternIds.get(0);
                        recordRouterLastTurn(userSnapshot.userId(), userMessage, decision.matchedExemplarId(), usedPatternIds);
                        publishOfflineOrRefinedEvent(userSnapshot.userId(), userMessage, learnedBundle,
                                fastReply, false, decision.matchedExemplarId(), primaryPatternId);
                        logRoute("LEARNED_FAST_PATH", startNanos);
                        return ChatResponse.builder()
                                .reply(fastReply)
                                .fallback(false)
                                .actionDraft(learnedBundle.actionDraft())
                                .sources(learnedBundle.sources())
                                .contactAdvice(learnedBundle.contactAdvice())
                                .build();
                    }
                }
            }
        }

        // NHÁNH 2: ONLINE (Single-Pass / Tool Calling / Recovery sau bác bỏ)
        if (decision.target() == ChatbotExecutionRouter.ExecutionTarget.ONLINE && onlineAvailable) {
            Optional<ChatResponse> onlineResponse = executeOnlineWithSoftDeadline(
                    userMessage, currentUser, authorizedPolicyIds, contactAdvice);

            if (onlineResponse.isPresent()) {
                if (circuitBreaker != null) circuitBreaker.recordSuccess();
                ChatResponse res = onlineResponse.get();
                if (purePolicyQuery && publicPolicyAnswerCache != null
                        && res.getActionDraft() == null && res.getSources() != null && !res.getSources().isEmpty()) {
                    publicPolicyAnswerCache.put(userMessage, authorizedPolicyIds, policyScope.versionStamp(), res.getReply(), res.getSources());
                }
                recordRouterLastTurn(userSnapshot.userId(), userMessage, null, Collections.emptyList());
                logRoute(decision.rejectionTriggered() ? "ONLINE_RECOVERY" : "ONLINE_TOOL_CALLING", startNanos);
                return res;
            }
            log.info("[POLICY_CHAT_GATEWAY] Online Tool Calling không trả kết quả kịp thời, chuyển sang lõi Offline chuẩn.");
        } else if ("CIRCUIT_OPEN".equals(decision.reason())) {
            log.info("[POLICY_CHAT_GATEWAY] CircuitBreaker đang OPEN -> đi thẳng lõi Offline (< 50ms).");
        }

        // NHÁNH DỰ PHÒNG / OFFLINE_IN_SYSTEM — Phân tích trực tiếp trên cùng lõi trục dọc -> CanonicalTurnBundle
        OfflineExecutionOutcome outcome = executeCanonicalOfflineTurnDetailed(userMessage, currentUser, authorizedPolicyIds, contactAdvice);
        CanonicalTurnBundle bundle = outcome.bundle();

        if (!bundle.hasDataOrPolicyOrAction() || bundle.canonicalReply() == null || bundle.canonicalReply().isBlank()) {
            boolean policyQuestion = userMessage.matches("(?iu).*(?:quy chế|quy định|nội quy|chính sách|điều khoản|quy che|quy dinh|noi quy|chinh sach|dieu khoan).*");
            String fallbackReply = policyQuestion
                    ? "Mình chưa tìm được quy định phù hợp để trả lời chắc chắn. Bạn có thể nêu rõ vấn đề hoặc tên quy chế muốn hỏi không?"
                    : "Mình chưa có đủ thông tin để trả lời câu này. Mình có thể giúp tra cứu chấm công, quy chế và thông tin công vụ; bạn đang cần hỗ trợ vấn đề nào?";
            logRoute("OFFLINE_SMART_FALLBACK", startNanos);
            return ChatResponse.builder()
                    .reply(fallbackReply)
                    .fallback(true)
                    .contactAdvice(contactAdvice)
                    .sources(Collections.emptyList())
                    .build();
        }

        // Nhánh direct model refiner (khi có chatClient trực tiếp nhưng không có UnifiedAgentOrchestrator)
        boolean allowRefiner = !forceOffline && !outcome.deterministicOnly()
                && chatClient != null && chatClient.isAvailable() && bundle.actionEnvelope() == null
                && circuitAllowed;
        if (allowRefiner) {
            String refined = refineWithModel(userMessage, bundle);
            if (refined != null && !refined.isBlank()) {
                if (circuitBreaker != null) circuitBreaker.recordSuccess();
                if (purePolicyQuery && publicPolicyAnswerCache != null && bundle.databaseFactBlocks().isEmpty()
                        && !bundle.sources().isEmpty()) {
                    publicPolicyAnswerCache.put(userMessage, authorizedPolicyIds, policyScope.versionStamp(), refined, bundle.sources());
                }
                recordRouterLastTurn(userSnapshot.userId(), userMessage, null, Collections.emptyList());
                publishOfflineOrRefinedEvent(userSnapshot.userId(), userMessage, bundle, refined, true, null, null);
                logRoute("ONLINE_REFINER", startNanos);
                return ChatResponse.builder()
                        .reply(refined)
                        .fallback(false)
                        .actionDraft(bundle.actionDraft())
                        .sources(bundle.sources())
                        .contactAdvice(bundle.contactAdvice())
                        .build();
            }
        }

        // [SELF_LEARNING] Ở chế độ Offline, ưu tiên đổ dữ kiện vào StyleBucketRegistry RAM (hoặc khuôn legacy đã xác minh)
        Long usedPatternId = null;
        List<Long> usedPatternIds = Collections.emptyList();
        String finalReply = bundle.canonicalReply();
        if (learnedResponseRenderer != null) {
            var styleOpt = outcome.queryExecution() != null
                    ? learnedResponseRenderer.renderFromExecution(
                            userSnapshot.userId(),
                            outcome.queryExecution(),
                            resolveTargetNameForStyle(outcome.queryExecution(), userSnapshot.fullName()),
                            null)
                    : Optional.<LearnedResponseRenderer.ComposedStyleResult>empty();
            if (styleOpt.isPresent() && styleOpt.get().reply() != null && !styleOpt.get().reply().isBlank()) {
                finalReply = appendActionGuidancesIfMissing(styleOpt.get().reply(), outcome.draftBoard());
                usedPatternIds = styleOpt.get().usedPatternIds();
                usedPatternId = usedPatternIds.isEmpty() ? null : usedPatternIds.get(0);
            } else if (!outcome.deterministicOnly()) {
                var rendered = learnedResponseRenderer.render(bundle);
                if (rendered.reply() != null && !rendered.reply().isBlank()) {
                    finalReply = appendActionGuidancesIfMissing(rendered.reply(), outcome.draftBoard());
                    usedPatternId = rendered.usedPatternId();
                    usedPatternIds = usedPatternId != null ? List.of(usedPatternId) : Collections.emptyList();
                }
            }
        }
        if (purePolicyQuery && !hasContextualCarryOver && publicPolicyAnswerCache != null && bundle.databaseFactBlocks().isEmpty()
                && bundle.actionEnvelope() == null && !bundle.sources().isEmpty()) {
            publicPolicyAnswerCache.put(userMessage, authorizedPolicyIds, policyScope.versionStamp(), finalReply, bundle.sources());
        }
        recordRouterLastTurn(userSnapshot.userId(), userMessage, null, usedPatternIds);
        publishOfflineOrRefinedEvent(userSnapshot.userId(), userMessage, bundle, finalReply, false, null, usedPatternId);
        String routeTag = (circuitBreaker != null && circuitBreaker.getState() == OnlineModelCircuitBreaker.State.OPEN)
                ? "OFFLINE_CIRCUIT_OPEN" : "OFFLINE_IN_SYSTEM";
        logRoute(routeTag, startNanos);
        return ChatResponse.builder()
                .reply(finalReply)
                .fallback(false)
                .actionDraft(bundle.actionDraft())
                .sources(bundle.sources())
                .contactAdvice(bundle.contactAdvice())
                .build();
    }

    /**
     * [RESILIENCE] Chạy Online Tool Calling có Soft Deadline (onlineTimeoutMs):
     * Nếu vượt quá hạn mức -> hủy ngay Future và báo lỗi cho Circuit Breaker để không bao giờ treo user.
     */
    private Optional<ChatResponse> executeOnlineWithSoftDeadline(
            String userMessage,
            User currentUser,
            Set<Long> authorizedPolicyIds,
            String contactAdvice) {
        if (parallelExecutor == null || onlineTimeoutMs <= 0) {
            try {
                Optional<ChatResponse> res = unifiedAgentOrchestrator.runLoop(
                        userMessage, currentUser, authorizedPolicyIds, contactAdvice);
                if (res.isEmpty() && circuitBreaker != null) {
                    circuitBreaker.recordFailure();
                }
                return res;
            } catch (Exception e) {
                if (circuitBreaker != null) circuitBreaker.recordFailure();
                log.warn("[ONLINE_SOFT_DEADLINE] Lỗi gọi Online: {}", e.getMessage());
                return Optional.empty();
            }
        }
        CompletableFuture<Optional<ChatResponse>> onlineFuture = CompletableFuture.supplyAsync(
                () -> unifiedAgentOrchestrator.runLoop(userMessage, currentUser, authorizedPolicyIds, contactAdvice),
                parallelExecutor);
        try {
            Optional<ChatResponse> res = onlineFuture.get(onlineTimeoutMs, TimeUnit.MILLISECONDS);
            if (res.isEmpty() && circuitBreaker != null) {
                circuitBreaker.recordFailure();
            }
            return res;
        } catch (TimeoutException te) {
            onlineFuture.cancel(true);
            if (circuitBreaker != null) circuitBreaker.recordFailure();
            log.warn("[ONLINE_SOFT_DEADLINE] Vượt hạn mức {}ms -> ngắt ngay và chuyển sang Offline.", onlineTimeoutMs);
            return Optional.empty();
        } catch (Exception e) {
            onlineFuture.cancel(true);
            if (circuitBreaker != null) circuitBreaker.recordFailure();
            log.warn("[ONLINE_SOFT_DEADLINE] Lỗi thực thi Online: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private boolean isDeterministicActiveSessionCommand(String userMessage, Long userId) {
        if (conversationEntityMemory == null || userId == null || userMessage == null) {
            return false;
        }
        DialogueSession session = conversationEntityMemory.getOrCreateDialogueSession(userId);
        return session != null && session.getState() != DialogueState.IDLE
                && DETERMINISTIC_SESSION_CMD.matcher(userMessage.trim()).matches();
    }

    private boolean isPotentiallyMutatingAction(String userMessage, Long userId) {
        if (conversationEntityMemory != null && userId != null) {
            DialogueSession session = conversationEntityMemory.getOrCreateDialogueSession(userId);
            if (session != null && session.getState() != DialogueState.IDLE) {
                return true;
            }
        }
        return userMessage != null && ACTION_INTENT_CUE.matcher(userMessage).matches();
    }

    private ChatbotExecutionRouter.RoutingDecision resolveRoutingDecision(
            Long userId,
            String userMessage,
            boolean activeActionSessionCmd,
            boolean publicPolicyCacheHit,
            boolean onlineAvailable,
            boolean circuitOpen,
            boolean forceOffline) {
        ChatbotExecutionRouter.RoutingContext ctx = new ChatbotExecutionRouter.RoutingContext(
                userId,
                userMessage,
                activeActionSessionCmd,
                publicPolicyCacheHit,
                onlineAvailable,
                circuitOpen,
                forceOffline
        );
        if (executionRouter != null) {
            return executionRouter.decide(ctx);
        }
        // Fallback tối giản cho unit test khởi tạo PolicyChatService không có Spring context
        if (activeActionSessionCmd) {
            return new ChatbotExecutionRouter.RoutingDecision(
                    ChatbotExecutionRouter.ExecutionTarget.OFFLINE, "ACTIVE_ACTION_SESSION", null, false);
        }
        if (publicPolicyCacheHit) {
            return new ChatbotExecutionRouter.RoutingDecision(
                    ChatbotExecutionRouter.ExecutionTarget.OFFLINE, "PUBLIC_POLICY_CACHE", null, false);
        }
        Long verifiedExemplarId = findVerifiedExemplarFastPathId(userMessage);
        if (verifiedExemplarId != null) {
            return new ChatbotExecutionRouter.RoutingDecision(
                    ChatbotExecutionRouter.ExecutionTarget.OFFLINE, "LEARNED_EXEMPLAR_VECTOR", verifiedExemplarId, false);
        }
        if (forceOffline) {
            return new ChatbotExecutionRouter.RoutingDecision(
                    ChatbotExecutionRouter.ExecutionTarget.OFFLINE, "FORCE_OFFLINE", null, false);
        }
        if (!onlineAvailable) {
            return new ChatbotExecutionRouter.RoutingDecision(
                    ChatbotExecutionRouter.ExecutionTarget.OFFLINE, "ONLINE_UNAVAILABLE", null, false);
        }
        if (circuitOpen) {
            return new ChatbotExecutionRouter.RoutingDecision(
                    ChatbotExecutionRouter.ExecutionTarget.OFFLINE, "CIRCUIT_OPEN", null, false);
        }
        return new ChatbotExecutionRouter.RoutingDecision(
                ChatbotExecutionRouter.ExecutionTarget.ONLINE, "NEW_OR_UNLEARNED_QUERY", null, false);
    }

    private static String resolveTargetNameForStyle(QueryPlanExecutor.ExecutionResult execution, String currentUserFullName) {
        if (execution == null || execution.plan() == null
                || execution.plan().subjectPipeline() == null
                || execution.plan().subjectPipeline().seed() == null) {
            return null;
        }
        var seed = execution.plan().subjectPipeline().seed();
        if (seed.type() == SeedType.SELF) {
            return currentUserFullName;
        }
        if (seed.nameFilter() != null && !seed.nameFilter().isBlank()) {
            return seed.nameFilter().trim();
        }
        return null;
    }

    private void recordRouterLastTurn(Long userId, String userMessage, Long exemplarId, List<Long> patternIds) {
        if (executionRouter != null) {
            executionRouter.recordLastTurn(userId, userMessage, exemplarId, patternIds);
        }
    }

    private Long findVerifiedExemplarFastPathId(String userMessage) {
        if (chatbotExemplarService == null || userMessage == null || userMessage.isBlank()) {
            return null;
        }
        try {
            var fastOpt = chatbotExemplarService.findVerifiedFastPath(userMessage, LEARNED_FAST_PATH_THRESHOLD);
            if (fastOpt.isPresent()) {
                return fastOpt.get().exemplar().getId();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void logRoute(String source, long startNanos) {
        long ms = (System.nanoTime() - startNanos) / 1_000_000L;
        log.info("[CHATBOT_ROUTE] source={} latencyMs={}", source, ms);
    }

    private record OfflineExecutionOutcome(
            CanonicalTurnBundle bundle,
            boolean deterministicOnly,
            QueryPlanExecutor.ExecutionResult queryExecution,
            TurnDraftBoard draftBoard) {}

    private SituationalContextResolver resolveSituationalContextResolver() {
        if (situationalContextResolver != null) {
            return situationalContextResolver;
        }
        return new SituationalContextResolver(conversationEntityMemory, actionRegistry, dataScopeService);
    }

    private static String appendActionGuidancesIfMissing(String baseReply, TurnDraftBoard draftBoard) {
        if (baseReply == null || baseReply.isBlank() || draftBoard == null) {
            return baseReply;
        }
        List<String> guidances = draftBoard.getCollectedActionGuidances();
        if (guidances.isEmpty()) {
            return baseReply;
        }
        StringBuilder sb = new StringBuilder(baseReply.trim());
        for (String guidance : guidances) {
            if (guidance != null && !guidance.isBlank() && !sb.toString().contains(guidance.trim())) {
                sb.append("\n\n").append(guidance.trim());
            }
        }
        return sb.toString();
    }

    /**
     * Lõi phân tích Offline tất định trong hệ thống trên Bản Nháp Hội Tụ 2 Nhịp ({@link TurnDraftBoard}):
     * chạy Action Engine, Vertical Entity Query Engine và Policy RAG Engine qua tối đa 2 nhịp
     * ({@code OPEN -> PRIMARY_FILLED -> SEALED}) rồi lắp ghép {@link CanonicalTurnBundle} chuẩn duy nhất.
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

        InquiryResolutionMode resolutionMode = SituationalContextResolver.classifyResolutionMode(userMessage);
        TurnDraftBoard draftBoard = new TurnDraftBoard(userMessage, resolutionMode);
        SituationalContextResolver resolver = resolveSituationalContextResolver();

        // A. Action Lifecycle Engine (Schema-Driven State Machine)
        ActionLifecyclePort lifecyclePort = resolveActionLifecyclePort();
        if (lifecyclePort != null) {
            Optional<ActionStateEnvelope> stateOpt = lifecyclePort.evaluateTurn(userMessage, currentUser, contactAdvice);
            if (stateOpt.isPresent()) {
                ActionStateEnvelope state = stateOpt.get();
                DraftSlot actionSlot = draftBoard.openSlot(
                        "action-0", 0, DraftSlot.SlotDomainType.ACTION_LIFECYCLE, "ACTION", userMessage);
                draftBoard.runTwoPassConvergenceLoop(
                        slot -> slot.fillPrimaryEvidence(
                                StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                                state.offlineFallbackText(),
                                null,
                                false,
                                null,
                                false),
                        null
                );
                return new OfflineExecutionOutcome(
                        ConversationReplyComposer.buildCanonicalBundle(
                                Collections.emptyList(),
                                state,
                                Collections.emptyList(),
                                Collections.emptyList(),
                                state.draft(),
                                contactAdvice
                        ),
                        true,
                        null,
                        draftBoard
                );
            }
        }

        // [ROOT_FIX] Không dùng danh sách từ khóa cứng để chặn QueryPlanExecutor hay Policy RAG nữa!
        // Sau khi qua câu xã giao (Tầng 1), 3 năng lực gốc (ACTION / DATA / POLICY) tự đánh giá:
        // nhánh nào có kết quả thì tự đóng góp vào CanonicalTurnBundle, không thì trả rỗng.
        boolean isPurePolicyOrHypothetical = isPurePolicyOrHypothetical(userMessage);

        List<String> databaseFactBlocks = new ArrayList<>();
        List<String> policyChunkBlocks = new ArrayList<>();
        List<ChatResponse.SourceItem> sourceItems = new ArrayList<>();
        boolean shouldRunDb = !isPurePolicyOrHypothetical && queryPlanExecutor != null && currentUser != null;
        boolean shouldRunRag = embeddingService != null;

        // Mở các ô nháp (DraftSlot) ở trạng thái OPEN theo thứ tự ưu tiên dữ kiện CSDL -> Quy chế RAG
        DraftSlot dbSlot = shouldRunDb
                ? draftBoard.openSlot("db-0", 0, DraftSlot.SlotDomainType.DATABASE_QUERY, "USER", userMessage)
                : null;
        DraftSlot policySlot = shouldRunRag
                ? draftBoard.openSlot("policy-0", 1, DraftSlot.SlotDomainType.POLICY_RAG, "POLICY", userMessage)
                : null;

        // [PERF - PARALLEL CORE FAN-OUT] Nếu cần cả Query DB và Policy RAG -> chạy song song trên Virtual Threads ở Nhịp 1
        final CompletableFuture<QueryPlanExecutor.ExecutionResult> dbFuture =
                (shouldRunDb && shouldRunRag && parallelExecutor != null)
                        ? CompletableFuture.supplyAsync(() -> {
                            try {
                                QueryPlanExecutor.ExecutionResult det = queryPlanExecutor.executeDeterministic(userMessage, currentUser);
                                return det != null ? det : queryPlanExecutor.execute(userMessage, currentUser);
                            } catch (Exception e) {
                                log.warn("[CANONICAL_OFFLINE] QueryPlanExecutor bỏ qua do lỗi: {}", e.getMessage());
                                return null;
                            }
                        }, parallelExecutor)
                        : null;
        final CompletableFuture<List<PolicyEmbeddingService.ScoredChunk>> ragFuture =
                (shouldRunDb && shouldRunRag && parallelExecutor != null)
                        ? CompletableFuture.supplyAsync(() -> searchPolicyChunks(userMessage, authorizedPolicyIds), parallelExecutor)
                        : null;

        final QueryPlanExecutor.ExecutionResult[] queryExecHolder = new QueryPlanExecutor.ExecutionResult[1];
        final boolean[] specialNonAnswerHolder = new boolean[]{false};
        final boolean[] authoritativeDbOnlyHolder = new boolean[]{false};

        // [VÒNG LẶP BẢN NHÁP HỘI TỤ 2 NHỊP: while (hasUnsealedSlots() && pass <= 2)]
        draftBoard.runTwoPassConvergenceLoop(
                // === NHỊP 1 (pass == 1 — Primary Evidence & Chốt Kiểm Chứng 1, 2) ===
                slot -> {
                    if (slot == dbSlot) {
                        QueryPlanExecutor.ExecutionResult qExec = null;
                        if (dbFuture != null) {
                            qExec = dbFuture.join();
                        } else {
                            try {
                                QueryPlanExecutor.ExecutionResult det = queryPlanExecutor.executeDeterministic(userMessage, currentUser);
                                qExec = det != null ? det : queryPlanExecutor.execute(userMessage, currentUser);
                            } catch (Exception e) {
                                log.warn("[CANONICAL_OFFLINE] QueryPlanExecutor bỏ qua do lỗi: {}", e.getMessage());
                            }
                        }
                        queryExecHolder[0] = qExec;
                        if (qExec != null && qExec.status() != QueryPlanExecutor.ResolutionStatus.ANSWER) {
                            specialNonAnswerHolder[0] = true;
                            String specialReply = ConversationReplyComposer.compose(qExec);
                            StructuredTemplateRenderer.BlockOutcome safetyOutcome =
                                    qExec.status() == QueryPlanExecutor.ResolutionStatus.DATA_CONFLICT
                                            ? StructuredTemplateRenderer.BlockOutcome.DATA_CONFLICT
                                            : StructuredTemplateRenderer.BlockOutcome.CLARIFICATION;
                            slot.fillPrimaryEvidence(safetyOutcome, specialReply, null, false, null, false);
                            return;
                        }

                        String composed = (qExec != null && qExec.renderedAnswer() != null && !qExec.renderedAnswer().isBlank())
                                ? ConversationReplyComposer.compose(qExec)
                                : "";
                        boolean hasMatching = qExec != null && qExec.matchingUserIds() != null && !qExec.matchingUserIds().isEmpty();
                        boolean hasUnauthorized = qExec != null && qExec.unauthorizedUserIds() != null && !qExec.unauthorizedUserIds().isEmpty();
                        boolean pureUnauth = (!hasMatching && hasUnauthorized)
                                || (composed != null && (composed.trim().toLowerCase(Locale.ROOT).startsWith("bạn không có quyền")
                                || composed.trim().toLowerCase(Locale.ROOT).startsWith("không có quyền")));
                        StructuredTemplateRenderer.BlockOutcome outcome = pureUnauth
                                ? StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL
                                : (composed == null || composed.isBlank()
                                        ? StructuredTemplateRenderer.BlockOutcome.EMPTY_RESULT
                                        : StructuredTemplateRenderer.BlockOutcome.HAS_DATA);

                        var boundary = outcome.isSafetyBypass()
                                ? SituationalContextResolver.BoundaryDetectionResult.none("USER")
                                : resolver.detectBoundaryState(null, qExec, composed, userMessage, userMessage);

                        slot.fillPrimaryEvidence(
                                outcome,
                                composed,
                                null,
                                boundary.hitBoundaryState(),
                                boundary.signalCode(),
                                false
                        );
                        if (composed != null && !composed.isBlank()) {
                            databaseFactBlocks.add(composed);
                        }
                        authoritativeDbOnlyHolder[0] = isAuthoritativeDbOnlyQuery(qExec, userMessage);
                    } else if (slot == policySlot) {
                        if (specialNonAnswerHolder[0] || authoritativeDbOnlyHolder[0]) {
                            slot.fillPrimaryEvidence(
                                    StructuredTemplateRenderer.BlockOutcome.CLARIFICATION,
                                    "",
                                    null,
                                    false,
                                    null,
                                    false
                            );
                            return;
                        }
                        List<PolicyEmbeddingService.ScoredChunk> relevantChunks = (ragFuture != null)
                                ? ragFuture.join()
                                : searchPolicyChunks(userMessage, authorizedPolicyIds);
                        if (relevantChunks == null) {
                            relevantChunks = Collections.emptyList();
                        }
                        String formattedJoined = "";
                        if (!relevantChunks.isEmpty()) {
                            ConversationReplyComposer.FormattedPolicyResult formatted = formatOfflinePolicyChunks(relevantChunks);
                            policyChunkBlocks.addAll(formatted.chunkBlocks());
                            sourceItems.addAll(formatted.sources());
                            formattedJoined = String.join("\n\n", formatted.chunkBlocks());
                        }
                        boolean needsContextualPolicy = SituationalContextResolver.hasContextualCarryOverCue(userMessage)
                                || (relevantChunks.isEmpty() && resolutionMode == InquiryResolutionMode.SITUATIONAL_MODE);
                        slot.fillPrimaryEvidence(
                                relevantChunks.isEmpty()
                                        ? StructuredTemplateRenderer.BlockOutcome.EMPTY_RESULT
                                        : StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                                formattedJoined,
                                null,
                                false,
                                resolutionMode == InquiryResolutionMode.SITUATIONAL_MODE
                                        ? SituationalContextResolver.SIGNAL_SITUATIONAL_POLICY
                                        : null,
                                needsContextualPolicy
                        );
                    }
                },
                // === NHỊP 2 (pass == 2 — Bồi Phụ Thuộc Ngữ Cảnh & ActionRegistry trên RAM cho ô chưa SEALED) ===
                unsealedSlot -> {
                    if (unsealedSlot == dbSlot) {
                        resolver.enrichAndSealSlotAtPass2(unsealedSlot, currentUser, userMessage);
                        if (unsealedSlot.getActionSupportGuidance() != null
                                && !unsealedSlot.getActionSupportGuidance().isBlank()) {
                            databaseFactBlocks.add(unsealedSlot.getActionSupportGuidance());
                        }
                    } else if (unsealedSlot == policySlot) {
                        Long uid = currentUser != null ? currentUser.getId() : null;
                        var ctxRes = resolver.resolveContextualPolicyQuery(userMessage, userMessage, uid, conversationEntityMemory);
                        String supplementedText = null;
                        if ((policyChunkBlocks.isEmpty() || SituationalContextResolver.hasContextualCarryOverCue(userMessage))
                                && !ctxRes.resolvedQuery().equalsIgnoreCase(userMessage)) {
                            List<PolicyEmbeddingService.ScoredChunk> ctxChunks = embeddingService.searchRelevantChunks(
                                    ctxRes.resolvedQuery(), authorizedPolicyIds, TOP_K, SIMILARITY_THRESHOLD);
                            if (ctxChunks == null || ctxChunks.isEmpty()) {
                                ctxChunks = embeddingService.searchRelevantChunks(
                                        ctxRes.resolvedQuery(), authorizedPolicyIds, TOP_K, PolicySearchTool.SOFT_FALLBACK_THRESHOLD);
                            }
                            if (ctxChunks != null && !ctxChunks.isEmpty()) {
                                ConversationReplyComposer.FormattedPolicyResult formatted = formatOfflinePolicyChunks(ctxChunks);
                                policyChunkBlocks.clear();
                                policyChunkBlocks.addAll(formatted.chunkBlocks());
                                sourceItems.clear();
                                sourceItems.addAll(formatted.sources());
                                supplementedText = String.join("\n\n", formatted.chunkBlocks());
                            }
                        }
                        if (policyChunkBlocks.isEmpty() && resolutionMode == InquiryResolutionMode.SITUATIONAL_MODE) {
                            List<PolicyEmbeddingService.ScoredChunk> softChunks = embeddingService.searchRelevantChunks(
                                    userMessage, authorizedPolicyIds, TOP_K, PolicySearchTool.SOFT_FALLBACK_THRESHOLD);
                            if (softChunks != null && !softChunks.isEmpty()) {
                                ConversationReplyComposer.FormattedPolicyResult formatted = formatOfflinePolicyChunks(softChunks);
                                policyChunkBlocks.addAll(formatted.chunkBlocks());
                                sourceItems.addAll(formatted.sources());
                                supplementedText = String.join("\n\n", formatted.chunkBlocks());
                            }
                        }
                        String evidenceForMatch = supplementedText != null ? supplementedText : unsealedSlot.getPrimaryEvidenceText();
                        var actionSupport = resolver.resolveAuthorizedActionSupport(
                                currentUser,
                                "POLICY",
                                SituationalContextResolver.SIGNAL_SITUATIONAL_POLICY,
                                userMessage + " " + ctxRes.resolvedQuery(),
                                evidenceForMatch
                        );
                        unsealedSlot.enrichAndSealAtPass2(
                                ctxRes.resolvedQuery(),
                                supplementedText,
                                actionSupport.matchedActionCodes(),
                                actionSupport.formattedGuidance(),
                                ctxRes.contextCarriedOver() ? "CONTEXTUAL_CARRY_OVER_PASS_2" : "SITUATIONAL_CONVERGED_PASS_2"
                        );
                        // Nếu đã có dữ kiện hoặc quy chế trong lượt hỏi tình huống, đính kèm hướng dẫn đơn từ ActionRegistry
                        if (actionSupport.hasGuidance()
                                && (!databaseFactBlocks.isEmpty() || !policyChunkBlocks.isEmpty())
                                && !databaseFactBlocks.contains(actionSupport.formattedGuidance())) {
                            databaseFactBlocks.add(actionSupport.formattedGuidance());
                        }
                    }
                }
        );

        QueryPlanExecutor.ExecutionResult queryExecution = queryExecHolder[0];
        if (specialNonAnswerHolder[0] && queryExecution != null) {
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
                    true,
                    queryExecution,
                    draftBoard
            );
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
                authoritativeDbOnlyHolder[0],
                queryExecution,
                draftBoard
        );
    }

    private ConversationReplyComposer.FormattedPolicyResult formatOfflinePolicyChunks(
            List<PolicyEmbeddingService.ScoredChunk> relevantChunks) {
        if (relevantChunks == null || relevantChunks.isEmpty()) {
            return ConversationReplyComposer.FormattedPolicyResult.empty();
        }
        Map<Long, Policy> policyMap = policyRepository != null
                ? policyRepository.findAllById(
                        relevantChunks.stream().map(PolicyEmbeddingService.ScoredChunk::getPolicyId).collect(Collectors.toSet()))
                        .stream().collect(Collectors.toMap(Policy::getId, p -> p))
                : Collections.emptyMap();
        return ConversationReplyComposer.formatPolicyChunks(relevantChunks, policyMap);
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

    /**
     * [GENERIC_ENTITY_MEMORY] Trích xuất mọi thực thể hệ thống (User, Department, Branch, Shift, Policy,
     * LeaveType, JobTitle...) xuất hiện trong câu trả lời và câu hỏi người dùng, ghi vào ConversationEntityMemory.
     */
    private void captureMentionedEntities(Long ownerId, String userMessage, ChatResponse response) {
        if (ownerId == null || conversationEntityMemory == null || entitySchemaRegistry == null) {
            return;
        }
        try {
            String replyText = (response != null && response.getReply() != null) ? response.getReply() : "";
            String combined = (userMessage != null && !userMessage.isBlank())
                    ? (replyText.isBlank() ? userMessage : replyText + "\n" + userMessage)
                    : replyText;
            if (combined.isBlank()) {
                return;
            }
            var mentioned = entitySchemaRegistry.extractMentionedEntities(combined);
            if (mentioned != null && !mentioned.isEmpty()) {
                conversationEntityMemory.recordMentionedEntities(ownerId, mentioned);
            }
        } catch (Exception e) {
            log.debug("[GENERIC_ENTITY_MEMORY] Bỏ qua lỗi quét thực thể từ phản hồi/câu hỏi: {}", e.getMessage());
        }
    }

    private void captureMentionedEntities(Long ownerId, ChatResponse response) {
        captureMentionedEntities(ownerId, null, response);
    }

    private boolean isPurePolicyOrHypothetical(String userMessage) {
        boolean asksPolicyOrHypothetical = userMessage.matches(
                "(?iu).*(?:quy định|quy chế|nội quy|chính sách|phúc lợi|chế độ|điều khoản|hướng dẫn).*")
                || SituationalContextResolver.isSituationalInquiry(userMessage)
                || SituationalContextResolver.hasContextualCarryOverCue(userMessage);
        boolean asksPersonalOrDirectoryDb = userMessage.matches(
                "(?iu).*(?:danh sách|nhân viên|của tôi|của mình|(?:^|\\s)nay\\s+(?:tôi|mình|em)|hôm\\s+(?:nay|qua)|(?:tuần|tháng)\\s+này|tôi đã|tôi còn|phép năm còn|quân số|ai làm|ai đi muộn).*");
        return asksPolicyOrHypothetical && !asksPersonalOrDirectoryDb;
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

    private record AuthorizedPolicyScope(Set<Long> policyIds, long versionStamp) {}

    private List<PolicyEmbeddingService.ScoredChunk> searchPolicyChunks(String userMessage, Set<Long> authorizedPolicyIds) {
        String searchQuery = buildNeutralRagQuery(userMessage);
        List<PolicyEmbeddingService.ScoredChunk> relevantChunks = embeddingService.searchRelevantChunks(
                searchQuery, authorizedPolicyIds, TOP_K, SIMILARITY_THRESHOLD);
        if (relevantChunks.isEmpty() && !searchQuery.equals(userMessage)) {
            relevantChunks = embeddingService.searchRelevantChunks(
                    userMessage, authorizedPolicyIds, TOP_K, SIMILARITY_THRESHOLD);
        }
        return relevantChunks;
    }

    private void publishOfflineOrRefinedEvent(
            Long userId,
            String userMessage,
            CanonicalTurnBundle bundle,
            String finalReply,
            boolean onlineModelUsed,
            Long usedExemplarId,
            Long usedPatternId) {
        if (eventPublisher == null) {
            return;
        }
        try {
            eventPublisher.publishEvent(new ChatbotTurnCompletedEvent(
                    userId, userMessage, bundle, finalReply, Collections.emptyList(),
                    onlineModelUsed, usedExemplarId, usedPatternId));
        } catch (Exception ignored) {
        }
    }

    private AuthorizedPolicyScope resolveAuthorizedPolicyScope(User currentUser, UserContextSnapshot snapshot) {
        if (policyRepository == null) {
            return new AuthorizedPolicyScope(Collections.emptySet(), 0L);
        }
        List<Policy> activePolicies = policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc();
        if (activePolicies == null || activePolicies.isEmpty()) {
            return new AuthorizedPolicyScope(Collections.emptySet(), 0L);
        }
        String role = snapshot != null && snapshot.role() != null ? snapshot.role() : "ROLE_EMPLOYEE";
        boolean isPrivileged = "ROLE_ADMIN".equals(role) || "ROLE_HR".equals(role) || "ROLE_DIRECTOR".equals(role);
        boolean isManager = isPrivileged || "ROLE_MANAGER".equals(role);
        Long userDeptId = snapshot != null ? snapshot.departmentId() : null;

        Set<Long> ids = new LinkedHashSet<>();
        long maxStamp = 0L;
        for (Policy p : activePolicies) {
            if (isPolicyVisibleToUser(p, isPrivileged, isManager, userDeptId)) {
                ids.add(p.getId());
                if (p.getUpdatedAt() != null) {
                    maxStamp = Math.max(maxStamp, p.getUpdatedAt().getTime());
                }
            }
        }
        return new AuthorizedPolicyScope(ids, maxStamp);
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
