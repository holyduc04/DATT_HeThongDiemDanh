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
        String reply;
        if (context.subject().targetType() == SubjectType.MANAGER) {
            String mgrName = "Chưa cập nhật";
            String mgrEmail = "Chưa cập nhật";
            if (context.subject().targetPerson().isPresent()) {
                User mgr = context.subject().targetPerson().get();
                mgrName = mgr.getFullName() != null ? mgr.getFullName() : mgrName;
                mgrEmail = mgr.getEmail() != null ? mgr.getEmail() : mgrEmail;
            }

            reply = String.format(
                    "Theo chính sách phân quyền và bảo mật thông tin nhân sự, bạn **không có quyền tra cứu dữ liệu chấm công cá nhân của Quản lý / Trưởng phòng**.\n\n"
                            + "📌 Thông tin Quản lý trực tiếp của bạn:\n"
                            + "- **Họ và tên:** %s\n"
                            + "- **Email liên hệ:** %s\n\n"
                            + "👉 Bạn có thể trao đổi trực tiếp với Trưởng phòng theo thông tin công vụ đã cập nhật.",
                    mgrName, mgrEmail
            );
        } else {
            String targetName = context.subject().targetName() != null && !context.subject().targetName().isBlank()
                    ? context.subject().targetName()
                    : "nhân sự khác";

            reply = String.format(
                    "Theo chính sách phân quyền và bảo mật thông tin nhân sự, bạn **không có quyền xem dữ liệu chấm công cá nhân của %s**.\n\n"
                            + "Mỗi nhân viên chỉ có thể tra cứu lịch sử điểm danh và dữ liệu công của chính mình.",
                    targetName
            );
            if (context.subject().targetPerson().isPresent()) {
                User target = context.subject().targetPerson().get();
                if (target.getEmail() != null && !target.getEmail().isBlank()) {
                    reply += "\n\n📌 Email liên hệ công vụ: " + target.getEmail();
                }
            }
        }

        return ChatResponse.builder()
                .reply(reply)
                .fallback(false)
                .sources(Collections.emptyList())
                .build();
    }

    @Override
    public int getOrder() {
        return 10;
    }
}
