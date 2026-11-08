package com.attendance.module.chatbot.engine.logic;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.security.VisibilityTier;
import lombok.Getter;

import java.util.Collections;
import java.util.List;

/**
 * Danh mục thuộc tính vị từ chuẩn hóa thuộc 7 Domain nghiệp vụ kèm metadata phân quyền và định danh ngữ nghĩa.
 */
@Getter
public enum AttributeKey {
    // === AUTH DOMAIN (PUBLIC) ===
    USER_FULL_NAME(
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Họ và tên nhân sự cán bộ nhân viên"
    ),
    USER_EMAIL(
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Email công ty hòm thư điện tử công vụ"
    ),
    JOB_TITLE(
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Chức danh chức vụ vị trí công việc của nhân sự"
    ),
    DEPARTMENT_NAME(
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Phòng ban bộ phận đơn vị trực thuộc"
    ),
    BRANCH_NAME(
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Chi nhánh cơ sở làm việc"
    ),
    LINE_MANAGER(
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Người quản lý trực tiếp lãnh đạo trưởng phòng"
    ),
    BRANCH_MANAGER(
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Giám đốc chi nhánh người quản lý phụ trách chi nhánh của nhân sự"
    ),
    COMPANY_CEO(
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Tổng giám đốc CEO người điều hành cao nhất công ty"
    ),

    // === SCHEDULE DOMAIN ===
    SHIFT_STANDARD_HOURS(
            BusinessDomain.SCHEDULE,
            VisibilityTier.PUBLIC,
            List.of("schedule:read"),
            "Khung giờ ca làm việc chuẩn giờ bắt đầu và giờ kết thúc ca làm"
    ),
    ASSIGNED_SHIFT(
            BusinessDomain.SCHEDULE,
            VisibilityTier.PROTECTED,
            List.of("schedule:read", "schedule:assign", "shift:swap_approve"),
            "Ca làm việc được phân công hôm nay lịch ca cá nhân"
    ),

    // === ATTENDANCE DOMAIN (PROTECTED) ===
    CHECKIN_STATUS(
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept", "attendance:approve_remote"),
            "Trạng thái điểm danh chấm công đúng giờ đi muộn vắng mặt vào ca"
    ),
    TODAY_CHECKIN_STATUS(
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept", "attendance:approve_remote"),
            "Trạng thái điểm danh chấm công hôm nay đúng giờ đi muộn vắng mặt"
    ),
    CHECKIN_TIME(
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Giờ check-in điểm danh vào ca đến sớm đến muộn hôm nay sáng nay"
    ),
    CHECKOUT_TIME(
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Giờ check-out kết thúc ca ra về hôm nay"
    ),
    WORKING_DAYS(
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Số ngày công làm việc đi làm thực tế trong khoảng thời gian khảo sát"
    ),
    MONTHLY_WORKING_DAYS(
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Số ngày công làm việc đi làm thực tế trong tháng"
    ),
    LATE_COUNT(
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Số lần vi phạm đi muộn đi trễ trong khoảng thời gian khảo sát"
    ),
    MONTHLY_LATE_COUNT(
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Số lần vi phạm đi muộn đi trễ trong tháng"
    ),

    // === LEAVE DOMAIN (PROTECTED) ===
    LEAVE_BALANCE(
            BusinessDomain.LEAVE,
            VisibilityTier.PROTECTED,
            List.of("leave:read", "leave:policy_manage"),
            "Số ngày phép năm khả dụng số dư quỹ nghỉ phép còn phép"
    ),
    LEAVE_REQUESTS(
            BusinessDomain.LEAVE,
            VisibilityTier.PROTECTED,
            List.of("leave:read", "leave:approve"),
            "Danh sách đơn xin nghỉ phép tiến trình phê duyệt đơn"
    ),

    // === PAYROLL DOMAIN ===
    STANDARD_WORKING_DAYS(
            BusinessDomain.PAYROLL,
            VisibilityTier.PUBLIC,
            List.of("payroll:read"),
            "Số ngày công chuẩn định mức trong tháng kỳ lương"
    ),
    BASE_SALARY(
            BusinessDomain.PAYROLL,
            VisibilityTier.PROTECTED,
            List.of("payroll:read", "compensation:read"),
            "Mức lương cơ bản tiền lương thu nhập theo hợp đồng lao động"
    ),
    PAYSLIP_SUMMARY(
            BusinessDomain.PAYROLL,
            VisibilityTier.PROTECTED,
            List.of("payroll:read", "payroll:calculate"),
            "Phiếu lương bảng lương tổng thu nhập thực nhận"
    ),

    // === ADJUSTMENT DOMAIN (PROTECTED) ===
    ADJUSTMENT_REQUESTS(
            BusinessDomain.ADJUSTMENT,
            VisibilityTier.PROTECTED,
            List.of("correction:approve", "attendance:read", "payroll:adjustment_create"),
            "Đơn giải trình chấm công bổ sung công quên check-in"
    ),

    // === SYSTEM DOMAIN (PUBLIC) ===
    COMPANY_POLICY(
            BusinessDomain.SYSTEM,
            VisibilityTier.PUBLIC,
            Collections.emptyList(),
            "Quy chế quy định nội quy chính sách công ty"
    );

    private final BusinessDomain domain;
    private final VisibilityTier visibility;
    private final List<String> permissionCodes;
    private final String semanticDescription;

    AttributeKey(BusinessDomain domain, VisibilityTier visibility, List<String> permissionCodes, String semanticDescription) {
        this.domain = domain;
        this.visibility = visibility;
        this.permissionCodes = permissionCodes != null ? permissionCodes : Collections.emptyList();
        this.semanticDescription = semanticDescription;
    }

    public boolean isPublic() {
        return visibility == VisibilityTier.PUBLIC;
    }

    public boolean isProtected() {
        return visibility == VisibilityTier.PROTECTED;
    }

    public BusinessDomain domain() {
        return domain;
    }

    public VisibilityTier visibility() {
        return visibility;
    }

    public List<String> permissionCodes() {
        return permissionCodes;
    }

    public String semanticDescription() {
        return semanticDescription;
    }
}
