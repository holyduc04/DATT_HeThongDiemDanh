package com.attendance.module.chatbot.service.contract;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;

import java.util.Objects;

/**
 * Bản chụp bất biến thông tin ngữ cảnh người dùng tại đầu request.
 * An toàn để truyền qua Virtual Threads và các tác vụ {@code @Async} mà không dính JPA LazyInitializationException.
 */
public record UserContextSnapshot(
        Long userId,
        String fullName,
        String email,
        String role,
        Long departmentId,
        String departmentName,
        Long branchId,
        String managerName,
        String managerEmail
) {
    public static UserContextSnapshot from(User user) {
        if (user == null) {
            return new UserContextSnapshot(null, null, null, "ROLE_EMPLOYEE", null, null, null, null, null);
        }
        Long deptId = null;
        String deptName = null;
        String mgrName = null;
        String mgrEmail = null;
        try {
            Department dept = user.getDepartmentEntity();
            if (dept != null) {
                deptId = dept.getId();
                deptName = dept.getDepartmentName();
                if (dept.getManager() != null && !Objects.equals(dept.getManager().getId(), user.getId())) {
                    mgrName = dept.getManager().getFullName();
                    mgrEmail = dept.getManager().getEmail();
                }
            }
        } catch (Exception ignored) {
            // Safe fallback if lazy relation is unavailable outside session
        }
        Long brId = null;
        try {
            if (user.getBranch() != null) {
                brId = user.getBranch().getId();
            }
        } catch (Exception ignored) {
        }
        return new UserContextSnapshot(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole() != null ? user.getRole() : "ROLE_EMPLOYEE",
                deptId,
                deptName,
                brId,
                mgrName,
                mgrEmail
        );
    }

    public String toContactAdvice() {
        if (userId == null) {
            return "Vui lòng liên hệ Phòng Nhân sự để được hỗ trợ thêm.";
        }
        if (managerName != null && !managerName.isBlank()) {
            String emailPart = (managerEmail != null && !managerEmail.isBlank()) ? " (" + managerEmail + ")" : "";
            return "Bạn có thể liên hệ Trưởng phòng " + managerName + emailPart + " hoặc Phòng Nhân sự.";
        }
        return "Bạn có thể liên hệ Phòng Nhân sự để được hỗ trợ thêm.";
    }
}
