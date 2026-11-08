package com.attendance.module.chatbot.service.handler;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.SubjectType;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.dto.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Collections;

@Slf4j
@Component
@Order(10)
public class CrossUserPrivacyGuardHandler implements InquiryDomainHandler {

    @Override
    public boolean canHandle(UserInquiryContext context) {
        if (context.subject().isSelf()) {
            return false;
        }
        // Nếu người hỏi đã có quyền xem (ví dụ Trưởng phòng xem nhân viên) -> không chặn
        if (context.subject().isAuthorized()) {
            return false;
        }

        // Chặn nếu activeDomains là tra cứu dữ liệu cá nhân riêng tư của người khác
        return context.activeDomains().contains(com.attendance.module.chatbot.context.BusinessDomain.ATTENDANCE)
                || context.activeDomains().contains(com.attendance.module.chatbot.context.BusinessDomain.LEAVE)
                || context.activeDomains().contains(com.attendance.module.chatbot.context.BusinessDomain.PAYROLL)
                || context.activeDomains().contains(com.attendance.module.chatbot.context.BusinessDomain.ADJUSTMENT);
    }

    @Override
    public ChatResponse handle(UserInquiryContext context) {
        String targetName = context.subject().targetName() != null && !context.subject().targetName().isBlank()
                ? context.subject().targetName()
                : (context.subject().targetType() == SubjectType.MANAGER ? "Quản lý / Trưởng phòng" : "nhân sự khác");

        String notice = (context.subject().targetType() == SubjectType.MANAGER)
                ? "Theo chính sách phân quyền và bảo mật thông tin nhân sự, bạn **không có quyền tra cứu dữ liệu chấm công cá nhân của Quản lý / Trưởng phòng**."
                : String.format("Theo chính sách phân quyền và bảo mật thông tin nhân sự, bạn **không có quyền xem dữ liệu chấm công cá nhân của %s**. Mỗi nhân viên chỉ có thể tra cứu lịch sử điểm danh và dữ liệu công của chính mình.", targetName);

        StringBuilder sb = new StringBuilder(notice);

        if (context.subject().targetPerson().isPresent()) {
            User p = context.subject().targetPerson().get();
            sb.append("\n\n📌 Thông tin liên hệ công vụ công khai:\n")
                    .append("- **Họ và tên:** ").append(p.getFullName()).append("\n")
                    .append("- **Email liên hệ:** ").append(p.getEmail() != null ? p.getEmail() : "Chưa cập nhật");
            if (p.getDepartmentEntity() != null && p.getDepartmentEntity().getDepartmentName() != null) {
                sb.append("\n- **Phòng ban:** ").append(p.getDepartmentEntity().getDepartmentName());
            }
            sb.append("\n\n👉 Bạn có thể trao đổi trực tiếp theo thông tin công vụ trên khi cần.");
        } else if (context.directory() != null && context.directory().managerName() != null && !"Chưa cập nhật".equals(context.directory().managerName())) {
            sb.append("\n\n📌 Thông tin Quản lý trực tiếp của bạn:\n")
                    .append("- **Họ và tên:** ").append(context.directory().managerName()).append("\n")
                    .append("- **Email liên hệ:** ").append(context.directory().managerEmail()).append("\n\n")
                    .append("👉 Bạn có thể trao đổi trực tiếp với Trưởng phòng theo thông tin công vụ đã cập nhật.");
        }

        return ChatResponse.builder()
                .reply(sb.toString().trim())
                .fallback(false)
                .sources(Collections.emptyList())
                .build();
    }

    @Override
    public int getOrder() {
        return 10;
    }
}
