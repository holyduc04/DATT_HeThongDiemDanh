package com.attendance.module.chatbot.service.prompt.contributor;

import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.chatbot.service.contract.CoreFactEnvelope;
import com.attendance.module.chatbot.service.prompt.PromptAssemblyContext;
import com.attendance.module.chatbot.service.prompt.PromptContextContributor;
import com.attendance.module.chatbot.service.prompt.PromptSection;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/**
 * Đóng góp kết quả thực thi đã kiểm quyền RBAC và trạng thái tác vụ từ Core Ports (order = 40).
 */
@Component
public class CoreEnvelopeContributor implements PromptContextContributor {

    @Override
    public int order() {
        return 40;
    }

    @Override
    public Optional<PromptSection> contribute(PromptAssemblyContext context) {
        StringBuilder sb = new StringBuilder();

        CoreFactEnvelope fact = context.factEnvelope();
        if (fact != null) {
            sb.append("TRẠNG THÁI THỰC THI CSDL (ĐÃ KIỂM QUYỀN RBAC): ").append(fact.outcome().name()).append("\n");
            if (fact.summaryKey() != null && !fact.summaryKey().isBlank()) {
                sb.append("Ngữ cảnh tóm tắt: ").append(fact.summaryKey()).append("\n");
            }
            if (!fact.structuredFacts().isEmpty()) {
                sb.append("Dữ liệu sự thật cấu trúc:\n");
                for (Map.Entry<String, Object> entry : fact.structuredFacts().entrySet()) {
                    sb.append("- ").append(entry.getKey()).append(": ").append(entry.getValue()).append("\n");
                }
            }
            if (!fact.publicCandidates().isEmpty()) {
                sb.append(String.format("Danh sách ứng viên công khai (hiển thị %d/%d):\n",
                        fact.publicCandidates().size(), fact.totalCandidates()));
                for (Map<String, String> candidate : fact.publicCandidates()) {
                    sb.append("- ").append(candidate).append("\n");
                }
            }
            if (fact.offlineFallbackText() != null && !fact.offlineFallbackText().isBlank()) {
                sb.append("Kết quả truy vấn CSDL từ Engine (chỉ là một phần Ground Truth — vẫn phải đối chiếu thêm với Quy chế RAG và các khối dữ liệu khác):\n")
                        .append(fact.offlineFallbackText().trim()).append("\n");
            }
        }

        ActionStateEnvelope action = context.actionEnvelope();
        if (action != null) {
            sb.append("\n=== BỐI CẢNH TÁC VỤ & HƯỚNG DẪN TƯ VẤN (ACTION & WORKFLOW ASSISTANCE) ===\n");
            sb.append("TRẠNG THÁI TÁC VỤ: ").append(action.actionTitle())
                    .append(" [").append(action.actionType()).append("] -> ")
                    .append(action.lifecycleState()).append("\n");
            if (!action.guardFindings().isEmpty()) {
                sb.append("Kết quả thẩm định điều kiện từ CSDL:\n");
                for (String finding : action.guardFindings()) {
                    sb.append("- ").append(finding).append("\n");
                }
            }
            if (!action.missingSlots().isEmpty()) {
                sb.append("TÌNH TRẠNG THÔNG TIN: Nhân viên CHƯA CUNG CẤP CÁC THÔNG TIN BẮT BUỘC: ")
                        .append(String.join(", ", action.missingSlots())).append(".\n")
                        .append("- NGUYÊN TẮC BẮT BUỘC: TUYỆT ĐỐI KHÔNG tự ý suy đoán là ngày hôm nay hay ngày mai! TUYỆT ĐỐI KHÔNG tự kết luận là nhân viên không có ca làm việc hay không thể nộp đơn!\n")
                        .append("- NHIỆM VỤ CỦA TRỢ LÝ: BẮT BUỘC hỏi lại nhân viên các thông tin còn thiếu một cách tự nhiên, lịch sự để hỗ trợ chuẩn bị đơn.\n")
                        .append("- TUYỆT ĐỐI KHÔNG bảo nhân viên trả lời 'Có' hoặc 'Tạo giúp tôi' khi chưa có thông tin cụ thể!\n");
            }
            if (action.draft() != null) {
                sb.append("Thẻ nháp tác vụ (ActionDraft) đã chuẩn bị sẵn trên UI: ")
                        .append(action.draft().getTitle()).append(" (Trạng thái: ")
                        .append(action.draft().getStatus()).append(")\n");
            }
        }

        String text = sb.toString().trim();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new PromptSection("CORE_ENVELOPE",
                "DỮ LIỆU SỰ THẬT & TRẠNG THÁI TÁC VỤ TỪ CORE (GROUND-TRUTH)", text, order()));
    }
}
