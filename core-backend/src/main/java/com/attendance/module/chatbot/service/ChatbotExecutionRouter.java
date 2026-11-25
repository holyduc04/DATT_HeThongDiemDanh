package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.engine.learning.AsyncLearningListener;
import com.attendance.module.chatbot.engine.learning.ResponseStyleDistiller;
import com.attendance.module.chatbot.engine.learning.ToolRecipeDistiller;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Tầng quyết định điều hướng duy nhất của Chatbot ({@code ChatbotExecutionRouter}):
 * - Tách sạch đích thực thi ({@link ExecutionTarget}: chỉ gồm {@code OFFLINE} và {@code ONLINE})
 *   với lý do chi tiết ({@link RoutingDecision#reason()}).
 * - Tích hợp Bộ đánh giá bác bỏ ngay ở cửa vào:
 *   1. Explicit Rejection ("sai rồi", "nhầm rồi", "không phải", "của X mà ??", ...)
 *   2. Implicit Re-ask Rejection (hỏi lặp câu giống nhau / cosine >= 0.85 trong <= 60 giây)
 *   => Phạt ngay mẫu vừa dùng trên cả DB lẫn RAM (is_verified = false) và ép lượt hiện tại đi ONLINE.
 */
@Slf4j
@Component
public class ChatbotExecutionRouter {

    public static final double LEARNED_FAST_PATH_THRESHOLD = 0.92;
    public static final double IMPLICIT_REASK_SIMILARITY_THRESHOLD = 0.85;
    public static final long IMPLICIT_REASK_WINDOW_SECONDS = 60L;

    private static final Pattern EXPLICIT_REJECTION_DIRECT = Pattern.compile(
            "(?iu).*(?:sai rồi|sai roi|không phải|khong phai|ko phải|ko phai|nhầm rồi|nham roi"
                    + "|trả lời sai|tra loi sai|không đúng|khong dung|ko đúng|ko dung"
                    + "|tôi hỏi cái khác|chứ không phải|chứ ko phải|cơ mà|co ma).*"
    );

    private static final Pattern EXPLICIT_REJECTION_CORRECTION = Pattern.compile(
            "(?iu)^(?:ý tôi là|y toi la|tôi hỏi|toi hoi|mình hỏi|minh hoi|em hỏi|em hoi"
                    + "|của|cua|phòng|phong|chi nhánh|chi nhanh|anh|chị|chi|người|nguoi"
                    + "|ca|lương|luong|phép|phep).*\\bmà\\s*[?!.]*$"
    );

    /**
     * Đích thực thi gọn sạch: chỉ có đúng 2 nhánh OFFLINE và ONLINE.
     */
    public enum ExecutionTarget {
        OFFLINE,
        ONLINE
    }

    public record RoutingDecision(
            ExecutionTarget target,
            String reason,
            Long matchedExemplarId,
            boolean rejectionTriggered
    ) {}

    public record RoutingContext(
            Long userId,
            String userMessage,
            boolean activeActionSessionCmd,
            boolean publicPolicyCacheHit,
            boolean onlineAvailable,
            boolean circuitOpen,
            boolean forceOffline
    ) {}

    public record LastTurnRecord(
            String userMessage,
            Long exemplarId,
            List<Long> patternIds,
            Instant timestamp
    ) {
        public LastTurnRecord {
            patternIds = patternIds != null ? List.copyOf(patternIds) : Collections.emptyList();
        }
    }

    @Autowired(required = false)
    private ChatbotExemplarService chatbotExemplarService;

    @Autowired(required = false)
    private ToolRecipeDistiller toolRecipeDistiller;

    @Autowired(required = false)
    private ResponseStyleDistiller responseStyleDistiller;

    @Autowired(required = false)
    private AsyncLearningListener asyncLearningListener;

    private final ConcurrentHashMap<Long, LastTurnRecord> lastTurnByUser = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, String> lastRejectedOriginalQueryByUser = new ConcurrentHashMap<>();
    private Clock clock = Clock.systemUTC();

    @Autowired
    public ChatbotExecutionRouter() {
    }

    public ChatbotExecutionRouter(
            ChatbotExemplarService chatbotExemplarService,
            ToolRecipeDistiller toolRecipeDistiller,
            ResponseStyleDistiller responseStyleDistiller,
            Clock clock) {
        this.chatbotExemplarService = chatbotExemplarService;
        this.toolRecipeDistiller = toolRecipeDistiller;
        this.responseStyleDistiller = responseStyleDistiller;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Đánh giá điều hướng đầu lượt (< 1ms nếu trúng RAM HashMap).
     */
    public RoutingDecision decide(RoutingContext ctx) {
        long startNanos = System.nanoTime();
        RoutingDecision decision = evaluate(ctx);
        long checkUs = (System.nanoTime() - startNanos) / 1_000L;
        log.info("[CHATBOT_ROUTER] target={} reason={} exemplarId={} rejection={} checkUs={}",
                decision.target(), decision.reason(), decision.matchedExemplarId(),
                decision.rejectionTriggered(), checkUs);
        return decision;
    }

    /**
     * Ghi nhận mẫu/câu hỏi vừa dùng của user để phục vụ bộ phát hiện bác bỏ ở lượt kế tiếp.
     */
    public void recordLastTurn(Long userId, String userMessage, Long exemplarId, List<Long> patternIds) {
        if (userId == null || userMessage == null || userMessage.isBlank()) {
            return;
        }
        lastTurnByUser.put(userId, new LastTurnRecord(
                userMessage.trim(),
                exemplarId,
                patternIds != null ? patternIds : Collections.emptyList(),
                clock.instant()
        ));
    }

    public Optional<LastTurnRecord> getLastTurn(Long userId) {
        return userId != null ? Optional.ofNullable(lastTurnByUser.get(userId)) : Optional.empty();
    }

    /**
     * Gắn ngược {@code exemplarId} vừa được chưng cất ở nền sau lượt {@code ONLINE} vào {@code lastTurnByUser},
     * giúp lượt kế tiếp nếu user chê sai ({@code EXPLICIT} rejection) có thể phạt & xóa sạch ngay mẫu sai vừa sinh ra.
     */
    public void attachLearnedExemplar(Long userId, String userMessage, Long exemplarId) {
        if (userId == null || exemplarId == null) {
            return;
        }
        lastTurnByUser.computeIfPresent(userId, (uid, existing) -> {
            if (existing.exemplarId() != null) {
                return existing;
            }
            if (userMessage != null && existing.userMessage() != null
                    && !normalizeSimple(userMessage).equals(normalizeSimple(existing.userMessage()))) {
                return existing;
            }
            return new LastTurnRecord(existing.userMessage(), exemplarId, existing.patternIds(), existing.timestamp());
        });
    }

    /**
     * Lấy và tiêu thụ câu hỏi gốc của lượt bị user bác bỏ (sạch, không chứa từ chê),
     * dùng để học lại công thức đúng sau khi lượt {@code ONLINE_RECOVERY} thành công.
     */
    public Optional<String> consumeRejectedOriginalQuery(Long userId) {
        if (userId == null) {
            return Optional.empty();
        }
        String q = lastRejectedOriginalQueryByUser.remove(userId);
        return (q != null && !q.isBlank()) ? Optional.of(q) : Optional.empty();
    }

    public void clearLastTurn(Long userId) {
        if (userId != null) {
            lastTurnByUser.remove(userId);
            lastRejectedOriginalQueryByUser.remove(userId);
        }
    }

    public static boolean isExplicitRejection(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }
        String trimmed = userMessage.trim();
        return EXPLICIT_REJECTION_DIRECT.matcher(trimmed).matches()
                || EXPLICIT_REJECTION_CORRECTION.matcher(trimmed).matches();
    }

    private RoutingDecision evaluate(RoutingContext ctx) {
        if (ctx == null || ctx.userMessage() == null || ctx.userMessage().isBlank()) {
            return new RoutingDecision(ExecutionTarget.OFFLINE, "EMPTY_MESSAGE", null, false);
        }

        String msg = ctx.userMessage().trim();
        Long userId = ctx.userId();

        // (A1) Explicit Rejection ngay ở cửa vào
        if (isExplicitRejection(msg)) {
            penalizeLastTurn(userId, "EXPLICIT");
            return routeRejectionRecovery(ctx, "REJECTION_EXPLICIT");
        }

        // (A2) Implicit Re-ask Rejection: user hỏi lặp câu tương đồng (>= 0.85) trong <= 60 giây
        if (userId != null && isImplicitReaskRejection(userId, msg)) {
            penalizeLastTurn(userId, "IMPLICIT_REASK");
            return routeRejectionRecovery(ctx, "REJECTION_IMPLICIT_REASK");
        }

        // (B) Đang mở phiên Action & khớp lệnh xác nhận/hủy
        if (ctx.activeActionSessionCmd()) {
            return new RoutingDecision(ExecutionTarget.OFFLINE, "ACTIVE_ACTION_SESSION", null, false);
        }

        // (C) Câu quy chế PUBLIC trúng PublicPolicyAnswerCache
        if (ctx.publicPolicyCacheHit()) {
            return new RoutingDecision(ExecutionTarget.OFFLINE, "PUBLIC_POLICY_CACHE", null, false);
        }

        // (D) Trúng ExemplarMemoryIndex 2 tầng trong RAM (Exact Hash O(1) hoặc Vector >= 0.92)
        if (chatbotExemplarService != null) {
            Optional<ChatbotExemplarService.FastPathMatch> matchOpt =
                    chatbotExemplarService.findVerifiedFastPath(msg, LEARNED_FAST_PATH_THRESHOLD);
            if (matchOpt.isPresent()) {
                var match = matchOpt.get();
                String reason = match.tier() == ChatbotExemplarService.MatchTier.EXACT_HASH
                        ? "LEARNED_EXEMPLAR_EXACT"
                        : "LEARNED_EXEMPLAR_VECTOR";
                return new RoutingDecision(ExecutionTarget.OFFLINE, reason, match.exemplar().getId(), false);
            }
        }

        // (E) Còn lại: câu mới chưa học / câu ghép mới / quy chế mới
        if (ctx.forceOffline()) {
            return new RoutingDecision(ExecutionTarget.OFFLINE, "FORCE_OFFLINE", null, false);
        }
        if (!ctx.onlineAvailable()) {
            return new RoutingDecision(ExecutionTarget.OFFLINE, "ONLINE_UNAVAILABLE", null, false);
        }
        if (ctx.circuitOpen()) {
            return new RoutingDecision(ExecutionTarget.OFFLINE, "CIRCUIT_OPEN", null, false);
        }
        return new RoutingDecision(ExecutionTarget.ONLINE, "NEW_OR_UNLEARNED_QUERY", null, false);
    }

    private RoutingDecision routeRejectionRecovery(RoutingContext ctx, String baseReason) {
        if (ctx.onlineAvailable() && !ctx.forceOffline()) {
            return new RoutingDecision(ExecutionTarget.ONLINE, baseReason, null, true);
        }
        return new RoutingDecision(ExecutionTarget.OFFLINE, baseReason + "_OFFLINE_ONLY", null, true);
    }

    private boolean isImplicitReaskRejection(Long userId, String currentMessage) {
        LastTurnRecord prev = lastTurnByUser.get(userId);
        if (prev == null || prev.userMessage() == null || prev.timestamp() == null) {
            return false;
        }
        // Chỉ coi hỏi lặp trong 60s là bác bỏ ngầm khi lượt trước thực sự chạy mẫu Offline đã học
        // (nếu lượt trước là ONLINE hoặc PUBLIC_POLICY_CACHE thì không kích hoạt rejection).
        if (prev.exemplarId() == null && prev.patternIds().isEmpty()) {
            return false;
        }
        long elapsedSeconds = Duration.between(prev.timestamp(), clock.instant()).getSeconds();
        if (elapsedSeconds < 0 || elapsedSeconds > IMPLICIT_REASK_WINDOW_SECONDS) {
            return false;
        }
        double sim = chatbotExemplarService != null
                ? chatbotExemplarService.computeQuerySimilarity(currentMessage, prev.userMessage())
                : (normalizeSimple(currentMessage).equals(normalizeSimple(prev.userMessage())) ? 1.0 : 0.0);
        return sim >= IMPLICIT_REASK_SIMILARITY_THRESHOLD;
    }

    private void penalizeLastTurn(Long userId, String rejectionType) {
        if (userId == null) {
            return;
        }
        if (asyncLearningListener != null) {
            asyncLearningListener.clearLastUsed(userId);
        }
        LastTurnRecord prev = lastTurnByUser.remove(userId);
        if (prev == null) {
            return;
        }
        if (prev.userMessage() != null && !prev.userMessage().isBlank() && !isExplicitRejection(prev.userMessage())) {
            lastRejectedOriginalQueryByUser.put(userId, prev.userMessage());
        }
        if (prev.exemplarId() != null && toolRecipeDistiller != null) {
            toolRecipeDistiller.recordNegativeFeedback(prev.exemplarId());
        }
        if (!prev.patternIds().isEmpty() && responseStyleDistiller != null) {
            responseStyleDistiller.recordNegativeFeedbackAll(prev.patternIds());
        }
        log.info("[CHATBOT_REJECTION] type={} userId={} penalizedExemplarId={} penalizedPatternIds={}",
                rejectionType, userId, prev.exemplarId(), prev.patternIds());
    }

    private static String normalizeSimple(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
