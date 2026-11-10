package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.context.SubjectContext;
import com.attendance.module.chatbot.context.SubjectType;
import com.attendance.module.chatbot.context.UserInquiryContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Chốt chặn bảo mật phân quyền RBAC cho phân hệ Chatbot AI.
 * - Chặn tra cứu dữ liệu chấm công, nghỉ phép riêng tư của người khác nếu !isAuthorized.
 * - BẢO LƯU và cung cấp danh bạ công vụ công khai (Họ tên, Email công vụ, Phòng ban).
 * - Tuân thủ Rule 9: Tuyệt đối không hiển thị Mã NV / ID cạnh tên người dùng.
 */
@Slf4j
@Component
public class SecurityPrivacyInterceptor {

    public record InterceptionResult(
            boolean privacyViolation,
            String noticeMessage,
            Optional<String> publicDirectoryInfo
    ) {
        public static InterceptionResult allowed() {
            return new InterceptionResult(false, null, Optional.empty());
        }
    }

    public InterceptionResult inspect(UserInquiryContext context) {
        if (context == null) {
            return InterceptionResult.allowed();
        }
        SubjectContext subject = context.subject();
        if (subject == null || subject.isSelf() || subject.isAuthorized()) {
            return InterceptionResult.allowed();
        }

        // Nếu câu hỏi thuần túy hỏi danh bạ công vụ công khai (người duyệt, liên hệ ai, quản lý trực tiếp) -> Cho phép tra cứu
        if (context.activeDomains().contains(BusinessDomain.AUTH) && context.activeDomains().size() == 1) {
            return InterceptionResult.allowed();
        }

        // Chặn nếu câu hỏi thực sự yêu cầu dữ liệu cá nhân riêng tư của người khác (giờ chấm công, đi muộn, bảng lương cá nhân)
        boolean queriesPrivateData = context.activeDomains().contains(BusinessDomain.ATTENDANCE)
                || context.activeDomains().contains(BusinessDomain.LEAVE)
                || context.activeDomains().contains(BusinessDomain.PAYROLL)
                || context.activeDomains().contains(BusinessDomain.ADJUSTMENT);

        if (!queriesPrivateData) {
            return InterceptionResult.allowed();
        }

        String targetName = subject.targetName();
        if (targetName == null || targetName.isBlank()) {
            targetName = (subject.targetType() == SubjectType.MANAGER) ? "Quản lý / Trưởng phòng" : "nhân sự khác";
        }

        String notice;
        if (subject.targetType() == SubjectType.MANAGER) {
            notice = "Theo chính sách phân quyền và bảo mật thông tin nhân sự, bạn không có quyền tra cứu dữ liệu chấm công cá nhân của Quản lý / Trưởng phòng.";
        } else {
            notice = String.format("Theo chính sách phân quyền và bảo mật thông tin nhân sự, bạn không có quyền xem dữ liệu chấm công cá nhân của %s. Mỗi nhân viên chỉ có thể tra cứu lịch sử điểm danh và dữ liệu công của chính mình.", targetName);
        }

        // BẢO LƯU danh bạ công vụ công khai (Họ tên, Email công ty, Phòng ban) - CẤM Mã NV (Rule 9)
        StringBuilder dirBuilder = new StringBuilder();
        if (subject.targetPerson().isPresent()) {
            User p = subject.targetPerson().get();
            dirBuilder.append("📌 Thông tin liên hệ công vụ công khai:\n")
                    .append("- Họ và tên: ").append(p.getFullName()).append("\n")
                    .append("- Email liên hệ: ").append(p.getEmail() != null ? p.getEmail() : "Chưa cập nhật").append("\n");
            if (p.getDepartmentEntity() != null && p.getDepartmentEntity().getDepartmentName() != null) {
                dirBuilder.append("- Phòng ban: ").append(p.getDepartmentEntity().getDepartmentName()).append("\n");
            }
        } else if (context.directory() != null && context.directory().managerName() != null && !"Chưa cập nhật".equals(context.directory().managerName())) {
            dirBuilder.append("📌 Thông tin Quản lý trực tiếp của bạn:\n")
                    .append("- Họ và tên: ").append(context.directory().managerName()).append("\n")
                    .append("- Email liên hệ: ").append(context.directory().managerEmail()).append("\n");
            if (context.directory().userDepartmentName() != null && !"Chưa phân bổ".equals(context.directory().userDepartmentName())) {
                dirBuilder.append("- Phòng ban: ").append(context.directory().userDepartmentName()).append("\n");
            }
        }

        return new InterceptionResult(
                true,
                notice,
                dirBuilder.length() > 0 ? Optional.of(dirBuilder.toString().trim()) : Optional.empty()
        );
    }
}
