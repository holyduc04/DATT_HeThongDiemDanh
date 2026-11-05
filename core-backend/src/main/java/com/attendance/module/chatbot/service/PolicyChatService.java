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

    private static final double SIMILARITY_THRESHOLD = 0.55;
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

            String effectiveInfo = policy != null && policy.getEffectiveFrom() != null
                    ? " - Hiệu lực: " + policy.getEffectiveFrom()
                    : "";
            contextBuilder.append("--- [").append(policyTitle).append(effectiveInfo).append("] ---\n")
                    .append(chunk.getContent()).append("\n\n");
        }

        // 5. Tạo System Instruction & Prompt cho Gemini LLM
        String systemInstruction = """
                Bạn là Trợ lý AI Nhân sự nội bộ thông minh, thân thiện và thấu hiểu của công ty.
                Nhiệm vụ của bạn là giải đáp các thắc mắc của cán bộ nhân viên về chấm công, thời gian làm việc, đi muộn, làm thêm giờ và các tình huống thực tế thường gặp.

                NGUYÊN TẮC BẮT BUỘC:
                1. THUẬT NGỮ THÂN THIỆN & CHUẨN MỰC:
                   - Đối với thời gian cho phép chấm công trễ đầu ca mà không tính lỗi: Luôn dùng thuật ngữ tự nhiên, thân thiện là "thời gian linh hoạt đầu giờ" hoặc "thời gian cho phép đi muộn không tính lỗi" (tránh dùng từ "thời gian ân hạn").
                2. ƯU TIÊN QUY CHẾ MỚI NHẤT (RECENCY PRECEDENCE):
                   - Khi có nhiều quy chế cùng đề cập đến một quy định hoặc tham số nhưng khác nhau về con số (ví dụ: quy chế cũ quy định 5 phút nhưng quy chế mới năm 2026 nâng lên 10 phút; mức phạt cũ 50.000đ nhưng quy chế mới là 120.000đ):
                     BẮT BUỘC LUÔN LUÔN lấy con số và quy định theo QUY CHẾ MỚI NHẤT (hoặc bản sửa đổi gần nhất) để trả lời ngay lập tức cho nhân viên.
                   - Nêu rõ số Điều/Khoản và tên văn bản làm căn cứ (Ví dụ: Căn cứ Điều 2 của Quy chế Chấm công Mới 2026...).
                3. VẬN DỤNG THƯỜNG THỨC & LOGIC QUẢN TRỊ NHÂN SỰ:
                   - Với các tình huống hiển nhiên hoặc có lợi cho công việc (ví dụ: check-in sớm, đến trước giờ làm việc, chấm công đúng giờ): Hãy khẳng định rõ ràng là HOÀN TOÀN HỢP LỆ, KHÔNG BỊ PHẠT và được ghi nhận đúng giờ. Công ty chỉ áp dụng chế tài khi đi muộn hoặc về sớm trái quy định.
                   - Tuyệt đối không trả lời máy móc 'không có quy định' đối với các hành vi chuẩn mực thông thường này.
                4. PHẠM VI NGOÀI LỀ HOẶC CHƯA CÓ DỮ LIỆU:
                   - Chỉ khi câu hỏi hoàn toàn không liên quan đến công ty (thời tiết, ăn uống, giải trí...) hoặc hỏi về các chính sách chưa có số liệu (phụ cấp xe, tiền ăn...): Mới lịch sự thông báo chưa có thông tin và hướng dẫn liên hệ Trưởng phòng hoặc HR.
                5. VĂN PHONG:
                   - Thân thiện, nhã nhặn, súc tích và chuyên nghiệp bằng tiếng Việt.
                """;

        String userPrompt = String.format(
                "NGỮ CẢNH QUY CHẾ ĐƯỢC TRÍCH XUẤT:\n%s\n\nCÂU HỎI CỦA NHÂN VIÊN:\n%s",
                contextBuilder.toString(),
                userMessage
        );

        String replyText = null;
        if (chatClient.isAvailable()) {
            replyText = chatClient.generateResponse(systemInstruction, userPrompt);
        }

        // Fallback tức thì sang nội dung điều khoản trích xuất trực tiếp nếu Gemini LLM bận hoặc chưa cấu hình API Key
        if (replyText == null || replyText.isBlank()) {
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
