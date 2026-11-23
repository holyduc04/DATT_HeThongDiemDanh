package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.cache.PublicPolicyAnswerCache;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.DialogueSession;
import com.attendance.module.chatbot.engine.context.DialogueState;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.learning.ChatbotTurnCompletedEvent;
import com.attendance.module.chatbot.engine.learning.LearnedResponseRenderer;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker;
import com.attendance.module.chatbot.engine.subject.SeedType;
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
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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

    @Value("${attendance.chatbot.online-timeout-ms:3500}")
    private long onlineTimeoutMs = 3500L;

    // [SELF_LEARNING] Kho Exemplar đã xác minh để kích hoạt Tầng 3 LEARNED_FAST_PATH (< 50ms, 0 LLM)
    @Autowired(required = false)
    private ChatbotExemplarService chatbotExemplarService;

    // [GENERIC_ENTITY_MEMORY] Quét tổng quát mọi thực thể hệ thống (User/Department/Branch/Shift/Policy/...) trong câu trả lời
    @Autowired(required = false)
    private com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry entitySchemaRegistry;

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
                captureMentionedEntities(owner.getId(), res);
            }
            return res;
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

            // [GENERIC_ENTITY_MEMORY] Quét tổng quát mọi thực thể hệ thống xuất hiện trong câu trả lời -> ghi vào bộ nhớ hội thoại
            Long ownerId = owner.getId();
            captureMentionedEntities(ownerId, response);

            // [PERF - ASYNC PERSISTENCE] Lưu ChatTurn & focus_json bất đồng bộ để giảm độ trễ trả về user
            String reqMsg = request.getMessage();
            String respReply = response.getReply();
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

        // TẦNG 2: PUBLIC_POLICY_CACHE (< 15ms, 0 LLM — trả ngay bất kể Online hay Offline)
        if (purePolicyQuery && publicPolicyAnswerCache != null) {
            Optional<ChatResponse> cached = publicPolicyAnswerCache.get(
                    userMessage, authorizedPolicyIds, policyScope.versionStamp(), contactAdvice);
            if (cached.isPresent()) {
                logRoute("PUBLIC_POLICY_CACHE", startNanos);
                return cached.get();
            }
        }

        // TẦNG 3a: DETERMINISTIC_FAST_PATH — Lệnh xác nhận/hủy khi phiên đơn đang mở (không cần gọi LLM)
        if (isDeterministicActiveSessionCommand(userMessage, userSnapshot.userId())) {
            OfflineExecutionOutcome sessionOutcome = executeCanonicalOfflineTurnDetailed(
                    userMessage, currentUser, authorizedPolicyIds, contactAdvice);
            if (sessionOutcome.bundle().hasDataOrPolicyOrAction() && sessionOutcome.bundle().canonicalReply() != null) {
                logRoute("DETERMINISTIC_FAST_PATH", startNanos);
                return sessionOutcome.bundle().toChatResponse(false);
            }
        }

        // TẦNG 3b: LEARNED_FAST_PATH — Nếu đã học & xác minh (is_verified=true) cả Exemplar lẫn ResponsePattern
        // -> lấy dữ liệu thật mới nhất từ Core + đổ vào khuôn đã học (< 50ms, 0 LLM)
        Long verifiedExemplarId = findVerifiedExemplarFastPathId(userMessage);
        if (verifiedExemplarId != null && learnedResponseRenderer != null) {
            OfflineExecutionOutcome learnedOutcome = executeCanonicalOfflineTurnDetailed(
                    userMessage, currentUser, authorizedPolicyIds, contactAdvice);
            CanonicalTurnBundle learnedBundle = learnedOutcome.bundle();
            if (learnedBundle.hasDataOrPolicyOrAction()) {
                var rendered = learnedResponseRenderer.render(learnedBundle);
                if (rendered.usedPatternId() != null && rendered.reply() != null && !rendered.reply().isBlank()) {
                    publishOfflineOrRefinedEvent(userSnapshot.userId(), userMessage, learnedBundle,
                            rendered.reply(), false, verifiedExemplarId, rendered.usedPatternId());
                    logRoute("LEARNED_FAST_PATH", startNanos);
                    return ChatResponse.builder()
                            .reply(rendered.reply())
                            .fallback(false)
                            .actionDraft(learnedBundle.actionDraft())
                            .sources(learnedBundle.sources())
                            .contactAdvice(learnedBundle.contactAdvice())
                            .build();
                }
            }
        }

        boolean forceOffline = "offline".equalsIgnoreCase(agentMode);
        OfflineExecutionOutcome hedgedOfflineOutcome = null;

        // TẦNG 4: ONLINE_TOOL_CALLING — Chỉ chạy khi Circuit Breaker cho phép; áp dụng Soft Deadline Race
        boolean canTryOnline = !forceOffline && unifiedAgentOrchestrator != null && unifiedAgentOrchestrator.isModelAvailable();
        if (canTryOnline) {
            boolean circuitAllowed = (circuitBreaker == null) || circuitBreaker.allowRequest();
            if (circuitAllowed) {
                // Nếu là câu read-only (không mutate DialogueSession), chạy song song Hedged Offline làm phương án dự phòng 0ms
                boolean safeForHedgedOffline = parallelExecutor != null && !isPotentiallyMutatingAction(userMessage, userSnapshot.userId());
                CompletableFuture<OfflineExecutionOutcome> offlineHedgeFuture = safeForHedgedOffline
                        ? CompletableFuture.supplyAsync(() -> executeCanonicalOfflineTurnDetailed(
                                userMessage, currentUser, authorizedPolicyIds, contactAdvice), parallelExecutor)
                        : null;

                Optional<ChatResponse> onlineResponse = executeOnlineWithSoftDeadline(
                        userMessage, currentUser, authorizedPolicyIds, contactAdvice);

                if (onlineResponse.isPresent()) {
                    if (circuitBreaker != null) circuitBreaker.recordSuccess();
                    if (offlineHedgeFuture != null) offlineHedgeFuture.cancel(true);
                    ChatResponse res = onlineResponse.get();
                    if (purePolicyQuery && publicPolicyAnswerCache != null
                            && res.getActionDraft() == null && res.getSources() != null && !res.getSources().isEmpty()) {
                        publicPolicyAnswerCache.put(userMessage, authorizedPolicyIds, policyScope.versionStamp(), res.getReply(), res.getSources());
                    }
                    logRoute("ONLINE_TOOL_CALLING", startNanos);
                    return res;
                }

                // Online trả empty / lỗi / vượt Soft Deadline -> thu kết quả Hedged Offline (đã xong sẵn ~0ms)
                if (offlineHedgeFuture != null) {
                    try {
                        hedgedOfflineOutcome = offlineHedgeFuture.get(500, TimeUnit.MILLISECONDS);
                    } catch (Exception ignored) {
                    }
                }
                log.info("[POLICY_CHAT_GATEWAY] Online Tool Calling không trả kết quả kịp thời, chuyển sang lõi Offline chuẩn.");
            } else {
                log.info("[POLICY_CHAT_GATEWAY] CircuitBreaker đang OPEN -> đi thẳng lõi Offline (< 50ms).");
            }
        }

        // TẦNG 5: OFFLINE_IN_SYSTEM — Phân tích trực tiếp trên cùng lõi trục dọc -> CanonicalTurnBundle
        OfflineExecutionOutcome outcome = (hedgedOfflineOutcome != null)
                ? hedgedOfflineOutcome
                : executeCanonicalOfflineTurnDetailed(userMessage, currentUser, authorizedPolicyIds, contactAdvice);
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
                && (circuitBreaker == null || circuitBreaker.allowRequest());
        if (allowRefiner) {
            String refined = refineWithModel(userMessage, bundle);
            if (refined != null && !refined.isBlank()) {
                if (circuitBreaker != null) circuitBreaker.recordSuccess();
                if (purePolicyQuery && publicPolicyAnswerCache != null && bundle.databaseFactBlocks().isEmpty()
                        && !bundle.sources().isEmpty()) {
                    publicPolicyAnswerCache.put(userMessage, authorizedPolicyIds, policyScope.versionStamp(), refined, bundle.sources());
                }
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

        // [SELF_LEARNING] Ở chế độ Offline, ưu tiên đổ CanonicalTurnBundle vào khuôn đã học (isVerified = true)
        Long usedPatternId = null;
        String finalReply = bundle.canonicalReply();
        if (learnedResponseRenderer != null && !outcome.deterministicOnly()) {
            var rendered = learnedResponseRenderer.render(bundle);
            if (rendered.reply() != null && !rendered.reply().isBlank()) {
                finalReply = rendered.reply();
                usedPatternId = rendered.usedPatternId();
            }
        }
        if (purePolicyQuery && publicPolicyAnswerCache != null && bundle.databaseFactBlocks().isEmpty()
                && bundle.actionEnvelope() == null && !bundle.sources().isEmpty()) {
            publicPolicyAnswerCache.put(userMessage, authorizedPolicyIds, policyScope.versionStamp(), finalReply, bundle.sources());
        }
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

    private Long findVerifiedExemplarFastPathId(String userMessage) {
        if (chatbotExemplarService == null || userMessage == null || userMessage.isBlank()) {
            return null;
        }
        try {
            var matches = chatbotExemplarService.findSimilarExemplars(userMessage, 1, LEARNED_FAST_PATH_THRESHOLD);
            if (matches != null && !matches.isEmpty()) {
                var top = matches.get(0).exemplar();
                if (top != null && Boolean.TRUE.equals(top.getIsVerified())) {
                    return top.getId();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void logRoute(String source, long startNanos) {
        long ms = (System.nanoTime() - startNanos) / 1_000_000L;
        log.info("[CHATBOT_ROUTE] source={} latencyMs={}", source, ms);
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

        // [ROOT_FIX] Không dùng danh sách từ khóa cứng để chặn QueryPlanExecutor hay Policy RAG nữa!
        // Sau khi qua câu xã giao (Tầng 1), 3 năng lực gốc (ACTION / DATA / POLICY) tự đánh giá:
        // nhánh nào có kết quả thì tự đóng góp vào CanonicalTurnBundle, không thì trả rỗng.
        boolean isPurePolicyOrHypothetical = isPurePolicyOrHypothetical(userMessage);

        List<String> databaseFactBlocks = new ArrayList<>();
        QueryPlanExecutor.ExecutionResult queryExecution = null;
        boolean shouldRunDb = !isPurePolicyOrHypothetical && queryPlanExecutor != null && currentUser != null;
        boolean shouldRunRag = embeddingService != null;

        // [PERF - PARALLEL CORE FAN-OUT] Nếu cần cả Query DB và Policy RAG -> chạy song song trên Virtual Threads
        CompletableFuture<QueryPlanExecutor.ExecutionResult> dbFuture = null;
        CompletableFuture<List<PolicyEmbeddingService.ScoredChunk>> ragFuture = null;

        if (shouldRunDb && shouldRunRag && parallelExecutor != null) {
            dbFuture = CompletableFuture.supplyAsync(() -> {
                try {
                    QueryPlanExecutor.ExecutionResult det = queryPlanExecutor.executeDeterministic(userMessage, currentUser);
                    return det != null ? det : queryPlanExecutor.execute(userMessage, currentUser);
                } catch (Exception e) {
                    log.warn("[CANONICAL_OFFLINE] QueryPlanExecutor bỏ qua do lỗi: {}", e.getMessage());
                    return null;
                }
            }, parallelExecutor);
            ragFuture = CompletableFuture.supplyAsync(() -> searchPolicyChunks(userMessage, authorizedPolicyIds), parallelExecutor);
            queryExecution = dbFuture.join();
        } else if (shouldRunDb) {
            try {
                QueryPlanExecutor.ExecutionResult det = queryPlanExecutor.executeDeterministic(userMessage, currentUser);
                queryExecution = det != null ? det : queryPlanExecutor.execute(userMessage, currentUser);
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
        if (!authoritativeDbOnly && embeddingService != null) {
            List<PolicyEmbeddingService.ScoredChunk> relevantChunks = (ragFuture != null)
                    ? ragFuture.join()
                    : searchPolicyChunks(userMessage, authorizedPolicyIds);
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

    /**
     * [GENERIC_ENTITY_MEMORY] Trích xuất mọi thực thể hệ thống (User, Department, Branch, Shift, Policy,
     * LeaveType, JobTitle...) xuất hiện trong câu trả lời và ghi vào ConversationEntityMemory tại 1 điểm duy nhất.
     */
    private void captureMentionedEntities(Long ownerId, ChatResponse response) {
        if (ownerId == null || response == null || response.getReply() == null || response.getReply().isBlank()
                || conversationEntityMemory == null || entitySchemaRegistry == null) {
            return;
        }
        try {
            var mentioned = entitySchemaRegistry.extractMentionedEntities(response.getReply());
            if (mentioned != null && !mentioned.isEmpty()) {
                conversationEntityMemory.recordMentionedEntities(ownerId, mentioned);
            }
        } catch (Exception e) {
            log.debug("[GENERIC_ENTITY_MEMORY] Bỏ qua lỗi quét thực thể từ phản hồi: {}", e.getMessage());
        }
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
