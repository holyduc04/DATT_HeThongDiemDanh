package com.attendance.module.chatbot.service.handler;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.context.DepartmentManagementContext;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.dto.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Slf4j
@Component
@Order(30)
public class DepartmentManagerInquiryHandler implements InquiryDomainHandler {

    @Override
    public boolean canHandle(UserInquiryContext context) {
        if (!context.departmentMgmt().isManager()) {
            return false;
        }
        String lower = context.rawMessage().toLowerCase();
        return lower.contains("phòng") || lower.contains("quân số") || lower.contains("chưa điểm danh") || lower.contains("chưa check in");
    }

    @Override
    public ChatResponse handle(UserInquiryContext context) {
        DepartmentManagementContext mgmt = context.departmentMgmt();
        List<User> notCheckedIn = mgmt.notCheckedInUsers();
        int total = mgmt.totalMembers();
        int checkedIn = mgmt.checkedInCount();
        int pending = mgmt.pendingRequestsCount();

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Báo cáo Trưởng phòng, tình hình nhân sự tại **%s** hôm nay:\n\n", mgmt.departmentName()));
        sb.append(String.format("- **Quân số có mặt:** **%d / %d nhân sự** (đã check-in)\n", checkedIn, total));

        if (notCheckedIn.isEmpty()) {
            sb.append("- **Trạng thái:** 🎉 Toàn bộ nhân viên trong phòng ban đã hoàn thành điểm danh đúng giờ!\n");
        } else {
            sb.append(String.format("- **Chưa điểm danh (%d người):**\n", notCheckedIn.size()));
            for (User u : notCheckedIn) {
                sb.append(String.format("  + %s (%s)\n", u.getFullName(), u.getEmail()));
            }
        }

        if (pending > 0) {
            sb.append(String.format("\n📌 **Đơn từ chờ duyệt:** Hiện có **%d đơn từ** (nghỉ phép/đổi ca) đang chờ bạn phê duyệt.", pending));
        }

        return ChatResponse.builder()
                .reply(sb.toString().trim())
                .fallback(false)
                .sources(Collections.emptyList())
                .build();
    }

    @Override
    public int getOrder() {
        return 30;
    }
}
