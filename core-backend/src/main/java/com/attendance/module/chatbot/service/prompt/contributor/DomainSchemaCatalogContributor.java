package com.attendance.module.chatbot.service.prompt.contributor;

import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.service.prompt.PromptAssemblyContext;
import com.attendance.module.chatbot.service.prompt.PromptContextContributor;
import com.attendance.module.chatbot.service.prompt.PromptSection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Đóng góp danh mục cơ cấu tổ chức công khai và năng lực tác vụ hệ thống từ Schema/Registry (order = 20).
 */
@Component
public class DomainSchemaCatalogContributor implements PromptContextContributor {

    private final ActionRegistry actionRegistry;

    @Autowired
    public DomainSchemaCatalogContributor(@Autowired(required = false) ActionRegistry actionRegistry) {
        this.actionRegistry = actionRegistry;
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public Optional<PromptSection> contribute(PromptAssemblyContext context) {
        StringBuilder sb = new StringBuilder();
        UserInquiryContext ctx = context.inquiryContext();
        if (ctx != null && ctx.directory() != null
                && ctx.directory().companyDepartments() != null
                && !ctx.directory().companyDepartments().isEmpty()) {
            sb.append("Danh mục phòng ban & cơ sở công khai:\n");
            for (var d : ctx.directory().companyDepartments()) {
                String hqTag = d.isHeadquarters() ? " [TRỤ SỞ CHÍNH]" : "";
                sb.append(String.format("- %s (%s) | Cơ sở: %s%s | Trưởng phòng: %s | Chức năng: %s\n",
                        d.code(), d.name(), d.branchName(), hqTag, d.managerName(), d.description()));
            }
        }

        var raw = context.rawExecutionResult();
        String rawRendered = raw != null && raw.renderedAnswer() != null ? raw.renderedAnswer().trim() : "";
        boolean isNoPlanPlaceholder = raw != null && raw.plan() == null && "Không có kế hoạch truy vấn.".equals(rawRendered);
        boolean hasQueryAnswer = !isNoPlanPlaceholder && !rawRendered.isEmpty();
        boolean hasFactContent = !isNoPlanPlaceholder
                && context.factEnvelope() != null
                && ((context.factEnvelope().offlineFallbackText() != null && !context.factEnvelope().offlineFallbackText().isBlank())
                    || !context.factEnvelope().structuredFacts().isEmpty()
                    || !context.factEnvelope().publicCandidates().isEmpty());
        if (actionRegistry != null && context.actionEnvelope() == null && !hasFactContent && !hasQueryAnswer) {
            String summary = actionRegistry.buildCapabilitySummaryPrompt();
            if (summary != null && !summary.isBlank()) {
                sb.append("\n=== NĂNG LỰC TÁC VỤ TRỢ LÝ HỖ TRỢ TRÊN HỆ THỐNG ===\n")
                  .append(summary.trim()).append("\n")
                  .append("\nCHỈ DẪN TÁC VỤ & GỢI Ý:\n")
                  .append("- Nếu người dùng yêu cầu tạo đơn hoặc thực hiện tác vụ KHÔNG có trong danh sách trên, BẮT BUỘC trả lời rõ hệ thống hiện chưa hỗ trợ loại tác vụ/đơn đó; tuyệt đối không tự suy đoán hay ép sang loại đơn khác.\n")
                  .append("- Nếu người dùng CHỈ hỏi thông tin/tra cứu/quy chế thuần túy -> Trả lời đúng trọng tâm câu hỏi, KHÔNG quảng cáo hay gợi ý thêm chức năng.\n")
                  .append("- Nếu người dùng chia sẻ tình huống cá nhân hoặc than phiền có vấn đề (ví dụ: mệt mỏi, ốm, quên chấm công, muốn đổi ca...) mà 1 năng lực trên có thể giúp được -> Hãy hỏi thăm ngắn gọn, thấu cảm và gợi ý TỐI ĐA 1 tác vụ phù hợp nhất (hỏi xem họ có muốn bạn hỗ trợ chuẩn bị đơn không).\n")
                  .append("- CHỈ KHI bạn thực sự vừa gợi ý 1 tác vụ để hỗ trợ người dùng, hãy gắn thêm đúng thẻ ẩn [[SUGGEST_ACTION:ACTION_TYPE]] ở cuối câu trả lời (ví dụ: [[SUGGEST_ACTION:CREATE_LEAVE_REQUEST]]). Hệ thống sẽ tự ẩn thẻ này trước khi hiển thị.\n");
            }
        }

        String text = sb.toString().trim();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new PromptSection("DOMAIN_SCHEMA_CATALOG",
                "DANH MỤC TỔ CHỨC & NĂNG LỰC HỆ THỐNG", text, order()));
    }
}
