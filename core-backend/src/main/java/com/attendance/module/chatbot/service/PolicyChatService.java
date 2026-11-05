package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PolicyChatService {

    private final PolicyEmbeddingService embeddingService;
    private final GeminiChatClient chatClient;
    private final PolicyRepository policyRepository;
    private final AuthenticatedUserService authenticatedUserService;

    private static final double SIMILARITY_THRESHOLD = 0.70;
    private static final int TOP_K = 3;

    @Transactional(readOnly = true)
    public ChatResponse chat(ChatRequest request) {
        String userMessage = request.getMessage() != null ? request.getMessage().trim() : "";
        if (userMessage.isBlank()) {
            return ChatResponse.builder()
                    .reply("Xin chào! Tôi có thể giúp gì cho bạn về các quy chế, thời gian làm việc hoặc chính sách công ty?")
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .build();
        }

        User currentUser = resolveCurrentUser();
        String contactAdvice = resolveContactAdvice(currentUser);

        // 1. Phân quyền RBAC tài liệu: chỉ lấy ID các policy mà user có quyền xem
        Set<Long> authorizedPolicyIds = resolveAuthorizedPolicyIds(currentUser);

        // 2. Tìm kiếm vector tương đồng (RAG Retrieval)
        List<PolicyEmbeddingService.ScoredChunk> relevantChunks =
                embeddingService.searchRelevantChunks(userMessage, authorizedPolicyIds, TOP_K, SIMILARITY_THRESHOLD);

        // 3. Xử lý Fallback thông minh nếu không tìm thấy dữ liệu liên quan
        if (relevantChunks.isEmpty()) {
            log.info("No matching policy chunks for query: '{}'. Triggering smart fallback.", userMessage);
            String fallbackReply = String.format(
                    "Rất tiếc, trong các quy chế hiện hành của công ty chưa có quy định cụ thể về vấn đề này.\n\n"
                            + "👉 Gợi ý hỗ trợ: %s",
                    contactAdvice
            );
            return ChatResponse.builder()
                    .reply(fallbackReply)
                    .fallback(true)
                    .contactAdvice(contactAdvice)
                    .sources(Collections.emptyList())
                    .build();
        }

        // 4. Lập danh sách nguồn trích dẫn kèm file đính kèm (nếu có)
        Map<Long, Policy> policyMap = policyRepository.findAllById(
                relevantChunks.stream().map(PolicyEmbeddingService.ScoredChunk::getPolicyId).collect(Collectors.toSet())
        ).stream().collect(Collectors.toMap(Policy::getId, p -> p));

        List<ChatResponse.SourceItem> sourceItems = new ArrayList<>();
        StringBuilder contextBuilder = new StringBuilder();

        for (PolicyEmbeddingService.ScoredChunk chunk : relevantChunks) {
            Policy policy = policyMap.get(chunk.getPolicyId());
            String attachmentUrl = policy != null ? policy.getAttachmentUrl() : null;
            String attachmentName = policy != null ? policy.getAttachmentName() : null;
            String policyTitle = policy != null ? policy.getTitle() : "Quy chế nội bộ";

            sourceItems.add(ChatResponse.SourceItem.builder()
                    .policyId(chunk.getPolicyId())
                    .policyTitle(policyTitle)
                    .sectionCode(chunk.getSectionCode())
                    .sectionTitle(chunk.getTitle())
                    .attachmentUrl(attachmentUrl)
                    .attachmentName(attachmentName)
                    .score(chunk.getScore())
                    .build());

            contextBuilder.append("--- [").append(policyTitle).append("] ---\n")
                    .append(chunk.getContent()).append("\n\n");
        }

        // 5. Tạo System Instruction & Prompt cho Gemini Flash
        String systemInstruction = """
                Bạn là Trợ lý AI chuyên trách tư vấn Quy chế & Chính sách Nhân sự nội bộ của công ty.
                Nhiệm vụ của bạn là giải đáp thắc mắc của cán bộ nhân viên dựa trên các Điều khoản quy chế được cung cấp.
                
                QUY TẮC BẮT BUỘC:
                1. Trả lời CHÍNH XÁC dựa trên Ngữ cảnh được cung cấp. Tuyệt đối không tự suy diễn hoặc bịa đặt con số/quy định.
                2. Nêu rõ ràng tên Điều khoản hoặc quy định làm căn cứ trả lời.
                3. Nếu trong Ngữ cảnh không có đủ thông tin để trả lời câu hỏi, hãy lịch sự thông báo không có thông tin và hướng dẫn liên hệ Trưởng phòng hoặc HR.
                4. Trình bày ngắn gọn, mạch lạc, tôn trọng và chuyên nghiệp bằng tiếng Việt.
                """;

        String userPrompt = String.format(
                "NGỮ CẢNH QUY CHẾ ĐƯỢC TRÍCH XUẤT:\n%s\n\nCÂU HỎI CỦA NHÂN VIÊN:\n%s",
                contextBuilder.toString(),
                userMessage
        );

        String replyText;
        if (chatClient.isAvailable()) {
            replyText = chatClient.generateResponse(systemInstruction, userPrompt);
        } else {
            // Mock response nếu chưa có API Key
            replyText = generateMockAnswer(relevantChunks.get(0), sourceItems.get(0));
        }

        return ChatResponse.builder()
                .reply(replyText)
                .fallback(false)
                .contactAdvice(contactAdvice)
                .sources(sourceItems)
                .build();
    }

    private User resolveCurrentUser() {
        try {
            return authenticatedUserService.getCurrentUser();
        } catch (Exception e) {
            return null;
        }
    }

    private String resolveContactAdvice(User user) {
        if (user != null && user.getDepartmentEntity() != null) {
            Department dept = user.getDepartmentEntity();
            if (dept.getManager() != null) {
                User manager = dept.getManager();
                return String.format(
                        "Bạn vui lòng liên hệ trực tiếp với Trưởng phòng của bạn (anh/chị %s - %s) hoặc gửi email tới Phòng Nhân sự (hr@congty.com) để được giải đáp chi tiết nhé!",
                        manager.getFullName(), manager.getEmail()
                );
            }
        }
        return "Bạn vui lòng trao đổi trực tiếp với Trưởng phòng bộ phận hoặc gửi email tới Phòng Nhân sự (hr@congty.com) để được giải đáp chi tiết nhé!";
    }

    private Set<Long> resolveAuthorizedPolicyIds(User user) {
        List<Policy> allPolicies = policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc();
        Long userDeptId = (user != null) ? user.getDepartmentId() : null;

        return allPolicies.stream()
                .filter(p -> p.getVisibility() == PolicyVisibility.PUBLIC
                        || (userDeptId != null && p.getDepartment() != null && userDeptId.equals(p.getDepartment().getId())))
                .map(Policy::getId)
                .collect(Collectors.toSet());
    }

    private String generateMockAnswer(PolicyEmbeddingService.ScoredChunk chunk, ChatResponse.SourceItem source) {
        return String.format(
                "Theo quy định tại **%s** (%s):\n\n%s\n\n*(Thông tin được trích xuất từ %s)*",
                source.getSectionTitle(),
                source.getPolicyTitle(),
                chunk.getContent(),
                source.getAttachmentName() != null ? "tài liệu gốc: " + source.getAttachmentName() : "hệ thống quy chế nội bộ"
        );
    }
}
