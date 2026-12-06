package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.cache.PublicPolicyAnswerCache;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Cổng vào gọn sạch của module Chatbot:
 * - Mở/tải hội thoại & đồ thị thực thể ({@link ChatConversationService}, {@link ConversationEntityMemory}).
 * - Xử lý lệnh xác nhận/hủy phiên tạo đơn đang mở ({@link GenericActionOrchestrator}).
 * - Điều phối toàn bộ suy luận & truy vấn qua 1 lõi ReAct duy nhất ({@link UnifiedAgentOrchestrator}).
 */
@Slf4j
@Service
public class PolicyChatService {

    private static final Pattern SESSION_ACTION_CMD = Pattern.compile(
            "(?iu)^(?:(?:thôi\\s+)?(?:hủy|huỷ|thôi|bỏ qua|không tạo nữa|không cần nữa|cancel|dừng lại)(?:\\s+(?:đi|nhé|ạ|nha))?"
                    + "|(?:có|ừ|ok|đồng ý|đúng|tạo đi|ok tạo đi|xác nhận|tạo giúp tôi|gửi đi|đồng ý tạo))\\s*[.!]?$"
    );

    private final PolicyRepository policyRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final UnifiedAgentOrchestrator unifiedAgentOrchestrator;

    @Autowired(required = false)
    private ChatConversationService chatConversationService;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    @Autowired(required = false)
    private GenericActionOrchestrator genericActionOrchestrator;

    @Autowired(required = false)
    private PublicPolicyAnswerCache publicPolicyAnswerCache;

    @Autowired(required = false)
    private OnlineModelCircuitBreaker circuitBreaker;

    @Autowired(required = false)
    @Qualifier("chatbotAsyncExecutor")
    private Executor asyncExecutor;

    @Autowired
    public PolicyChatService(
            PolicyRepository policyRepository,
            AuthenticatedUserService authenticatedUserService,
            UnifiedAgentOrchestrator unifiedAgentOrchestrator) {
        this.policyRepository = policyRepository;
        this.authenticatedUserService = authenticatedUserService;
        this.unifiedAgentOrchestrator = unifiedAgentOrchestrator;
    }

    public ChatResponse chat(ChatRequest request) {
        String question = request != null && request.getMessage() != null ? request.getMessage().trim() : "";
        User currentUser = authenticatedUserService != null ? authenticatedUserService.getCurrentUser() : null;
        Long userId = currentUser != null ? currentUser.getId() : null;
        String conversationId = null;

        if (chatConversationService != null && userId != null) {
            conversationId = chatConversationService.open(request != null ? request.getConversationId() : null, userId);
        }
        String previousScope = conversationEntityMemory != null ? conversationEntityMemory.currentConversationId() : null;
        if (conversationEntityMemory != null) {
            conversationEntityMemory.useConversation(conversationId);
        }

        try {
            if (question.isBlank()) {
                return attachConversationId(ChatResponse.builder()
                        .reply("Bạn muốn hỏi thông tin gì về nhân sự, chấm công, nghỉ phép hay quy chế công ty?")
                        .fallback(false)
                        .build(), conversationId);
            }

            hydrateConversationMemory(conversationId, userId);
            String contactAdvice = buildContactAdvice(currentUser);

            // 1. Nếu đang có phiên tạo đơn mở và người dùng gõ lệnh xác nhận / hủy -> xử lý tất định ngay
            if (genericActionOrchestrator != null && currentUser != null
                    && conversationEntityMemory != null
                    && conversationEntityMemory.getDialogueSession(userId).isPresent()
                    && SESSION_ACTION_CMD.matcher(question).matches()) {
                Optional<ChatResponse> actionResp = genericActionOrchestrator.orchestrate(question, currentUser, contactAdvice);
                if (actionResp.isPresent()) {
                    ChatResponse resp = attachConversationId(actionResp.get(), conversationId);
                    persistTurn(conversationId, userId, question, resp.getReply());
                    return resp;
                }
            }

            // 2. Xác định danh sách quy chế trong phạm vi quyền
            Set<Long> authorizedPolicyIds = resolveAuthorizedPolicyIds(currentUser);

            // 3. Chạy vòng lặp ReAct Agent duy nhất
            if (circuitBreaker != null && !circuitBreaker.allowRequest()) {
                return attachConversationId(ChatResponse.builder()
                        .reply("Trợ lý AI đang tạm bận kết nối tới mô hình xử lý. Vui lòng thử lại sau ít phút.")
                        .fallback(true)
                        .contactAdvice(contactAdvice)
                        .build(), conversationId);
            }

            long startedAt = System.currentTimeMillis();
            UnifiedAgentOrchestrator.AgentLoopOutcome outcome = unifiedAgentOrchestrator != null
                    ? unifiedAgentOrchestrator.runLoopWithOutcome(question, currentUser, authorizedPolicyIds, contactAdvice)
                    : UnifiedAgentOrchestrator.AgentLoopOutcome.emptyNoError();

            if (outcome.modelError() && circuitBreaker != null) {
                circuitBreaker.recordFailure();
            } else if (!outcome.modelError() && circuitBreaker != null) {
                circuitBreaker.recordSuccess();
            }

            if (outcome.result().isPresent()) {
                UnifiedAgentOrchestrator.AgentTurnResult turnResult = outcome.result().get();
                ChatResponse resp = attachConversationId(turnResult.response(), conversationId);
                log.info("[CHATBOT_REACT] latencyMs={} cacheable={}",
                        System.currentTimeMillis() - startedAt, turnResult.publicPolicyCacheable());
                persistTurn(conversationId, userId, question, resp.getReply());
                return resp;
            }

            ChatResponse fallback = attachConversationId(ChatResponse.builder()
                    .reply("Hiện tại trợ lý AI chưa thể xử lý yêu cầu này. Vui lòng thử diễn đạt cụ thể hơn hoặc liên hệ bộ phận HR.")
                    .fallback(true)
                    .contactAdvice(contactAdvice)
                    .build(), conversationId);
            persistTurn(conversationId, userId, question, fallback.getReply());
            return fallback;
        } finally {
            if (conversationEntityMemory != null) {
                conversationEntityMemory.useConversation(previousScope);
            }
        }
    }

    private void hydrateConversationMemory(String conversationId, Long userId) {
        if (chatConversationService == null || conversationEntityMemory == null || conversationId == null || userId == null) {
            return;
        }
        if (conversationEntityMemory.getSnapshot(userId).isEmpty()) {
            ConversationEntityMemory.TurnSnapshot persisted = chatConversationService.loadFocus(conversationId, userId);
            if (persisted != null) {
                conversationEntityMemory.restoreSnapshot(userId, persisted);
            }
        }
        if (conversationEntityMemory.getRecentTurns(userId).isEmpty()) {
            List<ChatTurnItem> history = chatConversationService.history(conversationId, userId);
            if (history != null && !history.isEmpty()) {
                conversationEntityMemory.restoreRecentTurns(userId, history);
            }
        }
    }

    private void persistTurn(String conversationId, Long userId, String question, String reply) {
        if (userId == null || reply == null) return;
        if (conversationEntityMemory != null) {
            conversationEntityMemory.appendTurnToCache(userId, question, reply);
        }
        if (chatConversationService == null || conversationId == null) return;
        ConversationEntityMemory.TurnSnapshot snapshot = conversationEntityMemory != null
                ? conversationEntityMemory.getSnapshot(userId).orElse(null)
                : null;
        Runnable task = () -> {
            try {
                chatConversationService.append(conversationId, userId, question, reply);
                if (snapshot != null) {
                    chatConversationService.saveFocus(conversationId, userId, snapshot);
                }
            } catch (Exception e) {
                log.warn("[CHATBOT_REACT] Không thể lưu lịch sử hội thoại {}: {}", conversationId, e.getMessage());
            }
        };
        if (asyncExecutor != null) {
            asyncExecutor.execute(task);
        } else {
            task.run();
        }
    }

    private boolean hasRecentHistory(Long userId) {
        return conversationEntityMemory != null && userId != null
                && !conversationEntityMemory.getRecentTurns(userId).isEmpty();
    }

    private Set<Long> resolveAuthorizedPolicyIds(User currentUser) {
        if (policyRepository == null) return Collections.emptySet();
        List<Policy> activePolicies = policyRepository.findAll().stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsActive()))
                .toList();
        if (currentUser == null) {
            return activePolicies.stream()
                    .filter(p -> p.getVisibility() == PolicyVisibility.PUBLIC)
                    .map(Policy::getId)
                    .collect(Collectors.toSet());
        }
        boolean isPrivileged = "ROLE_ADMIN".equalsIgnoreCase(currentUser.getRole())
                || "ROLE_HR".equalsIgnoreCase(currentUser.getRole());
        Long userDeptId = currentUser.getDepartmentEntity() != null ? currentUser.getDepartmentEntity().getId() : null;
        return activePolicies.stream()
                .filter(p -> isPrivileged
                        || p.getVisibility() == PolicyVisibility.PUBLIC
                        || (p.getDepartment() != null && Objects.equals(p.getDepartment().getId(), userDeptId)))
                .map(Policy::getId)
                .collect(Collectors.toSet());
    }

    private String buildContactAdvice(User currentUser) {
        if (currentUser == null) return null;
        if (currentUser.getDepartmentEntity() != null && currentUser.getDepartmentEntity().getManager() != null) {
            User mgr = currentUser.getDepartmentEntity().getManager();
            if (!Objects.equals(mgr.getId(), currentUser.getId())) {
                return "Nếu cần hỗ trợ thêm, bạn có thể liên hệ quản lý trực tiếp " + mgr.getFullName()
                        + (mgr.getEmail() != null ? " (" + mgr.getEmail() + ")" : "") + ".";
            }
        }
        return null;
    }

    private ChatResponse attachConversationId(ChatResponse response, String conversationId) {
        if (response != null && conversationId != null && response.getConversationId() == null) {
            response.setConversationId(conversationId);
        }
        return response;
    }
}
