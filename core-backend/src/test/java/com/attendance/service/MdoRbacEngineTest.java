package com.attendance.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.UserRole;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.JobTitle;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.OrganizationPermissionMappingEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("MDO-RBAC Engine Tests - Động cơ Phân quyền Đa chiều")
class MdoRbacEngineTest {

    private OrganizationPermissionMappingEngine engine;

    private Branch hqBranch;
    private Branch hnBranch;

    private Department hrDept;
    private Department accDept;
    private Department techDept;
    private Department salesDept;
    private Department diffBranchDept;

    private JobTitle ceoTitle;
    private JobTitle directorTitle;
    private JobTitle deptHeadTitle;
    private JobTitle specialistTitle;
    private JobTitle staffTitle;

    @BeforeEach
    void setUp() {
        engine = new OrganizationPermissionMappingEngine();

        // Branches
        hqBranch = Branch.builder().id(1L).branchCode("TSC").branchName("Trụ sở chính").build();
        hnBranch = Branch.builder().id(2L).branchCode("CNHN").branchName("Chi nhánh Hà Nội").build();

        // Departments
        hrDept = Department.builder()
                .id(10L)
                .departmentCode("HN-HR")
                .departmentName("Phòng Nhân sự")
                .domain("HR")
                .branch(hqBranch)
                .status(AccountStatus.ACTIVE)
                .build();

        accDept = Department.builder()
                .id(20L)
                .departmentCode("HN-ACC")
                .departmentName("Phòng Kế toán - Tài chính")
                .domain("PAYROLL")
                .branch(hqBranch)
                .status(AccountStatus.ACTIVE)
                .build();

        techDept = Department.builder()
                .id(30L)
                .departmentCode("HN-TECH")
                .departmentName("Phòng Kỹ thuật & Triển khai")
                .domain("TECH")
                .branch(hqBranch)
                .status(AccountStatus.ACTIVE)
                .build();

        salesDept = Department.builder()
                .id(40L)
                .departmentCode("HN-SALES")
                .departmentName("Phòng Kinh doanh")
                .domain("BUSINESS")
                .branch(hqBranch)
                .status(AccountStatus.ACTIVE)
                .build();

        diffBranchDept = Department.builder()
                .id(50L)
                .departmentCode("HN-BRANCH-DIFF")
                .departmentName("Phòng Ngoại tỉnh")
                .domain("BUSINESS")
                .branch(hnBranch)
                .status(AccountStatus.ACTIVE)
                .build();

        // Job Titles
        ceoTitle = JobTitle.builder()
                .id(1L)
                .titleCode("CEO")
                .titleName("Tổng Giám đốc")
                .level(2)
                .defaultRole(UserRole.DIRECTOR.value())
                .status(AccountStatus.ACTIVE)
                .build();

        directorTitle = JobTitle.builder()
                .id(2L)
                .titleCode("DIRECTOR")
                .titleName("Giám đốc Chi nhánh")
                .level(1)
                .defaultRole(UserRole.DIRECTOR.value())
                .status(AccountStatus.ACTIVE)
                .build();

        deptHeadTitle = JobTitle.builder()
                .id(3L)
                .titleCode("DEPT_HEAD")
                .titleName("Trưởng phòng")
                .level(1)
                .defaultRole(UserRole.MANAGER.value())
                .status(AccountStatus.ACTIVE)
                .build();

        specialistTitle = JobTitle.builder()
                .id(4L)
                .titleCode("SPECIALIST")
                .titleName("Chuyên viên")
                .level(1)
                .defaultRole(UserRole.SPECIALIST.value())
                .status(AccountStatus.ACTIVE)
                .build();

        staffTitle = JobTitle.builder()
                .id(5L)
                .titleCode("OFFICIAL_STAFF")
                .titleName("Nhân viên")
                .level(1)
                .defaultRole(UserRole.STAFF.value())
                .status(AccountStatus.ACTIVE)
                .build();
    }

    @Test
    @DisplayName("1. Tạo Tổng Giám đốc Level 2 -> Không cần phòng ban, nhận quyền toàn công ty")
    void testCeoLevel2_NoDepartmentRequired_ReceivesCompanyWidePermissions() {
        User ceo = User.builder()
                .id(100L)
                .fullName("Nguyễn Minh Anh (Tổng Giám đốc)")
                .email("ceo@congty.com")
                .jobTitleEntity(ceoTitle)
                .departmentEntity(null) // Không cần phòng ban
                .branch(hqBranch)
                .build();

        // Không ném exception khi department = null
        Set<String> permissions = assertDoesNotThrow(() ->
                engine.derivePermissions(ceo, ceoTitle, null));

        // 100% Base Permissions
        assertTrue(permissions.contains("attendance:checkin"));
        assertTrue(permissions.contains("leave:submit_own"));
        assertTrue(permissions.contains("payroll:read_own"));
        assertTrue(permissions.contains("shift:read"));

        // Quyền lãnh đạo toàn công ty
        assertTrue(permissions.contains("attendance:read_all"));
        assertTrue(permissions.contains("payroll:read_all"));
        assertTrue(permissions.contains("payroll:approve"));
        assertTrue(permissions.contains("payroll:sign_lock"));
        assertTrue(permissions.contains("leave:read_all"));
        assertTrue(permissions.contains("report:executive"));
        assertTrue(permissions.contains("report:payroll_summary"));
        assertTrue(permissions.contains("org:structure_approve"));
    }

    @Test
    @DisplayName("2. Tạo Giám đốc Chi nhánh Level 1 -> Không cần phòng ban, nhận quyền chi nhánh")
    void testBranchDirectorLevel1_NoDepartmentRequired_ReceivesBranchPermissions() {
        User director = User.builder()
                .id(101L)
                .fullName("Trần Quốc Bảo (Giám đốc Chi nhánh)")
                .email("director@congty.com")
                .jobTitleEntity(directorTitle)
                .departmentEntity(null) // Không cần phòng ban
                .branch(hnBranch)
                .build();

        Set<String> permissions = assertDoesNotThrow(() ->
                engine.derivePermissions(director, directorTitle, null));

        // 100% Base Permissions
        assertTrue(permissions.contains("attendance:checkin"));
        assertTrue(permissions.contains("leave:submit_own"));
        assertTrue(permissions.contains("payroll:read_own"));

        // Quyền chi nhánh
        assertTrue(permissions.contains("attendance:read_scope"));
        assertTrue(permissions.contains("leave:read_scope"));
        assertTrue(permissions.contains("report:branch"));
        assertTrue(permissions.contains("schedule:assign"));
        assertTrue(permissions.contains("timesheet:unlock"));

        // Không có các đặc quyền tối cao của Tổng Giám đốc
        assertFalse(permissions.contains("report:executive"), "Giám đốc chi nhánh không có quyền report:executive của CEO");
        assertFalse(permissions.contains("org:structure_approve"), "Giám đốc chi nhánh không có quyền phê duyệt cơ cấu tổ chức");
        assertFalse(permissions.contains("payroll:sign_lock"), "Giám đốc chi nhánh không có quyền ký khóa sổ lương toàn công ty");
    }

    @Test
    @DisplayName("3. Tạo Chuyên viên phòng Kế toán -> Tự động có quyền Lương, không có quyền Ca kíp")
    void testAccountingSpecialist_AutoReceivesPayrollPermissions_NoScheduleAssign() {
        User accountant = User.builder()
                .id(102L)
                .fullName("Lê Thu Hà (Chuyên viên Kế toán)")
                .email("accountant@congty.com")
                .jobTitleEntity(specialistTitle)
                .departmentEntity(accDept)
                .branch(hqBranch)
                .build();

        Set<String> permissions = engine.derivePermissions(accountant, specialistTitle, accDept);

        // 100% Base Permissions
        assertTrue(permissions.contains("attendance:checkin"));
        assertTrue(permissions.contains("leave:submit_own"));
        assertTrue(permissions.contains("payroll:read_own"));

        // Tự động có quyền chuyên môn Lương (PAYROLL Domain)
        assertTrue(permissions.contains("payroll:calculate"));
        assertTrue(permissions.contains("payroll:verify"));
        assertTrue(permissions.contains("disbursement:create"));
        assertTrue(permissions.contains("insurance:enrollment_manage"));
        assertTrue(permissions.contains("payroll:export"));

        // Tuyệt đối không có quyền Ca kíp hoặc nhân sự
        assertFalse(permissions.contains("schedule:assign"), "Kế toán không được có quyền schedule:assign (ca kíp)");
        assertFalse(permissions.contains("user:onboard"), "Kế toán không được có quyền user:onboard");
        assertFalse(permissions.contains("face:manage"), "Kế toán không được có quyền face:manage");
    }

    @Test
    @DisplayName("4. Tạo Chuyên viên phòng Nhân sự -> Tự động có quyền Ca kíp, không có quyền Lương")
    void testHrSpecialist_AutoReceivesHrAndSchedulePermissions_NoPayrollPermissions() {
        User hrSpecialist = User.builder()
                .id(103L)
                .fullName("Phạm Minh Hương (Chuyên viên Nhân sự)")
                .email("hr.specialist@congty.com")
                .jobTitleEntity(specialistTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        Set<String> permissions = engine.derivePermissions(hrSpecialist, specialistTitle, hrDept);

        // 100% Base Permissions
        assertTrue(permissions.contains("attendance:checkin"));
        assertTrue(permissions.contains("leave:submit_own"));
        assertTrue(permissions.contains("payroll:read_own"));

        // Tự động có quyền chuyên môn Nhân sự & Ca kíp (HR Domain)
        assertTrue(permissions.contains("schedule:assign"), "HR tự động có quyền schedule:assign");
        assertTrue(permissions.contains("user:onboard"), "HR tự động có quyền user:onboard");
        assertTrue(permissions.contains("face:manage"), "HR tự động có quyền face:manage");
        assertTrue(permissions.contains("attendance:export"), "HR tự động có quyền attendance:export");

        // Tuyệt đối không có quyền Tính lương / Lập lệnh chi
        assertFalse(permissions.contains("payroll:calculate"), "HR không được có quyền payroll:calculate");
        assertFalse(permissions.contains("payroll:verify"), "HR không được có quyền payroll:verify");
        assertFalse(permissions.contains("disbursement:create"), "HR không được có quyền disbursement:create");
    }

    @Test
    @DisplayName("4b. Chuyên viên phòng Kỹ thuật & Kinh doanh bị khóa cả quyền Lương và Nhân sự")
    void testTechAndBusinessSpecialists_LockedFromPayrollAndHrPermissions() {
        User techSpecialist = User.builder()
                .id(104L)
                .fullName("Vũ Hoàng Nam (Kỹ thuật)")
                .email("tech@congty.com")
                .jobTitleEntity(specialistTitle)
                .departmentEntity(techDept)
                .branch(hqBranch)
                .build();

        Set<String> techPermissions = engine.derivePermissions(techSpecialist, specialistTitle, techDept);
        assertTrue(techPermissions.contains("org:device_location_manage"));
        assertTrue(techPermissions.contains("system:config"));
        assertFalse(techPermissions.contains("payroll:calculate"));
        assertFalse(techPermissions.contains("schedule:assign"));
        assertFalse(techPermissions.contains("user:onboard"));

        User salesSpecialist = User.builder()
                .id(105L)
                .fullName("Đỗ Minh Đức (Kinh doanh)")
                .email("sales@congty.com")
                .jobTitleEntity(specialistTitle)
                .departmentEntity(salesDept)
                .branch(hqBranch)
                .build();

        Set<String> salesPermissions = engine.derivePermissions(salesSpecialist, specialistTitle, salesDept);
        assertTrue(salesPermissions.contains("report:department"));
        assertTrue(salesPermissions.contains("report:export"));
        assertFalse(salesPermissions.contains("payroll:calculate"));
        assertFalse(salesPermissions.contains("schedule:assign"));
        assertFalse(salesPermissions.contains("user:onboard"));
    }

    @Test
    @DisplayName("5. Chặn duyệt ngang hàng: Trưởng phòng A không duyệt được Trưởng phòng B; Nhân viên không duyệt được Chuyên viên")
    void testStrictLevelGatekeeper_BlocksPeerAndReverseApprovals() {
        Department deptA = hrDept;
        Department deptB = accDept;

        User managerA = User.builder()
                .id(201L)
                .fullName("Trưởng phòng A")
                .email("manager.a@congty.com")
                .jobTitleEntity(deptHeadTitle)
                .departmentEntity(deptA)
                .branch(hqBranch)
                .build();

        User managerB = User.builder()
                .id(202L)
                .fullName("Trưởng phòng B")
                .email("manager.b@congty.com")
                .jobTitleEntity(deptHeadTitle)
                .departmentEntity(deptB)
                .branch(hqBranch)
                .build();

        User staff = User.builder()
                .id(203L)
                .fullName("Nhân viên")
                .email("staff@congty.com")
                .jobTitleEntity(staffTitle)
                .departmentEntity(deptA)
                .branch(hqBranch)
                .build();

        User specialist = User.builder()
                .id(204L)
                .fullName("Chuyên viên")
                .email("specialist@congty.com")
                .jobTitleEntity(specialistTitle)
                .departmentEntity(deptA)
                .branch(hqBranch)
                .build();

        // 5.1. Trưởng phòng A duyệt Trưởng phòng B -> BỊ CHẶN 403 (Cấm duyệt ngang hàng)
        assertFalse(engine.canApprove(managerA, managerB));
        AppException ex1 = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(managerA, managerB));
        assertEquals(ErrorCode.FORBIDDEN, ex1.getErrorCode());
        assertTrue(ex1.getMessage().contains("Cấm duyệt ngang hàng"));

        // 5.2. Nhân viên duyệt Chuyên viên -> BỊ CHẶN 403 (Cấm duyệt ngược cấp)
        assertFalse(engine.canApprove(staff, specialist));
        AppException ex2 = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(staff, specialist));
        assertEquals(ErrorCode.FORBIDDEN, ex2.getErrorCode());
        assertTrue(ex2.getMessage().contains("Cấm duyệt ngược cấp"));

        // 5.3. Nhân viên duyệt Nhân viên khác -> BỊ CHẶN 403 (Cấm duyệt ngang hàng)
        User staff2 = User.builder()
                .id(205L)
                .fullName("Nhân viên 2")
                .email("staff2@congty.com")
                .jobTitleEntity(staffTitle)
                .departmentEntity(deptA)
                .branch(hqBranch)
                .build();
        assertFalse(engine.canApprove(staff, staff2));
        AppException ex3 = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(staff, staff2));
        assertEquals(ErrorCode.FORBIDDEN, ex3.getErrorCode());
        assertTrue(ex3.getMessage().contains("Cấm duyệt ngang hàng"));
    }

    @Test
    @DisplayName("6. Cấp trên hợp lệ duyệt cấp dưới trong phạm vi quản lý (Scope)")
    void testSuperiorCanApproveSubordinateWithinScope() {
        User manager = User.builder()
                .id(301L)
                .fullName("Trưởng phòng Nhân sự")
                .jobTitleEntity(deptHeadTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        User staffSameDept = User.builder()
                .id(302L)
                .fullName("Nhân viên Nhân sự")
                .jobTitleEntity(staffTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        User staffOtherDept = User.builder()
                .id(303L)
                .fullName("Nhân viên Kế toán")
                .jobTitleEntity(staffTitle)
                .departmentEntity(accDept)
                .branch(hqBranch)
                .build();

        // Trưởng phòng duyệt nhân viên cùng phòng ban -> HỢP LỆ
        assertTrue(engine.canApprove(manager, staffSameDept));
        assertDoesNotThrow(() -> engine.validateApprovalHierarchy(manager, staffSameDept));

        // Trưởng phòng duyệt nhân viên khác phòng ban -> BỊ CHẶN SCOPE (403)
        assertFalse(engine.canApprove(manager, staffOtherDept));
        AppException ex = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(manager, staffOtherDept));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("ngoài phòng ban"));
    }

    @Test
    @DisplayName("7. Giám đốc Chi nhánh duyệt Trưởng phòng cùng chi nhánh -> Hợp lệ; Khác chi nhánh -> Chặn Scope")
    void testBranchDirectorApprovalScope() {
        User branchDirector = User.builder()
                .id(401L)
                .fullName("Giám đốc Chi nhánh Hà Nội")
                .jobTitleEntity(directorTitle)
                .departmentEntity(null)
                .branch(hnBranch)
                .build();

        User deptHeadSameBranch = User.builder()
                .id(402L)
                .fullName("Trưởng phòng thuộc Chi nhánh Hà Nội")
                .jobTitleEntity(deptHeadTitle)
                .departmentEntity(diffBranchDept) // Thuộc hnBranch
                .branch(hnBranch)
                .build();

        User deptHeadOtherBranch = User.builder()
                .id(403L)
                .fullName("Trưởng phòng Trụ sở chính")
                .jobTitleEntity(deptHeadTitle)
                .departmentEntity(hrDept) // Thuộc hqBranch
                .branch(hqBranch)
                .build();

        // Cùng chi nhánh -> Hợp lệ
        assertTrue(engine.canApprove(branchDirector, deptHeadSameBranch));

        // Khác chi nhánh -> Bị chặn
        assertFalse(engine.canApprove(branchDirector, deptHeadOtherBranch));
        AppException ex = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(branchDirector, deptHeadOtherBranch));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("ngoài chi nhánh"));
    }

    @Test
    @DisplayName("8. Tổng Giám đốc (CEO) có thể duyệt mọi cấp dưới trên toàn công ty")
    void testCeoCanApproveAllSubordinatesAcrossCompany() {
        User ceo = User.builder()
                .id(501L)
                .fullName("Tổng Giám đốc")
                .jobTitleEntity(ceoTitle)
                .branch(hqBranch)
                .build();

        User director = User.builder()
                .id(502L)
                .fullName("Giám đốc Chi nhánh")
                .jobTitleEntity(directorTitle)
                .branch(hnBranch)
                .build();

        User staff = User.builder()
                .id(503L)
                .fullName("Nhân viên")
                .jobTitleEntity(staffTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        assertTrue(engine.canApprove(ceo, director));
        assertTrue(engine.canApprove(ceo, staff));
    }

    @Test
    @DisplayName("9. Cấm tự phê duyệt chính mình (Self-Approval Gatekeeper)")
    void testSelfApprovalIsForbidden() {
        User manager = User.builder()
                .id(601L)
                .fullName("Trưởng phòng")
                .jobTitleEntity(deptHeadTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        assertFalse(engine.canApprove(manager, manager));
        AppException ex = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(manager, manager));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("tự phê duyệt"));
    }

    @Test
    @DisplayName("10. Ràng buộc tổ chức: Trưởng phòng/CV/NV thiếu phòng ban -> Ném lỗi VALIDATION_FAILED")
    void testNonDirectorWithoutDepartment_ThrowsValidationFailed() {
        User staffWithoutDept = User.builder()
                .id(701L)
                .fullName("Nhân viên không phòng ban")
                .jobTitleEntity(staffTitle)
                .departmentEntity(null)
                .branch(hqBranch)
                .build();

        AppException ex = assertThrows(AppException.class, () ->
                engine.derivePermissions(staffWithoutDept, staffTitle, null));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("bắt buộc phải thuộc một phòng ban"));
    }

    @Test
    @DisplayName("11. Ràng buộc tổ chức: Phòng ban không khớp chi nhánh với nhân viên -> Ném lỗi VALIDATION_FAILED")
    void testDepartmentBranchMismatch_ThrowsValidationFailed() {
        User staff = User.builder()
                .id(801L)
                .fullName("Nhân viên Chi nhánh Hà Nội nhưng gán phòng ban Trụ sở chính")
                .jobTitleEntity(staffTitle)
                .departmentEntity(hrDept) // hrDept thuộc hqBranch
                .branch(hnBranch) // Nhân viên thuộc hnBranch
                .build();

        AppException ex = assertThrows(AppException.class, () ->
                engine.derivePermissions(staff, staffTitle, hrDept));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("không thuộc chi nhánh"));
    }

    @Test
    @DisplayName("12. Chuyên viên (Rank 2) tuyệt đối không có thẩm quyền duyệt Nhân viên (Rank 1) dù cấp bậc danh nghĩa cao hơn")
    void testSpecialistCannotApproveStaff_NoApprovalAuthority() {
        User specialist = User.builder()
                .id(901L)
                .fullName("Chuyên viên Nhân sự")
                .jobTitleEntity(specialistTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        User staff = User.builder()
                .id(902L)
                .fullName("Nhân viên Nhân sự")
                .jobTitleEntity(staffTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        // canApprove phải trả về false
        assertFalse(engine.canApprove(specialist, staff), "Chuyên viên không được phép duyệt Nhân viên!");

        // validateApprovalHierarchy phải ném 403 Forbidden
        AppException ex = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(specialist, staff));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("không có thẩm quyền phê duyệt đơn từ"));
    }

    @Test
    @DisplayName("13. Chuyên viên duyệt Chuyên viên khác -> BỊ CHẶN 403 (Cấm duyệt ngang hàng)")
    void testSpecialistCannotApproveSpecialist_PeerBlocked() {
        User specialist1 = User.builder()
                .id(903L)
                .fullName("Chuyên viên 1")
                .jobTitleEntity(specialistTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        User specialist2 = User.builder()
                .id(904L)
                .fullName("Chuyên viên 2")
                .jobTitleEntity(specialistTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        assertFalse(engine.canApprove(specialist1, specialist2));
        AppException ex = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(specialist1, specialist2));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("Cấm duyệt ngang hàng"));
    }

    @Test
    @DisplayName("14. Phân giải thứ bậc phê duyệt tự động fallback khi jobTitleEntity = null")
    void testApprovalLevelFallback_WhenJobTitleEntityIsNull() {
        User managerWithTextRole = User.builder()
                .id(905L)
                .fullName("Trưởng phòng Text Role")
                .jobTitleEntity(null) // Entity null
                .role(UserRole.MANAGER.value()) // ROLE_MANAGER
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        User staff = User.builder()
                .id(906L)
                .fullName("Nhân viên Text Role")
                .jobTitleEntity(null)
                .role(UserRole.STAFF.value())
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        assertEquals(3, engine.resolveApprovalLevel(managerWithTextRole));
        assertEquals(1, engine.resolveApprovalLevel(staff));
        assertTrue(engine.canApprove(managerWithTextRole, staff));
        assertDoesNotThrow(() -> engine.validateApprovalHierarchy(managerWithTextRole, staff));
    }

    @Test
    @DisplayName("15. Scope Gatekeeper an toàn trước giá trị phòng ban / chi nhánh null")
    void testScopeGatekeeper_NullSafety() {
        User managerWithoutDept = User.builder()
                .id(907L)
                .fullName("Trưởng phòng không phòng ban")
                .jobTitleEntity(deptHeadTitle)
                .departmentEntity(null) // Không có phòng ban
                .branch(hqBranch)
                .build();

        User staffWithDept = User.builder()
                .id(908L)
                .fullName("Nhân viên có phòng ban")
                .jobTitleEntity(staffTitle)
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .build();

        assertFalse(engine.canApprove(managerWithoutDept, staffWithDept));
        AppException ex1 = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(managerWithoutDept, staffWithDept));
        assertEquals(ErrorCode.FORBIDDEN, ex1.getErrorCode());
        assertTrue(ex1.getMessage().contains("ngoài phòng ban"));

        User directorWithoutBranch = User.builder()
                .id(909L)
                .fullName("Giám đốc không chi nhánh")
                .jobTitleEntity(directorTitle)
                .branch(null) // Chi nhánh null
                .build();

        assertFalse(engine.canApprove(directorWithoutBranch, staffWithDept));
        AppException ex2 = assertThrows(AppException.class, () ->
                engine.validateApprovalHierarchy(directorWithoutBranch, staffWithDept));
        assertEquals(ErrorCode.FORBIDDEN, ex2.getErrorCode());
        assertTrue(ex2.getMessage().contains("ngoài chi nhánh"));
    }

    private static final Set<String> SELF_SERVICE_CROSS_DOMAIN = Set.of(
            "payroll:read_own", "compensation:read_own", "insurance:read_own",
            "salary-advance:read_own", "salary-advance:submit_own",
            "leave:read_own", "leave:submit_own", "attendance:read_own",
            "schedule:read_own", "user:read_own", "user:update_bank_own", "policy:read");

    @Test
    @DisplayName("17. Nhân viên phòng Kỹ thuật xem được quyền lợi cá nhân ở mọi miền nhưng không có quyền quản lý miền khác")
    void testTechStaff_HasCrossDomainSelfService_NoForeignDomainManagement() {
        User techStaff = User.builder().id(1001L).fullName("Nhân viên Kỹ thuật")
                .jobTitleEntity(staffTitle).departmentEntity(techDept).branch(hqBranch).build();

        Set<String> permissions = engine.derivePermissions(techStaff, staffTitle, techDept);

        assertTrue(permissions.containsAll(SELF_SERVICE_CROSS_DOMAIN), "Thiếu quyền lợi cá nhân xuyên miền");
        assertFalse(permissions.contains("payroll:read_all"), "Không được xem lương người khác");
        assertFalse(permissions.contains("payroll:calculate"), "Không được tính lương");
        assertFalse(permissions.contains("insurance:enrollment_manage"), "Không được quản lý bảo hiểm");
        assertFalse(permissions.contains("salary-advance:read"), "Không được xem tạm ứng người khác");
    }

    @Test
    @DisplayName("18. Nhân viên & Chuyên viên chỉ xem lịch ca của mình; Trưởng phòng trở lên xem được lịch ca phòng")
    void testScheduleRead_OnlyDeptHeadAndAbove() {
        User staff = User.builder().id(1101L).jobTitleEntity(staffTitle).departmentEntity(salesDept).branch(hqBranch).build();
        User specialist = User.builder().id(1102L).jobTitleEntity(specialistTitle).departmentEntity(hrDept).branch(hqBranch).build();
        User deptHead = User.builder().id(1103L).jobTitleEntity(deptHeadTitle).departmentEntity(salesDept).branch(hqBranch).build();
        User director = User.builder().id(1104L).jobTitleEntity(directorTitle).branch(hqBranch).build();
        User ceo = User.builder().id(1105L).jobTitleEntity(ceoTitle).branch(hqBranch).build();

        Set<String> staffPerms = engine.derivePermissions(staff, staffTitle, salesDept);
        Set<String> specialistPerms = engine.derivePermissions(specialist, specialistTitle, hrDept);
        assertTrue(staffPerms.contains("schedule:read_own"));
        assertFalse(staffPerms.contains("schedule:read"), "Nhân viên không được xem lịch ca phòng");
        assertTrue(specialistPerms.contains("schedule:read_own"));
        assertFalse(specialistPerms.contains("schedule:read"), "Chuyên viên (kể cả phòng Nhân sự) không được xem lịch ca phòng");

        assertTrue(engine.derivePermissions(deptHead, deptHeadTitle, salesDept).contains("schedule:read"));
        assertTrue(engine.derivePermissions(director, directorTitle, null).contains("schedule:read"));
        assertTrue(engine.derivePermissions(ceo, ceoTitle, null).contains("schedule:read"));

        assertFalse(engine.canViewDepartmentSchedule(staff));
        assertFalse(engine.canViewDepartmentSchedule(specialist));
        assertTrue(engine.canViewDepartmentSchedule(deptHead));
        assertTrue(engine.canViewDepartmentSchedule(director));
        assertTrue(engine.canViewDepartmentSchedule(ceo));
    }

    @Test
    @DisplayName("19. Tách 2 lớp quyền: tự phục vụ xuyên miền và quản lý/chuyên môn theo miền")
    void testLayeredPermissions_SplitSelfServiceAndDomain() {
        User accountant = User.builder().id(1201L).jobTitleEntity(specialistTitle).departmentEntity(accDept).branch(hqBranch).build();

        OrganizationPermissionMappingEngine.LayeredPermissions layered =
                engine.deriveLayeredPermissions(accountant, specialistTitle, accDept);

        assertTrue(layered.selfServicePermissions().containsAll(SELF_SERVICE_CROSS_DOMAIN));
        assertTrue(layered.domainPermissions().contains("payroll:calculate"));
        assertFalse(layered.domainPermissions().contains("payroll:read_own"));
        assertFalse(layered.managementPermissions().contains("schedule:read"));
        assertTrue(layered.effectivePermissions().containsAll(layered.selfServicePermissions()));
    }
}
