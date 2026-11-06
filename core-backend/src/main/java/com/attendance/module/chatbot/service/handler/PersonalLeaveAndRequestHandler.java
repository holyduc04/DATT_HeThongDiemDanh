package com.attendance.module.chatbot.service.handler;

import com.attendance.enums.ApprovalStatus;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.context.LeaveSummaryContext;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.leave.model.LeaveRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;

@Slf4j
@Component
@Order(50)
public class PersonalLeaveAndRequestHandler implements InquiryDomainHandler {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Override
    public boolean canHandle(UserInquiryContext context) {
        if (!context.subject().isSelf()) {
            return false;
        }
        return context.activeDomains().contains(BusinessDomain.LEAVE);
    }

    @Override
    public ChatResponse handle(UserInquiryContext context) {
        String lower = context.rawMessage().toLowerCase();
        LeaveSummaryContext leave = context.leave();
        String fullName = context.currentUser().getFullName();
        int year = context.temporal().systemNow().getYear();

        // 1. Nếu hỏi cụ thể về Tiến trình đơn từ
        if (lower.contains("đơn của tôi") || lower.contains("đơn đã duyệt chưa")
                || lower.contains("ai đang xử lý") || lower.contains("tiến trình đơn")) {
            List<LeaveRequest> requests = leave.recentRequests();
            if (requests == null || requests.isEmpty()) {
                String reply = String.format("Chào %s, hiện tại hệ thống chưa ghi nhận đơn từ nào gần đây của bạn.", fullName);
                return ChatResponse.builder().reply(reply).fallback(false).sources(Collections.emptyList()).build();
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Chào %s, thông tin tiến trình đơn từ gần nhất của bạn:\n\n", fullName));
            for (LeaveRequest req : requests) {
                String statusStr = switch (req.getStatus()) {
                    case PENDING -> "⏳ Đang chờ phê duyệt (Bước 1: Trưởng phòng bộ phận)";
                    case APPROVED -> "✅ Đã phê duyệt";
                    case REJECTED -> "❌ Bị từ chối" + (req.getRejectionReason() != null ? " (Lý do: " + req.getRejectionReason() + ")" : "");
                    case CANCELLED -> "🚫 Đã hủy";
                    case null -> "Chưa xác định";
                };
                String startDateStr = req.getStartDate() != null ? req.getStartDate().toString() : "";
                String endDateStr = req.getEndDate() != null ? req.getEndDate().toString() : "";

                sb.append(String.format("- **Đơn %s:** Từ %s đến %s\n", req.getType(), startDateStr, endDateStr));
                sb.append(String.format("  + Trạng thái: **%s**\n", statusStr));
                if (req.getStatus() == ApprovalStatus.PENDING) {
                    String mgrName = (context.currentUser().getDepartmentEntity() != null && context.currentUser().getDepartmentEntity().getManager() != null)
                            ? context.currentUser().getDepartmentEntity().getManager().getFullName()
                            : "Trưởng phòng";
                    sb.append(String.format("  + Người đang thụ lý: **%s**\n", mgrName));
                }
            }
            sb.append("\n👉 Bạn có thể trao đổi trực tiếp với Trưởng phòng để được duyệt nhanh nhé!");
            return ChatResponse.builder().reply(sb.toString().trim()).fallback(false).sources(Collections.emptyList()).build();
        }

        // 2. Mặc định: Hỏi về Quỹ phép năm
        String reply = String.format(
                "Chào %s,\n\nTheo dữ liệu quản lý phép năm %d của bạn:\n"
                        + "- Số ngày phép năm khả dụng: **%d ngày**\n"
                        + "- Số ngày phép đã đăng ký/giữ chỗ: **%d ngày**\n\n"
                        + "*(Số liệu được cập nhật tự động từ hệ thống quản lý phép công ty)*",
                fullName, year, leave.availableDays(), leave.reservedDays()
        );

        return ChatResponse.builder().reply(reply).fallback(false).sources(Collections.emptyList()).build();
    }

    @Override
    public int getOrder() {
        return 50;
    }
}
