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

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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
    private final UserPersonalContextService userPersonalContextService;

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
        boolean isPersonal = currentUser != null && userPersonalContextService.isPersonalInquiry(userMessage);

        // 1. Phân quyền RBAC tài liệu: chỉ lấy ID các policy mà user có quyền xem
        Set<Long> authorizedPolicyIds = resolveAuthorizedPolicyIds(currentUser);

        // 2. Tìm kiếm vector tương đồng (RAG Retrieval)
        List<PolicyEmbeddingService.ScoredChunk> relevantChunks =
                embeddingService.searchRelevantChunks(userMessage, authorizedPolicyIds, TOP_K, SIMILARITY_THRESHOLD);

        // 3. Xử lý trường hợp không tìm thấy chunk quy chế tương đồng
        if (relevantChunks.isEmpty()) {
            // Nếu câu hỏi có ý định hỏi thông tin cá nhân và có thông tin currentUser
            if (isPersonal) {
                log.info("Personal inquiry detected with no policy chunk match: '{}'. Answering via personal context.", userMessage);
                String personalPrompt = buildPersonalPrompt(userMessage, currentUser);
                String systemInstruction = getSystemInstruction();

                String replyText = null;
                if (chatClient.isAvailable()) {
                    replyText = chatClient.generateResponse(systemInstruction, personalPrompt);
                }

                if (replyText == null || replyText.isBlank()) {
                    replyText = generatePersonalMockAnswer(userMessage, currentUser);
                }

                return ChatResponse.builder()
                        .reply(replyText)
                        .fallback(false)
                        .contactAdvice(contactAdvice)
                        .sources(Collections.emptyList())
                        .build();
            }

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

        // 5. Tạo System Instruction & Prompt cho Gemini LLM (kèm Personal Context)
        String systemInstruction = getSystemInstruction();
        String userPrompt = buildPromptWithContext(userMessage, contextBuilder.toString(), currentUser);

        String replyText = null;
        if (chatClient.isAvailable()) {
            replyText = chatClient.generateResponse(systemInstruction, userPrompt);
        }

        // Fallback tức thì sang mock answer nếu Gemini LLM bận hoặc chưa cấu hình API Key
        if (replyText == null || replyText.isBlank()) {
            if (isPersonal) {
                replyText = generatePersonalMockAnswer(userMessage, currentUser);
            } else {
                replyText = generateMockAnswer(relevantChunks.get(0), sourceItems.get(0));
            }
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

    private String getSystemInstruction() {
        return """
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
                6. THÔNG TIN CÁ NHÂN VÀ DỮ LIỆU HIỆN HÀNH CỦA NHÂN VIÊN:
                   - Nếu prompt có khối 'THÔNG TIN CÁ NHÂN VÀ DỮ LIỆU HIỆN HÀNH CỦA NHÂN VIÊN ĐANG HỎI' và nhân viên hỏi về bản thân (chấm công hôm nay, số ngày phép còn lại, đi muộn tháng này, người quản lý/trưởng phòng...):
                     BẮT BUỘC sử dụng chính xác các số liệu trong khối đó để trả lời trực tiếp, thân thiện, súc tích và xưng hô chuẩn mực theo tên của nhân viên.
                   - Tuyệt đối không trả lời 'không có thông tin' đối với các thông tin cá nhân đã được cung cấp trong khối thông tin này.
                """;
    }

    private String buildPromptWithContext(String userMessage, String policyContext, User currentUser) {
        StringBuilder prompt = new StringBuilder();
        if (currentUser != null) {
            String personalContext = userPersonalContextService.formatContextForPrompt(currentUser);
            if (personalContext != null && !personalContext.isBlank()) {
                prompt.append(personalContext).append("\n\n");
            }
        }
        prompt.append("NGỮ CẢNH QUY CHẾ ĐƯỢC TRÍCH XUẤT:\n")
                .append(policyContext)
                .append("\n\nCÂU HỎI CỦA NHÂN VIÊN:\n")
                .append(userMessage);
        return prompt.toString();
    }

    private String buildPersonalPrompt(String userMessage, User currentUser) {
        StringBuilder prompt = new StringBuilder();
        if (currentUser != null) {
            String personalContext = userPersonalContextService.formatContextForPrompt(currentUser);
            if (personalContext != null && !personalContext.isBlank()) {
                prompt.append(personalContext).append("\n\n");
            }
        }
        prompt.append("CÂU HỎI CỦA NHÂN VIÊN:\n").append(userMessage);
        return prompt.toString();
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

    public String generatePersonalMockAnswer(String userMessage, User user) {
        if (user == null) {
            return "Xin lỗi, hiện tại tôi không thể tra cứu thông tin cá nhân của bạn do chưa xác thực được tài khoản.";
        }

        UserPersonalContextService.UserPersonalSummary summary = userPersonalContextService.getPersonalSummary(user);
        String lower = userMessage.toLowerCase();
        LocalDate today = LocalDate.now();

        // 1. Hỏi về Chấm công / Check-in / Check-out hôm nay
        if (lower.contains("chấm công") || lower.contains("check-in") || lower.contains("check in")
                || lower.contains("check-out") || lower.contains("check out") || lower.contains("giờ vào") || lower.contains("giờ ra")) {
            if ("Chưa chấm công".equals(summary.todayStatus()) || "Chưa check-in".equals(summary.todayCheckIn())) {
                return String.format(
                        "Chào %s,\n\nHôm nay (%s), hệ thống ghi nhận bạn **chưa chấm công** (chưa check-in). Hãy nhớ điểm danh đúng quy định nhé!",
                        summary.fullName(), today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                );
            }
            String checkOutInfo = !"Chưa check-out".equals(summary.todayCheckOut())
                    ? String.format(" và check-out lúc **%s**", summary.todayCheckOut())
                    : " (hiện tại bạn **chưa check-out**)";
            return String.format(
                    "Chào %s,\n\nHôm nay (%s), bạn đã check-in lúc **%s** (Trạng thái: **%s**)%s.",
                    summary.fullName(),
                    today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                    summary.todayCheckIn(),
                    summary.todayStatus(),
                    checkOutInfo
            );
        }

        // 2. Hỏi về Ngày phép / Phép năm
        if (lower.contains("phép") || lower.contains("ngày phép") || lower.contains("phép năm") || lower.contains("nghỉ phép")) {
            return String.format(
                    "Chào %s,\n\nTheo dữ liệu quản lý phép năm %d của bạn:\n"
                            + "- Số ngày phép năm khả dụng: **%d ngày**\n"
                            + "- Số ngày phép đã đăng ký/giữ chỗ: **%d ngày**\n\n"
                            + "*(Số liệu được cập nhật tự động từ hệ thống quản lý phép công ty)*",
                    summary.fullName(),
                    today.getYear(),
                    summary.annualLeaveAvailableDays(),
                    summary.annualLeaveReservedDays()
            );
        }

        // 3. Hỏi về Đi muộn / Ngày đi làm tháng này
        if (lower.contains("muộn") || lower.contains("đi muộn") || lower.contains("ngày làm") || lower.contains("đi làm")) {
            return String.format(
                    "Chào %s,\n\nThống kê chấm công của bạn trong tháng %d/%d (tính đến ngày %s):\n"
                            + "- Số ngày đã đi làm: **%d ngày**\n"
                            + "- Số lần đi muộn: **%d lần**\n\n"
                            + "Hãy tiếp tục duy trì lịch trình làm việc chuẩn mực nhé!",
                    summary.fullName(),
                    today.getMonthValue(),
                    today.getYear(),
                    today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                    summary.workingDaysThisMonth(),
                    summary.lateCountThisMonth()
            );
        }

        // 4. Hỏi về Quản lý / Trưởng phòng
        if (lower.contains("trưởng phòng") || lower.contains("quản lý") || lower.contains("line manager") || lower.contains("sếp")) {
            if ("Chưa cập nhật".equals(summary.managerName())) {
                return String.format(
                        "Chào %s, hiện tại thông tin Trưởng phòng quản lý trực tiếp tại bộ phận %s chưa được cấu hình trên hệ thống. Bạn vui lòng liên hệ Phòng Nhân sự (hr@congty.com) để được hỗ trợ nhé!",
                        summary.fullName(), summary.departmentName()
                );
            }
            return String.format(
                    "Chào %s,\n\nQuản lý trực tiếp (Trưởng phòng) của bạn tại **%s** là:\n"
                            + "- **Họ và tên:** %s\n"
                            + "- **Email liên hệ:** %s\n\n"
                            + "Bạn có thể gửi email hoặc trao đổi trực tiếp với Trưởng phòng khi có thắc mắc hoặc cần phê duyệt đơn từ nhé!",
                    summary.fullName(),
                    summary.departmentName(),
                    summary.managerName(),
                    summary.managerEmail()
            );
        }

        // 5. Mặc định tóm tắt tổng quan cá nhân
        return String.format(
                "Chào %s (Phòng ban: %s),\n\nDưới đây là tóm tắt dữ liệu hiện hành của bạn:\n"
                        + "- **Hôm nay (%s):** %s (Check-in: %s | Check-out: %s)\n"
                        + "- **Tháng %d/%d:** Đã đi làm %d ngày, đi muộn %d lần\n"
                        + "- **Quỹ phép năm %d:** Còn %d ngày phép khả dụng (đang giữ chỗ: %d ngày)\n"
                        + "- **Quản lý trực tiếp:** %s (%s)",
                summary.fullName(), summary.departmentName(),
                today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                summary.todayStatus(), summary.todayCheckIn(), summary.todayCheckOut(),
                today.getMonthValue(), today.getYear(),
                summary.workingDaysThisMonth(), summary.lateCountThisMonth(),
                today.getYear(), summary.annualLeaveAvailableDays(), summary.annualLeaveReservedDays(),
                summary.managerName(), summary.managerEmail()
        );
    }
}
