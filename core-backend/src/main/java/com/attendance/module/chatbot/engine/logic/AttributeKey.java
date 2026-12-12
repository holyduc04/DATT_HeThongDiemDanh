package com.attendance.module.chatbot.engine.logic;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.security.VisibilityTier;
import com.attendance.module.chatbot.engine.subject.EntityType;
import lombok.Getter;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Danh mục thuộc tính trục dọc chuẩn hóa (EntityType -> aspectKey) kèm metadata phân quyền và định danh ngữ nghĩa.
 * Mọi thuộc tính đều bắt nguồn từ một thực thể gốc (rootEntity) và mở rộng theo chiều dọc (aspectKey).
 */
@Getter
public enum AttributeKey {
    // === USER ENTITY (PUBLIC DIRECTORY) ===
    USER_FULL_NAME(
            EntityType.USER,
            "fullName",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Họ và tên nhân sự cán bộ nhân viên",
            true
    ),
    USER_EMAIL(
            EntityType.USER,
            "email",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Email công ty hòm thư điện tử công vụ"
    ),
    JOB_TITLE(
            EntityType.USER,
            "jobTitle",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Chức danh chức vụ vị trí công việc của nhân sự"
    ),
    LINE_MANAGER(
            EntityType.USER,
            "lineManager",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Người quản lý trực tiếp lãnh đạo trưởng phòng"
    ),
    COMPANY_CEO(
            EntityType.TENANT,
            "ceo",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Tổng giám đốc CEO người điều hành cao nhất công ty",
            true
    ),

    // === DEPARTMENT ENTITY (VERTICAL ASPECTS: name, code, description, manager, branch, memberCount) ===
    DEPARTMENT_NAME(
            EntityType.DEPARTMENT,
            "name",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Tên phòng ban bộ phận đơn vị trực thuộc",
            true
    ),
    DEPARTMENT_CODE(
            EntityType.DEPARTMENT,
            "code",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Mã phòng ban mã bộ phận đơn vị"
    ),
    DEPARTMENT_DESCRIPTION(
            EntityType.DEPARTMENT,
            "description",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Chức năng nhiệm vụ mô tả công việc của phòng ban"
    ),
    DEPARTMENT_MANAGER(
            EntityType.DEPARTMENT,
            "manager",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Trưởng phòng người quản lý đứng đầu phòng ban"
    ),
    DEPARTMENT_BRANCH(
            EntityType.DEPARTMENT,
            "branch",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Chi nhánh trụ sở cơ sở trực thuộc của phòng ban"
    ),
    DEPARTMENT_MEMBER_COUNT(
            EntityType.DEPARTMENT,
            "memberCount",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Số lượng nhân sự quân số thành viên của phòng ban"
    ),

    // === BRANCH ENTITY (VERTICAL ASPECTS: name, address, manager, departments) ===
    BRANCH_NAME(
            EntityType.BRANCH,
            "name",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Tên chi nhánh trụ sở cơ sở làm việc",
            true
    ),
    BRANCH_ADDRESS(
            EntityType.BRANCH,
            "address",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Địa chỉ vị trí địa lý của chi nhánh trụ sở"
    ),
    BRANCH_MANAGER(
            EntityType.BRANCH,
            "manager",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Giám đốc chi nhánh người quản lý phụ trách chi nhánh"
    ),
    BRANCH_DEPARTMENTS(
            EntityType.BRANCH,
            "departments",
            BusinessDomain.AUTH,
            VisibilityTier.PUBLIC,
            List.of("user:read"),
            "Danh sách các phòng ban trực thuộc chi nhánh hoặc trụ sở chính"
    ),

    // === SHIFT ENTITY (SCHEDULE DOMAIN) ===
    SHIFT_STANDARD_HOURS(
            EntityType.SHIFT,
            "standardHours",
            BusinessDomain.SCHEDULE,
            VisibilityTier.PUBLIC,
            List.of("schedule:read"),
            "Khung giờ ca làm việc chuẩn giờ bắt đầu và giờ kết thúc ca làm"
    ),
    ASSIGNED_SHIFT(
            EntityType.SHIFT,
            "assignedShift",
            BusinessDomain.SCHEDULE,
            VisibilityTier.PROTECTED,
            List.of("schedule:read", "schedule:assign", "shift:swap_approve"),
            "Ca làm việc được phân công theo khung thời gian lịch ca cá nhân",
            true
    ),

    // === ATTENDANCE ENTITY (PROTECTED, TIME-ORTHOGONAL VIA TimeWindow) ===
    CHECKIN_STATUS(
            EntityType.ATTENDANCE,
            "checkinStatus",
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept", "attendance:approve_remote"),
            "Trạng thái điểm danh chấm công đúng giờ đi muộn vắng mặt vào ca",
            true
    ),
    /** @deprecated Dùng {@link #CHECKIN_STATUS} kết hợp {@code TimeWindow}. */
    @Deprecated
    TODAY_CHECKIN_STATUS(
            EntityType.ATTENDANCE,
            "checkinStatus",
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept", "attendance:approve_remote"),
            "Trạng thái điểm danh chấm công hôm nay đúng giờ đi muộn vắng mặt"
    ),
    CHECKIN_TIME(
            EntityType.ATTENDANCE,
            "checkinTime",
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Giờ check-in điểm danh vào ca đến sớm đến muộn"
    ),
    CHECKOUT_TIME(
            EntityType.ATTENDANCE,
            "checkoutTime",
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Giờ check-out kết thúc ca ra về"
    ),
    WORKING_DAYS(
            EntityType.ATTENDANCE,
            "workingDays",
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Số ngày công làm việc đi làm thực tế trong khoảng thời gian khảo sát"
    ),
    /** @deprecated Dùng {@link #WORKING_DAYS} kết hợp {@code TimeWindow}. */
    @Deprecated
    MONTHLY_WORKING_DAYS(
            EntityType.ATTENDANCE,
            "workingDays",
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Số ngày công làm việc đi làm thực tế trong tháng"
    ),
    LATE_COUNT(
            EntityType.ATTENDANCE,
            "lateCount",
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Số lần vi phạm đi muộn đi trễ trong khoảng thời gian khảo sát"
    ),
    /** @deprecated Dùng {@link #LATE_COUNT} kết hợp {@code TimeWindow}. */
    @Deprecated
    MONTHLY_LATE_COUNT(
            EntityType.ATTENDANCE,
            "lateCount",
            BusinessDomain.ATTENDANCE,
            VisibilityTier.PROTECTED,
            List.of("attendance:read", "timesheet:confirm_dept"),
            "Số lần vi phạm đi muộn đi trễ trong tháng"
    ),

    // === LEAVE ENTITY (PROTECTED) ===
    LEAVE_BALANCE(
            EntityType.LEAVE,
            "balance",
            BusinessDomain.LEAVE,
            VisibilityTier.PROTECTED,
            List.of("leave:read", "leave:policy_manage"),
            "Số ngày phép năm khả dụng số dư quỹ nghỉ phép còn phép và ngày đang giữ chỗ",
            true
    ),
    LEAVE_REQUESTS(
            EntityType.LEAVE,
            "requests",
            BusinessDomain.LEAVE,
            VisibilityTier.PROTECTED,
            List.of("leave:read", "leave:approve"),
            "Danh sách đơn xin nghỉ phép tiến trình phê duyệt đơn"
    ),

    // === PAYROLL ENTITY ===
    STANDARD_WORKING_DAYS(
            EntityType.PAYROLL,
            "standardWorkingDays",
            BusinessDomain.PAYROLL,
            VisibilityTier.PUBLIC,
            List.of("payroll:read", "payroll:read_own", "payroll:read_all"),
            "Số ngày công chuẩn định mức trong tháng kỳ lương"
    ),
    BASE_SALARY(
            EntityType.PAYROLL,
            "baseSalary",
            BusinessDomain.PAYROLL,
            VisibilityTier.PROTECTED,
            List.of("contract:salary_read", "payroll:read_all", "payroll:read_own", "compensation:read_own", "payroll:read"),
            "Mức lương cơ bản lương cứng lương hợp đồng thỏa thuận cố định ghi trên hợp đồng lao động",
            true
    ),
    NET_SALARY(
            EntityType.PAYROLL,
            "netSalary",
            BusinessDomain.PAYROLL,
            VisibilityTier.PROTECTED,
            List.of("payroll:read_all", "payroll:read_own", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve", "payroll:read"),
            "Lương thực nhận lương thực lĩnh lương net số tiền thực tế nhận về trong kỳ lương"
    ),
    PAYSLIP_SUMMARY(
            EntityType.PAYROLL,
            "payslipSummary",
            BusinessDomain.PAYROLL,
            VisibilityTier.PROTECTED,
            List.of("payroll:read_all", "payroll:read_own", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve", "payroll:read"),
            "Phiếu lương bảng lương chi tiết lương cơ bản theo công phụ cấp khấu trừ và lương thực nhận"
    ),

    // === ADJUSTMENT ENTITY (PROTECTED) ===
    ADJUSTMENT_REQUESTS(
            EntityType.ADJUSTMENT,
            "requests",
            BusinessDomain.ADJUSTMENT,
            VisibilityTier.PROTECTED,
            List.of("correction:approve", "attendance:read", "payroll:adjustment_create"),
            "Đơn giải trình chấm công bổ sung công quên check-in",
            true
    ),

    // === POLICY ENTITY (PUBLIC) ===
    COMPANY_POLICY(
            EntityType.POLICY,
            "companyPolicy",
            BusinessDomain.SYSTEM,
            VisibilityTier.PUBLIC,
            Collections.emptyList(),
            "Quy chế quy định nội quy chính sách công ty",
            true
    );

    private final EntityType rootEntity;
    private final String aspectKey;
    private final BusinessDomain domain;
    private final VisibilityTier visibility;
    private final List<String> permissionCodes;
    private final String semanticDescription;
    private final boolean primary;

    AttributeKey(
            EntityType rootEntity,
            String aspectKey,
            BusinessDomain domain,
            VisibilityTier visibility,
            List<String> permissionCodes,
            String semanticDescription) {
        this(rootEntity, aspectKey, domain, visibility, permissionCodes, semanticDescription, false);
    }

    AttributeKey(
            EntityType rootEntity,
            String aspectKey,
            BusinessDomain domain,
            VisibilityTier visibility,
            List<String> permissionCodes,
            String semanticDescription,
            boolean primary) {
        this.rootEntity = rootEntity;
        this.aspectKey = aspectKey;
        this.domain = domain;
        this.visibility = visibility;
        this.permissionCodes = permissionCodes != null ? permissionCodes : Collections.emptyList();
        this.semanticDescription = semanticDescription;
        this.primary = primary;
    }

    public boolean isPublic() {
        return visibility == VisibilityTier.PUBLIC;
    }

    public boolean isProtected() {
        return visibility == VisibilityTier.PROTECTED;
    }

    public EntityType rootEntity() {
        return rootEntity;
    }

    public String aspectKey() {
        return aspectKey;
    }

    public String verticalPath() {
        return rootEntity.name() + "." + aspectKey;
    }

    /**
     * Quy các alias thời gian cũ về key trục dọc chuẩn duy nhất.
     */
    public AttributeKey canonical() {
        return switch (this) {
            case TODAY_CHECKIN_STATUS -> CHECKIN_STATUS;
            case MONTHLY_WORKING_DAYS -> WORKING_DAYS;
            case MONTHLY_LATE_COUNT -> LATE_COUNT;
            default -> this;
        };
    }

    public boolean isLegacyAlias() {
        return canonical() != this;
    }

    /**
     * Tra cứu chuẩn hóa từ cả dạng trục dọc ("DEPARTMENT.description" hoặc ("DEPARTMENT", "description"))
     * lẫn dạng mã phẳng cũ ("DEPARTMENT_DESCRIPTION", "TODAY_CHECKIN_STATUS") về 1 AttributeKey duy nhất.
     */
    public static Optional<AttributeKey> fromLegacyOrVertical(String codeOrEntity, String aspect) {
        if (codeOrEntity == null || codeOrEntity.isBlank()) {
            return Optional.empty();
        }
        String trimmedFirst = codeOrEntity.trim();
        String trimmedAspect = aspect != null ? aspect.trim() : null;

        // Dạng "ENTITY.aspect"
        if ((trimmedAspect == null || trimmedAspect.isEmpty()) && trimmedFirst.contains(".")) {
            int dot = trimmedFirst.indexOf('.');
            String entityPart = trimmedFirst.substring(0, dot).trim();
            String aspectPart = trimmedFirst.substring(dot + 1).trim();
            return fromLegacyOrVertical(entityPart, aspectPart);
        }

        // Dạng (EntityType, aspectKey)
        if (trimmedAspect != null && !trimmedAspect.isEmpty()) {
            String entityUpper = trimmedFirst.toUpperCase(Locale.ROOT);
            String normalizedAspect = normalizeAspectToken(trimmedAspect);
            for (AttributeKey key : values()) {
                if (key.isLegacyAlias()) continue;
                if (key.rootEntity.name().equals(entityUpper)
                        && normalizeAspectToken(key.aspectKey).equals(normalizedAspect)) {
                    return Optional.of(key);
                }
            }
            // Thử ghép ENTITY_ASPECT
            String combined = entityUpper + "_" + trimmedAspect.toUpperCase(Locale.ROOT).replace('-', '_');
            for (AttributeKey key : values()) {
                if (key.name().equals(combined)) {
                    return Optional.of(key.canonical());
                }
            }
            // Fallback trục dọc thông minh: khi LLM gắn prefix entity gốc (vd: USER.baseSalary, USER.leaveBalance)
            // hoặc viết gọn status cho ATTENDANCE (ATTENDANCE.status -> ATTENDANCE.checkinStatus)
            if ("ATTENDANCE".equals(entityUpper) && "status".equals(normalizedAspect)) {
                return Optional.of(CHECKIN_STATUS);
            }
            for (AttributeKey key : values()) {
                if (key.isLegacyAlias()) continue;
                if (normalizeAspectToken(key.aspectKey).equals(normalizedAspect)
                        || normalizeAspectToken(key.name()).equals(normalizedAspect)) {
                    return Optional.of(key);
                }
            }
            return Optional.empty();
        }

        // Dạng mã enum phẳng ("DEPARTMENT_DESCRIPTION", "TODAY_CHECKIN_STATUS", ...)
        String normalizedCode = trimmedFirst.toUpperCase(Locale.ROOT).replace('-', '_');
        for (AttributeKey key : values()) {
            if (key.name().equals(normalizedCode)) {
                return Optional.of(key.canonical());
            }
        }
        return Optional.empty();
    }

    public static Optional<AttributeKey> fromLegacyOrVertical(String codeOrVerticalPath) {
        return fromLegacyOrVertical(codeOrVerticalPath, null);
    }

    /**
     * Trả về tất cả các thuộc tính chuẩn (không trùng alias) mở rộng theo chiều dọc từ 1 EntityType gốc.
     */
    public static List<AttributeKey> aspectsOf(EntityType entityType) {
        if (entityType == null) return Collections.emptyList();
        return Arrays.stream(values())
                .filter(k -> !k.isLegacyAlias() && k.rootEntity == entityType)
                .toList();
    }

    /**
     * Trả về thuộc tính định danh mặc định gắn trực tiếp trên {@link EntityType} thông qua cờ {@code primary}
     * (1 nguồn sự thật duy nhất ngay trên metadata của enum, không hardcode {@code switch-case}).
     */
    public static AttributeKey defaultAspectOf(EntityType entityType) {
        if (entityType == null) {
            return USER_FULL_NAME;
        }
        List<AttributeKey> aspects = aspectsOf(entityType);
        for (AttributeKey key : aspects) {
            if (key.primary) {
                return key;
            }
        }
        return aspects.isEmpty() ? USER_FULL_NAME : aspects.get(0);
    }

    private static String normalizeAspectToken(String raw) {
        return raw.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "").replace(" ", "");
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
