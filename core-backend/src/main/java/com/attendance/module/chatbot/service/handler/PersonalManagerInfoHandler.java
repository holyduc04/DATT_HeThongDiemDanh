package com.attendance.module.chatbot.service.handler;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.dto.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Collections;

@Slf4j
@Component
@Order(60)
public class PersonalManagerInfoHandler implements InquiryDomainHandler {

    @Override
    public boolean canHandle(UserInquiryContext context) {
        if (context == null || context.activeDomains() == null || !context.activeDomains().contains(BusinessDomain.AUTH)) {
            return false;
        }
        if (context.departmentMgmt() != null && context.departmentMgmt().isManager()) {
            return false;
        }
        String raw = context.rawMessage() != null ? context.rawMessage() : "";
        boolean asksMyManager = raw.matches("(?iu).*(?:trưởng phòng|quản lý|sếp|lãnh đạo|truong phong|quan ly|sep|lanh dao).*")
                && raw.matches("(?iu).*(?:\\s|^)(?:của tôi|của mình|của em|tôi|mình|em|cua toi|cua minh|cua em)(?:\\s|[?!.,;:]|$).*");
        return asksMyManager;
    }

    @Override
    public ChatResponse handle(UserInquiryContext context) {
        User user = context.currentUser();
        String deptName = "Chưa phân bổ";
        String mgrName = "Chưa cập nhật";
        String mgrEmail = "Chưa cập nhật";

        if (user.getDepartmentEntity() != null) {
            Department dept = user.getDepartmentEntity();
            deptName = dept.getDepartmentName() != null ? dept.getDepartmentName() : deptName;
            if (dept.getManager() != null) {
                mgrName = dept.getManager().getFullName() != null ? dept.getManager().getFullName() : mgrName;
                mgrEmail = dept.getManager().getEmail() != null ? dept.getManager().getEmail() : mgrEmail;
            }
        }

        String reply;
        if ("Chưa cập nhật".equals(mgrName)) {
            reply = String.format(
                    "Chào %s, hiện tại thông tin Trưởng phòng quản lý trực tiếp tại bộ phận %s chưa được cấu hình trên hệ thống. "
                            + "Bạn vui lòng liên hệ Phòng Nhân sự (hr@congty.com) để được hỗ trợ nhé!",
                    user.getFullName(), deptName
            );
        } else {
            reply = String.format(
                    "Chào %s,\n\nQuản lý trực tiếp (Trưởng phòng) của bạn tại **%s** là:\n"
                            + "- **Họ và tên:** %s\n"
                            + "- **Email liên hệ:** %s\n\n"
                            + "Bạn có thể gửi email hoặc trao đổi trực tiếp với Trưởng phòng khi có thắc mắc hoặc cần phê duyệt đơn từ nhé!",
                    user.getFullName(), deptName, mgrName, mgrEmail
            );
        }

        return ChatResponse.builder().reply(reply).fallback(false).sources(Collections.emptyList()).build();
    }

    @Override
    public int getOrder() {
        return 60;
    }
}
