package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatbotHandoffDTO;
import com.attendance.module.chatbot.service.ChatbotHandoffService;
import com.attendance.module.chatbot.service.client.ToolSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Tool cho phép người phụ trách xem/xử lý các yêu cầu hỗ trợ Chatbot đã chuyển tới mình,
 * hoặc nhân viên kiểm tra trạng thái yêu cầu hỗ trợ đã gửi.
 */
@Component
@RequiredArgsConstructor
public class SupportHandoffTool implements ChatbotTool {

    public static final String TOOL_NAME = "manage_support_handoffs";

    @Autowired(required = false)
    private ChatbotHandoffService handoffService;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("operation", Map.of(
                "type", "string",
                "enum", List.of("LIST_INBOX", "LIST_SENT", "APPLY_AUTO_UPDATE", "MARK_RESOLVED", "REJECT"),
                "description", "Thao tác: LIST_INBOX (xem yêu cầu hỗ trợ chuyển tới tôi), LIST_SENT (xem yêu cầu tôi đã gửi), APPLY_AUTO_UPDATE (nhờ Chatbot tự cập nhật hồ sơ cho yêu cầu an toàn và đóng yêu cầu), MARK_RESOLVED (đánh dấu đã tự xử lý xong), REJECT (từ chối / yêu cầu bổ sung chứng từ)."
        ));
        props.put("handoffId", Map.of(
                "type", "integer",
                "description", "Mã số yêu cầu hỗ trợ cần xử lý (bắt buộc với APPLY_AUTO_UPDATE, MARK_RESOLVED, REJECT)."
        ));
        props.put("note", Map.of(
                "type", "string",
                "description", "Ghi chú xử lý hoặc lý do từ chối gửi lại cho nhân viên."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Xem hoặc xử lý các yêu cầu hỗ trợ trung gian của Chatbot (hộp thư việc cần hỗ trợ gửi tới bạn, hoặc kiểm tra tiến độ yêu cầu bạn đã gửi).",
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("operation")
                )
        );
    }

    @Override
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (handoffService == null || context.getCurrentUser() == null) {
            return "HANDOFF_UNAVAILABLE: Dịch vụ hỗ trợ chưa sẵn sàng.";
        }
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        String op = args.get("operation") != null ? String.valueOf(args.get("operation")).trim().toUpperCase(Locale.ROOT) : "LIST_INBOX";
        User currentUser = context.getCurrentUser();
        Long handoffId = parseLong(args.get("handoffId"));
        String note = args.get("note") != null ? String.valueOf(args.get("note")).trim() : null;

        try {
            return switch (op) {
                case "LIST_INBOX" -> formatList("Yêu cầu hỗ trợ đang chuyển tới bạn", handoffService.getInbox(currentUser.getId(), "PENDING"), true);
                case "LIST_SENT" -> formatList("Yêu cầu hỗ trợ bạn đã gửi", handoffService.getSent(currentUser.getId()), false);
                case "APPLY_AUTO_UPDATE" -> {
                    if (handoffId == null) yield "MISSING_PARAM: Vui lòng nêu rõ yêu cầu hỗ trợ nào cần cập nhật.";
                    ChatbotHandoffDTO updated = handoffService.applyAutoUpdateAndResolve(handoffId, currentUser, note);
                    yield "HANDOFF_APPLIED: Đã cập nhật " + updated.getTargetFieldLabel() + " cho " + updated.getRequesterName()
                            + " thành \"" + updated.getProposedValue() + "\" và thông báo lại cho nhân viên.";
                }
                case "MARK_RESOLVED" -> {
                    if (handoffId == null) yield "MISSING_PARAM: Vui lòng nêu rõ yêu cầu hỗ trợ nào đã hoàn tất.";
                    ChatbotHandoffDTO updated = handoffService.markResolvedManually(handoffId, currentUser, note);
                    yield "HANDOFF_RESOLVED: Đã đánh dấu hoàn tất yêu cầu hỗ trợ cho " + updated.getRequesterName() + " và thông báo lại cho nhân viên.";
                }
                case "REJECT" -> {
                    if (handoffId == null) yield "MISSING_PARAM: Vui lòng nêu rõ yêu cầu hỗ trợ nào cần từ chối.";
                    ChatbotHandoffDTO updated = handoffService.rejectHandoff(handoffId, currentUser, note);
                    yield "HANDOFF_REJECTED: Đã phản hồi từ chối yêu cầu của " + updated.getRequesterName()
                            + " với lý do: " + updated.getResolutionNote();
                }
                default -> "UNSUPPORTED_OP: Thao tác không hợp lệ.";
            };
        } catch (Exception e) {
            return "HANDOFF_ERROR: " + e.getMessage();
        }
    }

    private String formatList(String title, List<ChatbotHandoffDTO> items, boolean isInbox) {
        if (items == null || items.isEmpty()) {
            return title + ": Hiện không có yêu cầu nào.";
        }
        StringBuilder sb = new StringBuilder(title).append(" (").append(items.size()).append(" mục):\n");
        for (ChatbotHandoffDTO item : items.stream().limit(10).toList()) {
            sb.append("- Mã #").append(item.getId())
                    .append(" | ").append(isInbox ? "Từ: " + item.getRequesterName() : "Gửi tới: " + item.getAssigneeName())
                    .append(" | Mục: ").append(item.getTargetFieldLabel());
            if (item.getCurrentValue() != null || item.getProposedValue() != null) {
                sb.append(" (").append(item.getCurrentValue() != null ? item.getCurrentValue() : "Chưa có")
                        .append(" -> ").append(item.getProposedValue() != null ? item.getProposedValue() : "Chưa nêu").append(")");
            }
            sb.append(" | Trạng thái: ").append(item.getStatusLabel())
                    .append(" | Nội dung: ").append(item.getSummary());
            if (isInbox) {
                sb.append(item.isAutoUpdatable()
                        ? " | [Có thể xác nhận để Chatbot cập nhật trực tiếp]"
                        : " | [Cần tự cập nhật trên trang quản lý: " + item.getManagementRoute() + "]");
            } else if (item.getResolutionNote() != null && !item.getResolutionNote().isBlank()) {
                sb.append(" | Phản hồi: ").append(item.getResolutionNote());
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    private Long parseLong(Object val) {
        if (val == null) return null;
        try {
            return Long.parseLong(String.valueOf(val).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
