package com.attendance.module.auth.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.DomainPermission;
import com.attendance.module.auth.model.JobTitle;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DomainPermissionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Động cơ Phân quyền Đa chiều (MDO-RBAC Engine):
 * Role <-> Level <-> Job Title <-> Department <-> Department Functions/Domain
 * 
 * Đảm bảo:
 * 1. 100% Base Permissions (ESS) cho mọi vị trí.
 * 2. Phân quyền quản lý theo Level (Level 2 Tổng Giám đốc, Level 1 Giám đốc chi nhánh, Level 1 Trưởng phòng).
 * 3. Tự động ánh xạ quyền chuyên môn nghiệp vụ theo Department Domain (Kế toán tự có quyền Lương,
 *    Nhân sự tự có quyền Ca kíp; các phòng ban khác bị khóa quyền Lương/Nhân sự).
 * 4. Strict Level & Scope Gatekeeper: Chặn tuyệt đối duyệt ngang hàng (Level A == Level B) hoặc duyệt ngược cấp (Level A < Level B).
 */
@Service
@Slf4j
public class OrganizationPermissionMappingEngine {

    private final DomainPermissionRepository domainPermissionRepository;

    // 1. 100% Base Permissions (Quyền lợi cá nhân tự phục vụ xuyên miền - ESS)
    // Lưu ý: chỉ gồm schedule:read_own (lịch cá nhân), KHÔNG gồm schedule:read (lịch cả phòng)
    public static final Set<String> BASE_PERMISSIONS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "attendance:checkin",
            "attendance:read_own",
            "leave:submit_own",
            "leave:read_own",
            "leave:cancel_own",
            "leave:submit",
            "correction:submit",
            "schedule:read_own",
            "payroll:read_own",
            "compensation:read_own",
            "insurance:read_own",
            "salary-advance:read_own",
            "salary-advance:submit_own",
            "user:read_own",
            "user:update_contact_own",
            "user:update_bank_own",
            "face:register_first",
            "face:request_reregister",
            "shift:read",
            "shift:swap_propose",
            "shift:swap_accept",
            "policy:read"
    )));

    // 2. Quyền quản lý cấp Tổng Giám đốc (CEO - Level 2)
    public static final Set<String> CEO_MANAGEMENT_PERMISSIONS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "attendance:read_all",
            "attendance:read_scope",
            "leave:read_all",
            "leave:read_scope",
            "leave:approve",
            "leave:approve_ot",
            "leave:policy_manage",
            "correction:approve",
            "schedule:read",
            "schedule:assign",
            "timesheet:unlock",
            "payroll:read_all",
            "payroll:approve",
            "payroll:lock",
            "payroll:export",
            "payroll:export_unc",
            "payroll:reconcile_paid",
            "payroll:reject",
            "payroll:reopen",
            "payroll:sign_lock",
            "salary-advance:read",
            "salary-advance:policy_manage",
            "salary:change_approve",
            "allowance:policy_approve",
            "insurance:declaration_approve",
            "audit:read",
            "audit:read_tenant",
            "report:executive",
            "report:payroll_summary",
            "report:export",
            "org:read",
            "org:structure_approve",
            "user:read",
            "user:read_core"
    )));

    // 3. Quyền quản lý cấp Giám đốc Chi nhánh (DIRECTOR - Level 1)
    public static final Set<String> BRANCH_DIRECTOR_MANAGEMENT_PERMISSIONS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "attendance:read_scope",
            "leave:read_scope",
            "leave:approve",
            "leave:approve_ot",
            "correction:approve",
            "schedule:read",
            "schedule:assign",
            "timesheet:unlock",
            "report:branch",
            "report:export",
            "org:read",
            "user:read",
            "user:read_core",
            "salary-advance:read"
    )));

    // 4. Quyền quản lý cấp Trưởng phòng (DEPT_HEAD - Level 1)
    public static final Set<String> DEPT_HEAD_MANAGEMENT_PERMISSIONS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "attendance:read_dept",
            "attendance:read_scope",
            "attendance:approve_remote",
            "attendance:manual_checkout",
            "leave:read_scope",
            "leave:approve",
            "leave:approve_ot",
            "correction:approve",
            "schedule:read",
            "schedule:assign",
            "shift:swap_approve",
            "user:read",
            "user:read_core",
            "timesheet:confirm_dept",
            "report:department",
            "report:export"
    )));

    // 5. Quyền chuyên môn mặc định theo từng Domain nghiệp vụ
    public static final Set<String> HR_DOMAIN_PERMISSIONS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "schedule:assign",
            "user:onboard",
            "face:manage",
            "attendance:export"
    )));

    public static final Set<String> PAYROLL_DOMAIN_PERMISSIONS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "payroll:calculate",
            "payroll:verify",
            "disbursement:create",
            "insurance:enrollment_manage",
            "payroll:export"
    )));

    public static final Set<String> TECH_DOMAIN_PERMISSIONS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "org:device_location_manage",
            "system:config"
    )));

    public static final Set<String> BUSINESS_DOMAIN_PERMISSIONS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "report:department",
            "report:export",
            "org:read"
    )));

    public static final Set<String> GENERAL_DOMAIN_PERMISSIONS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "attendance:read_scope",
            "leave:read_scope",
            "leave:approve",
            "leave:approve_ot",
            "correction:approve",
            "report:executive",
            "salary:change_approve",
            "payroll:read_all",
            "payroll:approve",
            "payroll:reject",
            "disbursement:sign_approve",
            "allowance:policy_approve",
            "insurance:declaration_approve",
            "leave:policy_manage",
            "org:structure_approve"
    )));

    public OrganizationPermissionMappingEngine() {
        this.domainPermissionRepository = null;
    }

    @Autowired(required = false)
    public OrganizationPermissionMappingEngine(DomainPermissionRepository domainPermissionRepository) {
        this.domainPermissionRepository = domainPermissionRepository;
    }

    /**
     * Suy diễn toàn bộ quyền hạn hợp lệ cho một người dùng dựa trên mô hình đa chiều:
     * Role <-> Level <-> Job Title <-> Department <-> Department Domain
     */
    public Set<String> derivePermissions(User user, JobTitle jobTitle, Department department) {
        if (jobTitle == null && user != null) {
            jobTitle = user.getJobTitleEntity();
            if (jobTitle == null && (user.getJobTitle() != null || user.getRole() != null)) {
                jobTitle = JobTitle.builder()
                        .titleCode(user.getJobTitle())
                        .defaultRole(user.getRole())
                        .build();
            }
        }
        if (department == null && user != null) {
            department = user.getDepartmentEntity();
        }

        // Ràng buộc tổ chức: Giám đốc cho phép department = null; Trưởng phòng/CV/NV bắt buộc có phòng ban
        validateOrganizationBinding(user, jobTitle, department);

        Set<String> permissions = new LinkedHashSet<>(BASE_PERMISSIONS);

        if (jobTitle == null) {
            return permissions;
        }

        String titleCode = jobTitle.getTitleCode() != null ? jobTitle.getTitleCode().trim().toUpperCase() : "";
        String defaultRole = jobTitle.getDefaultRole() != null ? jobTitle.getDefaultRole().trim().toUpperCase() : "";
        Integer level = jobTitle.getLevel();
        boolean isGeneralLeadership = "CEO".equals(titleCode)
                || "ROLE_EXECUTIVE".equals(defaultRole)
                || ("ROLE_DIRECTOR".equals(defaultRole) && level != null && level >= 2);

        // 1. Phân quyền quản lý theo Level & Chức danh
        if ("CEO".equals(titleCode) || (level != null && level >= 2 && ("ROLE_DIRECTOR".equals(defaultRole) || "ROLE_EXECUTIVE".equals(defaultRole)))) {
            // Tổng Giám đốc Level 2 -> Quyền lãnh đạo toàn công ty
            permissions.addAll(CEO_MANAGEMENT_PERMISSIONS);
        } else if ("DIRECTOR".equals(titleCode) || ("ROLE_DIRECTOR".equals(defaultRole) && (level == null || level == 1))) {
            // Giám đốc Chi nhánh Level 1 -> Quyền lãnh đạo chi nhánh
            permissions.addAll(BRANCH_DIRECTOR_MANAGEMENT_PERMISSIONS);
        } else if ("DEPT_HEAD".equals(titleCode) || "ROLE_MANAGER".equals(defaultRole)) {
            // Trưởng phòng Level 1 -> Quyền quản lý phòng ban
            permissions.addAll(DEPT_HEAD_MANAGEMENT_PERMISSIONS);
        }

        // 2. Phân quyền chuyên môn tự động theo Department Domain
        if (department != null && department.getDomain() != null) {
            String domain = department.getDomain().trim().toUpperCase();
            Set<String> domainPerms = resolveDomainPermissions(domain);
            if (!"GENERAL".equals(domain) || isGeneralLeadership) {
                permissions.addAll(domainPerms);
            }
        }

        // Đảm bảo nguyên tắc phân lập nghiệp vụ:
        // Nếu không thuộc phòng Kế toán (Domain PAYROLL) và không phải CEO -> Tuyệt đối không có quyền Lương
        boolean isCeo = "CEO".equals(titleCode) || (level != null && level >= 2 && "ROLE_DIRECTOR".equals(defaultRole));
        boolean isPayrollDept = department != null && "PAYROLL".equalsIgnoreCase(department.getDomain());
        if (!isCeo && !isPayrollDept) {
            permissions.removeAll(PAYROLL_DOMAIN_PERMISSIONS);
        }

        // Nếu không thuộc phòng Nhân sự (Domain HR) và không phải Manager/Director -> Không có quyền tuyển dụng/onboard/face ID nhân sự
        boolean isHrDept = department != null && "HR".equalsIgnoreCase(department.getDomain());
        boolean isManagerOrAbove = isCeo || "DIRECTOR".equals(titleCode) || "DEPT_HEAD".equals(titleCode)
                || "ROLE_DIRECTOR".equals(defaultRole) || "ROLE_EXECUTIVE".equals(defaultRole)
                || "ROLE_MANAGER".equals(defaultRole) || "ROLE_LINE_MANAGER".equals(defaultRole);
        if (!isHrDept && !isManagerOrAbove) {
            permissions.remove("user:onboard");
            permissions.remove("face:manage");
            permissions.remove("schedule:assign");
            permissions.remove("attendance:export");
        }

        // Khóa chặt quyền xem lịch ca của phòng (schedule:read):
        // Chỉ Trưởng phòng (DEPT_HEAD - Rank 3) hoặc cấp cao hơn như Giám đốc (DIRECTOR, CEO - Rank 4, 5) mới được xem lịch ca của phòng.
        // Nhân viên & Chuyên viên chỉ được xem lịch ca của chính mình (schedule:read_own).
        if (!isManagerOrAbove) {
            permissions.remove("schedule:read");
        }

        return Collections.unmodifiableSet(permissions);
    }

    public record LayeredPermissions(
            Set<String> selfServicePermissions,
            Set<String> managementPermissions,
            Set<String> domainPermissions,
            Set<String> effectivePermissions
    ) {}

    public Set<String> getSelfServicePermissions() {
        return BASE_PERMISSIONS;
    }

    public LayeredPermissions deriveLayeredPermissions(User user, JobTitle jobTitle, Department department) {
        Set<String> effective = derivePermissions(user, jobTitle, department);
        Set<String> selfService = new LinkedHashSet<>(BASE_PERMISSIONS);
        Set<String> domainPerms = new LinkedHashSet<>();
        if (department != null && department.getDomain() != null) {
            domainPerms.addAll(resolveDomainPermissions(department.getDomain()));
            domainPerms.retainAll(effective);
        }
        Set<String> managementPerms = new LinkedHashSet<>(effective);
        managementPerms.removeAll(selfService);
        managementPerms.removeAll(domainPerms);
        return new LayeredPermissions(
                Collections.unmodifiableSet(selfService),
                Collections.unmodifiableSet(managementPerms),
                Collections.unmodifiableSet(domainPerms),
                effective
        );
    }

    /**
     * Kiểm tra tài khoản có thẩm quyền xem lịch ca của phòng ban hay không.
     * Chỉ Trưởng phòng (Rank 3) hoặc cấp cao hơn như Giám đốc Chi nhánh (Rank 4), Tổng Giám đốc (Rank 5) mới có quyền.
     */
    public boolean canViewDepartmentSchedule(User user) {
        if (user == null) {
            return false;
        }
        if ("ROLE_ADMIN".equalsIgnoreCase(user.getRole())) {
            return true;
        }
        return resolveApprovalLevel(user) >= 3;
    }

    /**
     * Nạp quyền chuyên môn từ Database (domain_permissions) hoặc dự phòng static mapping
     */
    public Set<String> resolveDomainPermissions(String domain) {
        if (domain == null || domain.isBlank()) {
            return Collections.emptySet();
        }
        String normDomain = domain.trim().toUpperCase();

        if (domainPermissionRepository != null) {
            try {
                List<DomainPermission> dbPerms = domainPermissionRepository.findByDomain(normDomain);
                if (dbPerms != null && !dbPerms.isEmpty()) {
                    return dbPerms.stream()
                            .map(DomainPermission::getPermission)
                            .filter(Objects::nonNull)
                            .map(Permission::getCode)
                            .collect(Collectors.toSet());
                }
            } catch (Exception e) {
                log.warn("Could not query domain_permissions for domain {}: {}", normDomain, e.getMessage());
            }
        }

        return switch (normDomain) {
            case "HR" -> HR_DOMAIN_PERMISSIONS;
            case "PAYROLL" -> PAYROLL_DOMAIN_PERMISSIONS;
            case "TECH" -> TECH_DOMAIN_PERMISSIONS;
            case "BUSINESS" -> BUSINESS_DOMAIN_PERMISSIONS;
            case "GENERAL" -> GENERAL_DOMAIN_PERMISSIONS;
            default -> Collections.emptySet();
        };
    }

    /**
     * Kiểm tra ràng buộc cơ cấu tổ chức:
     * - Giám đốc (CEO, DIRECTOR): cho phép department = null
     * - Trưởng phòng, Chuyên viên, Nhân viên: bắt buộc có phòng ban hợp lệ thuộc chi nhánh
     */
    public void validateOrganizationBinding(User user, JobTitle jobTitle, Department department) {
        if (jobTitle == null) {
            if (user != null && ("ROLE_ADMIN".equals(user.getRole()) || "ROLE_EXECUTIVE".equals(user.getRole()))) {
                return;
            }
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chức danh không được để trống");
        }

        String titleCode = jobTitle.getTitleCode() != null ? jobTitle.getTitleCode().trim().toUpperCase() : "";
        String role = jobTitle.getDefaultRole() != null ? jobTitle.getDefaultRole().trim().toUpperCase() : "";
        Integer level = jobTitle.getLevel();

        boolean isDirector = "CEO".equals(titleCode) || "DIRECTOR".equals(titleCode)
                || "ROLE_DIRECTOR".equals(role) || "ROLE_EXECUTIVE".equals(role)
                || (level != null && level >= 2)
                || (jobTitle.getTitleName() != null && jobTitle.getTitleName().toLowerCase().contains("giám đốc"));

        if (isDirector) {
            // Giám đốc cho phép department = null
            return;
        }

        // Trưởng phòng/CV/NV bắt buộc có phòng ban hợp lệ
        if (department == null) {
            String name = jobTitle.getTitleName() != null ? jobTitle.getTitleName() : titleCode;
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chức danh " + name + " bắt buộc phải thuộc một phòng ban hợp lệ");
        }

        // Kiểm tra tính nhất quán chi nhánh giữa User và Department
        if (user != null && user.getBranch() != null && department.getBranch() != null) {
            if (!Objects.equals(user.getBranch().getId(), department.getBranch().getId())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Phòng ban " + department.getDepartmentName() + " không thuộc chi nhánh của nhân viên");
            }
        }
    }

    /**
     * Phân giải thứ bậc phê duyệt (Approval Hierarchy Rank):
     * CEO = 5
     * DIRECTOR (Giám đốc Chi nhánh) = 4
     * DEPT_HEAD (Trưởng phòng) = 3
     * SPECIALIST (Chuyên viên) = 2
     * OFFICIAL_STAFF (Nhân viên) = 1
     */
    public int resolveApprovalLevel(User user) {
        if (user == null) {
            return 0;
        }
        if (user.getJobTitleEntity() != null) {
            int lvl = resolveApprovalLevel(user.getJobTitleEntity());
            if (lvl > 0) {
                return lvl;
            }
        }
        // Fallback sang thông tin chức danh text hoặc vai trò hệ thống
        String title = user.getJobTitle() != null ? user.getJobTitle().trim().toUpperCase() : "";
        String role = user.getRole() != null ? user.getRole().trim().toUpperCase() : "";

        if ("CEO".equals(title) || role.contains("EXECUTIVE")) {
            return 5;
        }
        if ("DIRECTOR".equals(title) || "ROLE_DIRECTOR".equals(role) || title.contains("GIÁM ĐỐC") || title.contains("GIAM DOC")) {
            return 4;
        }
        if ("DEPT_HEAD".equals(title) || "ROLE_MANAGER".equals(role) || "ROLE_LINE_MANAGER".equals(role) || title.contains("TRƯỞNG PHÒNG") || title.contains("TRUONG PHONG")) {
            return 3;
        }
        if ("SPECIALIST".equals(title) || "ROLE_SPECIALIST".equals(role) || title.contains("CHUYÊN VIÊN") || title.contains("CHUYEN VIEN")) {
            return 2;
        }
        if ("OFFICIAL_STAFF".equals(title) || "ROLE_STAFF".equals(role) || "ROLE_EMPLOYEE".equals(role) || title.contains("NHÂN VIÊN") || title.contains("NHAN VIEN")) {
            return 1;
        }

        if (user.getSystemRoles() != null) {
            for (var sr : user.getSystemRoles()) {
                if (sr != null && sr.getRoleCode() != null) {
                    String sc = sr.getRoleCode().trim().toUpperCase();
                    if ("ROLE_EXECUTIVE".equals(sc)) return 5;
                    if ("ROLE_DIRECTOR".equals(sc)) return 4;
                    if ("ROLE_MANAGER".equals(sc) || "ROLE_LINE_MANAGER".equals(sc)) return 3;
                    if ("ROLE_SPECIALIST".equals(sc)) return 2;
                    if ("ROLE_STAFF".equals(sc) || "ROLE_EMPLOYEE".equals(sc)) return 1;
                }
            }
        }

        return 0;
    }

    public int resolveApprovalLevel(JobTitle jt) {
        if (jt == null) {
            return 0;
        }
        String code = jt.getTitleCode() != null ? jt.getTitleCode().trim().toUpperCase() : "";
        String role = jt.getDefaultRole() != null ? jt.getDefaultRole().trim().toUpperCase() : "";
        String name = jt.getTitleName() != null ? jt.getTitleName().trim().toUpperCase() : "";
        Integer level = jt.getLevel();

        if ("CEO".equals(code) || (level != null && level >= 2 && ("ROLE_DIRECTOR".equals(role) || "ROLE_EXECUTIVE".equals(role)))) {
            return 5;
        }
        if ("DIRECTOR".equals(code) || ("ROLE_DIRECTOR".equals(role) && (level == null || level == 1)) || name.contains("GIÁM ĐỐC") || name.contains("GIAM DOC")) {
            return 4;
        }
        if ("DEPT_HEAD".equals(code) || "ROLE_MANAGER".equals(role) || "ROLE_LINE_MANAGER".equals(role) || name.contains("TRƯỞNG PHÒNG") || name.contains("TRUONG PHONG")) {
            return 3;
        }
        if ("SPECIALIST".equals(code) || "ROLE_SPECIALIST".equals(role) || name.contains("CHUYÊN VIÊN") || name.contains("CHUYEN VIEN")) {
            return 2;
        }
        if ("OFFICIAL_STAFF".equals(code) || "ROLE_STAFF".equals(role) || "ROLE_EMPLOYEE".equals(role) || name.contains("NHÂN VIÊN") || name.contains("NHAN VIEN")) {
            return 1;
        }

        return level != null ? level : 0;
    }

    /**
     * Kiểm tra nhanh thẩm quyền phê duyệt giữa hai tài khoản
     */
    public boolean canApprove(User approver, User submitter) {
        try {
            validateApprovalHierarchy(approver, submitter);
            return true;
        } catch (AppException e) {
            return false;
        }
    }

    /**
     * Logic chặn duyệt ngang hàng & duyệt ngược cấp (*Strict Level & Scope Gatekeeper*):
     * - Cấp trên duyệt cấp dưới (Level(A) > Level(B))
     * - Tuyệt đối chặn 403 nếu cấp bằng nhau duyệt nhau (Level(A) == Level(B)) hoặc cấp dưới duyệt cấp trên (Level(A) < Level(B)).
     * - Chặn tuyệt đối cấp không có thẩm quyền phê duyệt (Chuyên viên, Nhân viên < Rank 3).
     * - Kiểm tra phạm vi Scope: Trưởng phòng chỉ duyệt trong phòng ban; Giám đốc Chi nhánh chỉ duyệt trong chi nhánh.
     */
    public void validateApprovalHierarchy(User approver, User submitter) {
        if (approver == null || submitter == null) {
            throw new AppException(ErrorCode.FORBIDDEN, "Thông tin người phê duyệt hoặc người nộp không hợp lệ");
        }

        // Cấm tự duyệt chính mình
        if (approver.getId() != null && approver.getId().equals(submitter.getId())) {
            throw new AppException(ErrorCode.FORBIDDEN, "Không được phép tự phê duyệt yêu cầu của chính mình");
        }

        int approverLevel = resolveApprovalLevel(approver);
        int submitterLevel = resolveApprovalLevel(submitter);

        if (approverLevel <= submitterLevel) {
            if (approverLevel == submitterLevel) {
                throw new AppException(ErrorCode.FORBIDDEN,
                        "Cấm duyệt ngang hàng: Cấp bậc người duyệt bằng cấp bậc người nộp (" + approverLevel + " == " + submitterLevel + ")");
            } else {
                throw new AppException(ErrorCode.FORBIDDEN,
                        "Cấm duyệt ngược cấp: Cấp bậc người duyệt thấp hơn người nộp (" + approverLevel + " < " + submitterLevel + ")");
            }
        }

        // Người duyệt bắt buộc phải có thẩm quyền quản lý (Tối thiểu cấp Trưởng phòng - Rank 3 trở lên)
        // Chuyên viên (Rank 2) và Nhân viên (Rank 1) tuyệt đối không có thẩm quyền phê duyệt
        if (approverLevel < 3) {
            throw new AppException(ErrorCode.FORBIDDEN,
                    "Cấp bậc người duyệt không có thẩm quyền phê duyệt đơn từ (yêu cầu cấp Quản lý trở lên)");
        }

        // Scope Gatekeeper:
        // Trưởng phòng (Level 3): Chỉ duyệt nhân sự trong cùng phòng ban
        if (approverLevel == 3) {
            Long approverDeptId = approver.getDepartmentId();
            Long submitterDeptId = submitter.getDepartmentId();
            if (approverDeptId == null || submitterDeptId == null || !approverDeptId.equals(submitterDeptId)) {
                throw new AppException(ErrorCode.FORBIDDEN,
                        "Trưởng phòng không thể phê duyệt nhân sự ngoài phòng ban phụ trách");
            }
        }
        // Giám đốc Chi nhánh (Level 4): Chỉ duyệt nhân sự trong cùng chi nhánh
        else if (approverLevel == 4) {
            Long approverBranchId = approver.getBranch() != null ? approver.getBranch().getId() : null;
            Long submitterBranchId = submitter.getBranch() != null ? submitter.getBranch().getId() : null;
            if (approverBranchId == null || submitterBranchId == null || !approverBranchId.equals(submitterBranchId)) {
                throw new AppException(ErrorCode.FORBIDDEN,
                        "Giám đốc chi nhánh không thể phê duyệt nhân sự ngoài chi nhánh phụ trách");
            }
        }
    }
}
