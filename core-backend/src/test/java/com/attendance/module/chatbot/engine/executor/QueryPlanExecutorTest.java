package com.attendance.module.chatbot.engine.executor;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.evaluator.ConditionTreeEvaluator;
import com.attendance.module.chatbot.engine.subject.*;
import com.attendance.module.chatbot.engine.relation.*;
import com.attendance.module.chatbot.engine.temporal.*;
import com.attendance.module.chatbot.engine.logic.*;
import com.attendance.module.chatbot.engine.ast.*;
import com.attendance.module.chatbot.engine.security.*;
import com.attendance.module.chatbot.engine.relation.SubjectPipelineResolver;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

class QueryPlanExecutorTest {

    private SemanticConditionCompiler compiler;
    private SubjectPipelineResolver resolver;
    private ConditionTreeEvaluator evaluator;
    private AttributeDataProvider dataProvider;
    private UserRepository userRepository;
    private DataScopeService dataScopeService;
    private QueryPlanExecutor executor;

    private User currentUser;
    private User targetOther;
    private Department dept;

    private BranchRepository branchRepository;
    private DepartmentRepository departmentRepository;
    private EntitySchemaRegistry entitySchemaRegistry;
    private ConversationEntityMemory memory;
    private Branch tscBranch;

    @BeforeEach
    void setUp() {
        compiler = Mockito.mock(SemanticConditionCompiler.class);
        resolver = Mockito.mock(SubjectPipelineResolver.class);
        evaluator = Mockito.mock(ConditionTreeEvaluator.class);
        dataProvider = Mockito.mock(AttributeDataProvider.class);
        userRepository = Mockito.mock(UserRepository.class);
        dataScopeService = Mockito.mock(DataScopeService.class);
        branchRepository = Mockito.mock(BranchRepository.class);
        departmentRepository = Mockito.mock(DepartmentRepository.class);

        dept = Department.builder().id(10L).departmentName("Phòng Kế Toán").build();

        Department techDept = Department.builder()
                .id(200L)
                .departmentCode("TECH")
                .departmentName("Phòng Kỹ thuật")
                .description("Phụ trách phát triển phần mềm và hạ tầng hệ thống")
                .domain("TECH")
                .build();
        when(departmentRepository.findById(200L)).thenReturn(Optional.of(techDept));
        when(departmentRepository.findAll()).thenReturn(List.of(techDept, dept));

        currentUser = User.builder()
                .id(1L)
                .fullName("Trần Nhân Viên")
                .email("nhanvien@congty.com")
                .departmentEntity(dept)
                .build();

        targetOther = User.builder()
                .id(99L)
                .fullName("Lê Đồng Nghiệp")
                .email("dongnghiep@congty.com")
                .departmentEntity(dept)
                .build();

        tscBranch = Branch.builder()
                .id(100L)
                .branchCode("TSC")
                .branchName("Trụ sở chính")
                .address("Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội")
                .radiusMeters(150.0)
                .isHeadquarters(true)
                .build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(userRepository.findById(99L)).thenReturn(Optional.of(targetOther));
        when(resolver.getBranchRepository()).thenReturn(branchRepository);
        when(branchRepository.findById(100L)).thenReturn(Optional.of(tscBranch));
        when(branchRepository.findAll()).thenReturn(List.of(tscBranch));

        entitySchemaRegistry = new EntitySchemaRegistry(branchRepository, departmentRepository, userRepository, dataScopeService);
        entitySchemaRegistry.init();

        memory = new ConversationEntityMemory();

        executor = new QueryPlanExecutor(
                compiler,
                resolver,
                evaluator,
                dataProvider,
                userRepository,
                dataScopeService,
                memory,
                entitySchemaRegistry
        );
    }

    @Test
    @DisplayName("TWO-TIER VISIBILITY & RULE 9: Chặn thông tin bảo mật của người khác, giữ danh bạ công khai, KHÔNG hiện mã NV")
    void shouldRenderTwoTierVisibilityWithoutUserCode() {
        // Hỏi về đồng nghiệp 99L
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Lương của anh Lê Đồng Nghiệp là bao nhiêu?",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "Lê Đồng Nghiệp"), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.BASE_SALARY, QueryOp.ASK, null, null))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(),
                        Set.of(),
                        Set.of(99L),
                        "Đồng nghiệp"
                ));

        when(evaluator.evaluate(any(), eq(Set.of(99L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(99L), Set.of(), java.util.Map.of()));

        // currentUser KHÔNG có quyền xem lương của 99L
        when(dataScopeService.canAccessUser(eq(99L), any())).thenReturn(false);

        var result = executor.execute(plan, currentUser);

        String answer = result.renderedAnswer();
        assertNotNull(answer);

        // 1. Phải có thông báo từ chối quyền truy cập dữ liệu riêng tư
        assertTrue(answer.contains("không có quyền truy cập dữ liệu riêng tư"));

        // 2. Vẫn hiển thị thông tin danh bạ công vụ công khai (PUBLIC)
        assertTrue(answer.contains("Lê Đồng Nghiệp"));
        assertTrue(answer.contains("dongnghiep@congty.com"));
        assertTrue(answer.contains("Phòng Kế Toán"));

        // 3. RULE 9: TUYỆT ĐỐI KHÔNG HIỂN THỊ MÃ ID / USER CODE CẠNH TÊN
        assertFalse(answer.contains("99L"));
        assertFalse(answer.contains("(99)"));
        assertFalse(answer.contains("Mã NV"));
    }

    @Test
    @DisplayName("SELF DETAIL: Xem thông tin của chính mình hiển thị đầy đủ chi tiết")
    void shouldRenderFullDetailForSelf() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Hôm nay tôi đã chấm công chưa?",
                SubjectPipeline.self(),
                null,
                List.of(new ProjectionClause(AttributeKey.TODAY_CHECKIN_STATUS, QueryOp.ASK, null, null))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(),
                        Set.of(),
                        Set.of(1L),
                        "Bản thân"
                ));

        when(evaluator.evaluate(any(), eq(Set.of(1L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(1L), Set.of(), java.util.Map.of()));

        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any()))
                .thenReturn(com.attendance.enums.AttendanceStatus.ON_TIME);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.CHECKIN_TIME), any()))
                .thenReturn("08:15:00");
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.CHECKOUT_TIME), any()))
                .thenReturn("Chưa check-out");
        when(dataProvider.formatAttendanceStatus(any())).thenReturn("Đúng giờ");

        var result = executor.execute(plan, currentUser);

        String answer = result.renderedAnswer();
        assertTrue(answer.contains("Trần Nhân Viên"));
        assertTrue(answer.contains("08:15:00"));
        assertTrue(answer.contains("Đúng giờ"));
    }

    @Test
    @DisplayName("MULTI-PROJECTION PARTIAL RBAC: Có quyền xem BASE_SALARY nhưng bị chặn TODAY_CHECKIN_STATUS của đồng nghiệp")
    void shouldRenderAllowedProjectionAndBlockUnauthorizedProjectionWithPublicInfo() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Cho tôi xem mức lương cơ bản và trạng thái chấm công hôm nay của Lê Đồng Nghiệp",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "Lê Đồng Nghiệp"), List.of()),
                null,
                List.of(
                        new ProjectionClause(AttributeKey.BASE_SALARY, QueryOp.ASK, null, null),
                        new ProjectionClause(AttributeKey.TODAY_CHECKIN_STATUS, QueryOp.ASK, null, null)
                )
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(),
                        Set.of(),
                        Set.of(99L),
                        "Đồng nghiệp"
                ));

        when(evaluator.evaluate(any(), eq(Set.of(99L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(99L), Set.of(), java.util.Map.of()));

        // Cấp quyền xem lương (BASE_SALARY), nhưng CHẶN quyền xem chấm công (TODAY_CHECKIN_STATUS)
        when(evaluator.isAuthorizedToAccess(eq(99L), eq(AttributeKey.BASE_SALARY), eq(currentUser))).thenReturn(true);
        when(evaluator.isAuthorizedToAccess(eq(99L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(currentUser))).thenReturn(false);
        when(dataScopeService.canAccessUser(eq(99L), eq("payroll:read"))).thenReturn(true);
        when(dataScopeService.canAccessUser(eq(99L), eq("attendance:read"))).thenReturn(false);

        when(dataProvider.getAttributeValue(eq(99L), eq(AttributeKey.BASE_SALARY), any()))
                .thenReturn(25_000_000.0);

        var result = executor.execute(plan, currentUser);
        String answer = result.renderedAnswer();

        assertNotNull(answer);
        // 1. Vế được phép (BASE_SALARY) phải hiển thị đầy đủ
        assertTrue(answer.contains("25.000.000 VNĐ"), "Phải trả về mức lương cơ bản khi có quyền payroll:read");
        // 2. Vế bị chặn (TODAY_CHECKIN_STATUS) phải thông báo từ chối quyền riêng tư
        assertTrue(answer.contains("không có quyền truy cập dữ liệu riêng tư"), "Phải chặn vế chấm công khi không có quyền attendance:read");
        // 3. Kèm thông tin danh bạ công vụ PUBLIC
        assertTrue(answer.contains("Lê Đồng Nghiệp"));
        assertTrue(answer.contains("dongnghiep@congty.com"));
        assertTrue(answer.contains("Phòng Kế Toán"));
        // 4. Rule 9: Không lộ mã ID
        assertFalse(answer.contains("99L") || answer.contains("(99)") || answer.contains("Mã NV"));
    }

    @Test
    @DisplayName("VERIFY CLAUSE: Đối chiếu claimedValue với giá trị thực tế từ dataProvider")
    void shouldVerifyClaimedValueAgainstActualValue() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Mức lương cơ bản của tôi là 30 triệu đúng không?",
                SubjectPipeline.self(),
                null,
                List.of(new ProjectionClause(AttributeKey.BASE_SALARY, QueryOp.VERIFY, 30_000_000.0, null))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(),
                        Set.of(),
                        Set.of(1L),
                        "Bản thân"
                ));

        when(evaluator.evaluate(any(), eq(Set.of(1L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(1L), Set.of(), java.util.Map.of()));
        when(evaluator.isAuthorizedToAccess(eq(1L), eq(AttributeKey.BASE_SALARY), eq(currentUser))).thenReturn(true);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.BASE_SALARY), any()))
                .thenReturn(20_000_000.0);

        var result = executor.execute(plan, currentUser);
        String answer = result.renderedAnswer();

        assertTrue(answer.contains("chưa chính xác"), "Phải báo thông tin chưa chính xác khi lệch số tiền");
        assertTrue(answer.contains("20.000.000 VNĐ"), "Phải nêu giá trị thực tế");
        assertTrue(answer.contains("30.000.000 VNĐ"), "Phải nêu giá trị người dùng khẳng định sai");
    }

    @Test
    @DisplayName("CONTEXT EXPIRED / EMPTY (STAGE 5): Hỏi đại từ ngữ cảnh khi bộ nhớ rỗng trả về thông báo hướng dẫn thân thiện")
    void shouldReturnFriendlyGuidanceWhenContextIsEmptyOrExpired() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Sáng nay người đó check-in lúc mấy giờ?",
                new SubjectPipeline(SeedSpec.contextUser(), List.of()),
                null,
                List.of(ProjectionClause.ask(AttributeKey.CHECKIN_TIME))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(),
                        Set.of(),
                        Set.of(),
                        "Đối tượng truy vấn"
                ));

        var result = executor.execute(plan, currentUser);
        assertTrue(result.candidateUserIds().isEmpty());
        assertTrue(result.matchingUserIds().isEmpty());
        assertTrue(result.renderedAnswer().contains("Hiện chưa có ngữ cảnh đối tượng hoặc phòng ban từ câu hỏi trước đó"));
    }

    @Test
    @DisplayName("EXTREMUM RANKING & RBAC PRE-FILTER & TIE-HANDLING (STAGE 5): Xếp hạng MAX loại trừ người ngoài quyền hạn, hỗ trợ đồng hạng và cập nhật Memory")
    void shouldExecuteMaxRankingWithRbacPreFilterTieHandlingAndMemoryUpdate() {
        User dev2 = User.builder()
                .id(100L)
                .fullName("Phạm Đồng Hạng")
                .email("pham@congty.com")
                .departmentEntity(dept)
                .build();
        User directorSecret = User.builder()
                .id(200L)
                .fullName("Vũ Giám Đốc")
                .email("vu@congty.com")
                .departmentEntity(dept)
                .build();
        when(userRepository.findById(100L)).thenReturn(Optional.of(dev2));
        when(userRepository.findById(200L)).thenReturn(Optional.of(directorSecret));

        // Ứng viên gồm: 1L (4 lần muộn), 99L (2 lần muộn), 100L (4 lần muộn - đồng hạng với 1L), 200L (10 lần muộn nhưng KHÔNG có quyền xem!)
        Set<Long> candidates = Set.of(1L, 99L, 100L, 200L);

        StructuredQueryPlan maxPlan = new StructuredQueryPlan(
                "Trong phòng Kế Toán tháng này ai đi muộn nhiều nhất?",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "Phòng Kế Toán"), List.of(RelationOp.MEMBERS)),
                null,
                List.of(ProjectionClause.max(AttributeKey.MONTHLY_LATE_COUNT, 1))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        maxPlan.subjectPipeline(),
                        Set.of(EntityRef.department(10L, "Phòng Kế Toán")),
                        Set.of(),
                        candidates,
                        "Phòng Kế Toán"
                ));

        when(evaluator.evaluate(any(), eq(candidates), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(candidates, Set.of(), java.util.Map.of()));

        // Cấp quyền xem 1L, 99L, 100L nhưng CHẶN quyền xem 200L
        when(evaluator.isAuthorizedToAccess(eq(1L), eq(AttributeKey.MONTHLY_LATE_COUNT), eq(currentUser))).thenReturn(true);
        when(evaluator.isAuthorizedToAccess(eq(99L), eq(AttributeKey.MONTHLY_LATE_COUNT), eq(currentUser))).thenReturn(true);
        when(evaluator.isAuthorizedToAccess(eq(100L), eq(AttributeKey.MONTHLY_LATE_COUNT), eq(currentUser))).thenReturn(true);
        when(evaluator.isAuthorizedToAccess(eq(200L), eq(AttributeKey.MONTHLY_LATE_COUNT), eq(currentUser))).thenReturn(false);
        when(dataScopeService.canAccessUser(eq(200L), any())).thenReturn(false);

        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.MONTHLY_LATE_COUNT), any())).thenReturn(4);
        when(dataProvider.getAttributeValue(eq(99L), eq(AttributeKey.MONTHLY_LATE_COUNT), any())).thenReturn(2);
        when(dataProvider.getAttributeValue(eq(100L), eq(AttributeKey.MONTHLY_LATE_COUNT), any())).thenReturn(4);
        when(dataProvider.getAttributeValue(eq(200L), eq(AttributeKey.MONTHLY_LATE_COUNT), any())).thenReturn(10);

        var result = executor.execute(maxPlan, currentUser);

        // 1. Kết quả winners chỉ gồm 1L và 100L (đồng hạng 4 lần), tuyệt đối KHÔNG lộ 200L (10 lần)
        assertEquals(Set.of(1L, 100L), result.matchingUserIds());
        assertTrue(result.unauthorizedUserIds().contains(200L));
        assertTrue(result.renderedAnswer().contains("Trần Nhân Viên"));
        assertTrue(result.renderedAnswer().contains("Phạm Đồng Hạng"));
        assertTrue(result.renderedAnswer().contains("4 lần"));
        assertFalse(result.renderedAnswer().contains("Vũ Giám Đốc"), "Cấm lộ tên người ngoài quyền hạn trong danh sách đạt cực trị");
        assertFalse(result.renderedAnswer().contains("10 lần"), "Cấm lộ số liệu của người ngoài quyền hạn");

        // 2. Kiểm tra ConversationEntityMemory đã cập nhật resolvedUsers = [1L, 100L] và resolvedDepartment = Phòng Kế Toán
        var snapOpt = executor.getConversationEntityMemory().getSnapshot(currentUser.getId());
        assertTrue(snapOpt.isPresent());
        assertEquals(2, snapOpt.get().resolvedUsers().size());
        assertNotNull(snapOpt.get().resolvedDepartment());
        assertEquals("Phòng Kế Toán", snapOpt.get().resolvedDepartment().displayName());
    }

    @Test
    @DisplayName("EXTREMUM ALL-ZERO LATE COUNT (STAGE 5): Khi tất cả có 0 lần đi muộn -> Trả lời không có ai vi phạm đi muộn")
    void shouldReturnNoViolationMessageWhenAllCandidatesHaveZeroLateCount() {
        StructuredQueryPlan maxPlan = new StructuredQueryPlan(
                "Trong phòng Kế Toán tháng này ai đi muộn nhiều nhất?",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "Phòng Kế Toán"), List.of(RelationOp.MEMBERS)),
                null,
                List.of(ProjectionClause.max(AttributeKey.MONTHLY_LATE_COUNT, 1))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        maxPlan.subjectPipeline(),
                        Set.of(EntityRef.department(10L, "Phòng Kế Toán")),
                        Set.of(),
                        Set.of(1L, 99L),
                        "Phòng Kế Toán"
                ));
        when(evaluator.evaluate(any(), eq(Set.of(1L, 99L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(1L, 99L), Set.of(), java.util.Map.of()));
        when(evaluator.isAuthorizedToAccess(any(), eq(AttributeKey.MONTHLY_LATE_COUNT), eq(currentUser))).thenReturn(true);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.MONTHLY_LATE_COUNT), any())).thenReturn(0);
        when(dataProvider.getAttributeValue(eq(99L), eq(AttributeKey.MONTHLY_LATE_COUNT), any())).thenReturn(0);

        var result = executor.execute(maxPlan, currentUser);
        assertTrue(result.matchingUserIds().isEmpty());
        assertTrue(result.renderedAnswer().contains("Không có nhân sự nào vi phạm đi muộn"));
    }

    @Test
    @DisplayName("TEMPORAL: Truy vấn ngày mai tôi checkin chưa -> Renders thông báo ngày mai chưa diễn ra thay vì danh bạ phù hợp")
    void shouldRenderFutureDateExplanationForSelfTomorrowCheckInQuery() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "ngày mai tôi checkin chưa",
                new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.CHECKIN_TIME, QueryOp.ASK, null, TimeWindow.tomorrow()))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(1L, "Nguyễn Văn Tôi")),
                        Set.of(),
                        Set.of(1L),
                        null
                ));
        when(evaluator.evaluate(any(), eq(Set.of(1L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(1L), Set.of(), java.util.Map.of()));
        when(evaluator.isAuthorizedToAccess(eq(1L), eq(AttributeKey.CHECKIN_TIME), eq(currentUser))).thenReturn(true);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.ASSIGNED_SHIFT), any())).thenReturn("Không có ca");

        var result = executor.execute(plan, currentUser);
        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("chưa diễn ra nên chưa có dữ liệu điểm danh"));
        assertFalse(result.renderedAnswer().contains("Tìm thấy 1 nhân sự phù hợp"));
    }

    @Test
    @DisplayName("LIST FALLBACK: Nếu plan có QueryOp.LIST nhưng chỉ có 1 ứng viên bản thân và không có cây lọc -> chuyển về renderSingleUserDetail")
    void shouldFallbackListToSingleUserDetailWhenCandidateIsSelf() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "ngày mai tôi checkin chưa",
                new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.CHECKIN_TIME, QueryOp.LIST, null, TimeWindow.tomorrow()))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(1L, "Nguyễn Văn Tôi")),
                        Set.of(),
                        Set.of(1L),
                        null
                ));
        when(evaluator.evaluate(any(), eq(Set.of(1L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(1L), Set.of(), java.util.Map.of()));
        when(evaluator.isAuthorizedToAccess(eq(1L), eq(AttributeKey.CHECKIN_TIME), eq(currentUser))).thenReturn(true);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.ASSIGNED_SHIFT), any())).thenReturn("Không có ca");

        var result = executor.execute(plan, currentUser);
        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("chưa diễn ra"));
        assertFalse(result.renderedAnswer().contains("Tìm thấy 1 nhân sự phù hợp"));
    }

    @Test
    @DisplayName("DECISION TREE: Hôm nay không có ca làm việc -> Giải thích không có ca và không cần check-in")
    void shouldExplainNoShiftAssignedWhenUserHasNoShiftToday() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "hôm nay tôi checkin chưa",
                new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.TODAY_CHECKIN_STATUS, QueryOp.ASK, null, TimeWindow.today()))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(1L, "Nguyễn Văn Tôi")),
                        Set.of(),
                        Set.of(1L),
                        null
                ));
        when(evaluator.evaluate(any(), eq(Set.of(1L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(1L), Set.of(), java.util.Map.of()));
        when(evaluator.isAuthorizedToAccess(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(currentUser))).thenReturn(true);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any())).thenReturn(null);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.CHECKIN_TIME), any())).thenReturn(null);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.CHECKOUT_TIME), any())).thenReturn(null);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.ASSIGNED_SHIFT), any())).thenReturn("Không có ca");
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.LEAVE_REQUESTS), any())).thenReturn(List.of());

        var result = executor.execute(plan, currentUser);
        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("không có ca làm việc được phân công trên hệ thống"),
                "Phải giải thích rõ không có ca làm việc: " + result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("không cần thực hiện check-in"),
                "Phải khẳng định không cần check-in: " + result.renderedAnswer());
    }

    @Test
    @DisplayName("DECISION TREE: Hôm nay đang nghỉ phép được duyệt -> Giải thích đang nghỉ phép và không cần check-in")
    void shouldExplainOnLeaveWhenUserIsOnApprovedLeaveToday() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "hôm nay tôi checkin chưa",
                new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.TODAY_CHECKIN_STATUS, QueryOp.ASK, null, TimeWindow.today()))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(1L, "Nguyễn Văn Tôi")),
                        Set.of(),
                        Set.of(1L),
                        null
                ));
        when(evaluator.evaluate(any(), eq(Set.of(1L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(1L), Set.of(), java.util.Map.of()));
        when(evaluator.isAuthorizedToAccess(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(currentUser))).thenReturn(true);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any())).thenReturn(null);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.CHECKIN_TIME), any())).thenReturn(null);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.CHECKOUT_TIME), any())).thenReturn(null);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.ASSIGNED_SHIFT), any())).thenReturn("Ca hành chính");

        com.attendance.module.leave.model.LeaveRequest approvedLeave = com.attendance.module.leave.model.LeaveRequest.builder()
                .status(com.attendance.enums.ApprovalStatus.APPROVED)
                .startDate(java.sql.Date.valueOf(java.time.LocalDate.now().minusDays(1)))
                .endDate(java.sql.Date.valueOf(java.time.LocalDate.now().plusDays(1)))
                .build();
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.LEAVE_REQUESTS), any())).thenReturn(List.of(approvedLeave));

        var result = executor.execute(plan, currentUser);
        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("đang trong lịch nghỉ phép đã được phê duyệt"),
                "Phải giải thích rõ đang nghỉ phép: " + result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("không cần thực hiện check-in"));
    }

    @Test
    @DisplayName("DECISION TREE: Có ca làm việc nhưng chưa check-in -> Nhắc nhở check-in kèm theo tên ca")
    void shouldRemindCheckInWithShiftNameWhenUserHasShiftAndNotCheckedIn() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "hôm nay tôi checkin chưa",
                new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.TODAY_CHECKIN_STATUS, QueryOp.ASK, null, TimeWindow.today()))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(1L, "Nguyễn Văn Tôi")),
                        Set.of(),
                        Set.of(1L),
                        null
                ));
        when(evaluator.evaluate(any(), eq(Set.of(1L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(1L), Set.of(), java.util.Map.of()));
        when(evaluator.isAuthorizedToAccess(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(currentUser))).thenReturn(true);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any())).thenReturn(null);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.CHECKIN_TIME), any())).thenReturn(null);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.CHECKOUT_TIME), any())).thenReturn(null);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.ASSIGNED_SHIFT), any())).thenReturn("Ca sáng");
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.LEAVE_REQUESTS), any())).thenReturn(List.of());

        var result = executor.execute(plan, currentUser);
        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("Ca sáng"), "Phải nhắc ca làm việc Ca sáng: " + result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("chưa chấm công"), "Phải nhắc nhở chưa chấm công: " + result.renderedAnswer());
    }

    @Test
    @DisplayName("BRANCH DIRECTORY: Tra cứu thông tin trụ sở TSC kết xuất qua EntitySchemaRegistry thay vì danh sách nhân viên")
    void shouldRenderBranchDirectoryUsingSchemaRegistryWithoutDumpingEmployeeList() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "cho tôi xin thông tin, địa chỉ của TSC",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_BRANCH, "TSC"), List.of()),
                null,
                List.of()
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.branch(100L, "Trụ sở chính")),
                        Set.of(EntityRef.branch(100L, "Trụ sở chính")),
                        Set.of(),
                        "Chi nhánh TSC"
                ));

        var result = executor.execute(plan, currentUser);
        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội"),
                "Phải chứa địa chỉ chuẩn từ DB: " + result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("Trụ sở chính"));

        // Kiểm tra memory đã ghi nhận Branch tiêu điểm
        var snapOpt = memory.getSnapshot(currentUser.getId());
        assertTrue(snapOpt.isPresent());
        assertNotNull(snapOpt.get().resolvedBranch());
        assertEquals(100L, snapOpt.get().resolvedBranch().id());
    }

    @Test
    @DisplayName("ELLIPTICAL FOLLOW-UP: Câu hỏi tỉnh lược 'địa chỉ đâu' tiếp tục ngữ cảnh Branch từ lượt trước")
    void shouldResolveEllipticalFollowUpUsingStoredBranchContext() {
        // Giả lập lượt 1 đã lưu Trụ sở chính vào memory
        memory.recordTurn(currentUser.getId(), List.of(), null, EntityRef.branch(100L, "Trụ sở chính"), List.of());

        // Lượt 2: Người dùng hỏi tiếp "địa chỉ đâu"
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "địa chỉ đâu",
                new SubjectPipeline(new SeedSpec(SeedType.CONTEXT_BRANCH, null), List.of()),
                null,
                List.of()
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.branch(100L, "Trụ sở chính")),
                        Set.of(EntityRef.branch(100L, "Trụ sở chính")),
                        Set.of(),
                        "Ngữ cảnh chi nhánh"
                ));

        var result = executor.execute(plan, currentUser);
        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội"),
                "Phải trả lời đúng địa chỉ của Branch từ ngữ cảnh trước đó: " + result.renderedAnswer());
    }

    @Test
    @DisplayName("LIVE TEST: QueryPlanExecutor thực thi câu 'hôm nay tôi chưa điểm danh phải không'")
    void testExecuteTodayAttendanceVerification() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "hôm nay tôi chưa điểm danh phải không",
                SubjectPipeline.self(),
                null,
                List.of(new ProjectionClause(AttributeKey.TODAY_CHECKIN_STATUS, QueryOp.VERIFY, null, TimeWindow.today()))
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(),
                        Set.of(),
                        Set.of(1L),
                        "Bản thân"
                ));

        when(evaluator.evaluate(any(), eq(Set.of(1L)), eq(currentUser)))
                .thenReturn(new ConditionTreeEvaluator.EvaluationResult(Set.of(1L), Set.of(), java.util.Map.of()));
        when(evaluator.isAuthorizedToAccess(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(currentUser))).thenReturn(true);
        when(dataProvider.getAttributeValue(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any()))
                .thenReturn(null);
        when(dataProvider.formatAttendanceStatus(null)).thenReturn("Chưa điểm danh");

        var result = executor.execute(plan, currentUser);
        System.out.println("\n========================================================");
        System.out.println("[LOG TEST LIVE - QUERY PLAN EXECUTOR RENDERED ANSWER]");
        System.out.println("Status: " + result.status());
        System.out.println("CandidateUserIds: " + result.candidateUserIds());
        System.out.println("RenderedAnswer:\n" + result.renderedAnswer());
        System.out.println("========================================================\n");

        assertNotNull(result.renderedAnswer());
    }

    @Test
    @DisplayName("LIVE TEST: QueryPlanExecutor thực thi câu ghép có 2 SUBJECT khác nhau")
    void testExecuteCompoundQueryWithTwoDifferentSubjects() {
        String query = "Trụ sở chính ở đâu và phòng Kỹ thuật phụ trách mảng gì";

        StructuredQueryPlan planHq = new StructuredQueryPlan(
                "Trụ sở chính ở đâu",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_BRANCH, "Trụ sở chính"), List.of()),
                null,
                List.of()
        );
        StructuredQueryPlan planTech = new StructuredQueryPlan(
                "phòng Kỹ thuật phụ trách mảng gì",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "Phòng Kỹ thuật"), List.of()),
                null,
                List.of()
        );

        when(compiler.compile(eq("Trụ sở chính ở đâu"), eq(currentUser))).thenReturn(planHq);
        when(compiler.compile(eq("phòng Kỹ thuật phụ trách mảng gì"), eq(currentUser))).thenReturn(planTech);

        var result = executor.execute(query, currentUser);

        System.out.println("\n========================================================");
        System.out.println("[LOG TEST LIVE - CÂU GHÉP CÓ 2 SUBJECT KHÁC NHAU]");
        System.out.println("Query câu ghép: '" + query + "'");
        System.out.println("Status: " + result.status());
        System.out.println("RenderedAnswer:\n" + result.renderedAnswer());
        System.out.println("========================================================\n");

        assertNotNull(result);
        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("Trụ sở chính"));
        assertTrue(result.renderedAnswer().contains("Phòng Kỹ thuật"));
    }

    @Test
    @DisplayName("LIVE TEST: Chuỗi hội thoại 3 lượt liên kết ngữ cảnh (Multi-Turn Connected Context)")
    void testConnectedContextFlow() {
        // Turn 1: Tra cứu Trụ sở chính
        String q1 = "Cho tôi xin thông tin của trụ sở chính";
        StructuredQueryPlan plan1 = new StructuredQueryPlan(
                q1,
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_BRANCH, "Trụ sở chính"), List.of()),
                null,
                List.of()
        );
        when(compiler.compile(eq(q1), eq(currentUser))).thenReturn(plan1);
        var res1 = executor.execute(q1, currentUser);

        // Turn 2: Câu hỏi tỉnh lược kế thừa context "địa chỉ đâu"
        String q2 = "địa chỉ đâu";
        StructuredQueryPlan plan2 = new StructuredQueryPlan(
                q2,
                new SubjectPipeline(new SeedSpec(SeedType.CONTEXT_BRANCH, null), List.of()),
                null,
                List.of()
        );
        when(compiler.compile(eq(q2), eq(currentUser))).thenReturn(plan2);
        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan2.subjectPipeline(),
                        Set.of(EntityRef.branch(100L, "Trụ sở chính")),
                        Set.of(EntityRef.branch(100L, "Trụ sở chính")),
                        Set.of(),
                        "Ngữ cảnh chi nhánh"
                ));
        var res2 = executor.execute(q2, currentUser);

        System.out.println("\n========================================================");
        System.out.println("[LOG TEST LIVE - MULTI-TURN CONNECTED CONTEXT FLOW]");
        System.out.println("--- LƯỢT 1: '" + q1 + "' ---");
        System.out.println("RenderedAnswer:\n" + res1.renderedAnswer());
        System.out.println("\n--- LƯỢT 2 (CÂU TỈNH LƯỢC KẾ THỪA CONTEXT): '" + q2 + "' ---");
        System.out.println("SeedType kế thừa: " + plan2.subjectPipeline().seed().type());
        System.out.println("RenderedAnswer:\n" + res2.renderedAnswer());
        System.out.println("========================================================\n");

        assertNotNull(res1.renderedAnswer());
        assertTrue(res1.renderedAnswer().contains("Trụ sở chính"));
        assertNotNull(res2.renderedAnswer());
        assertTrue(res2.renderedAnswer().contains("Keangnam"));
    }

    @Test
    @DisplayName("LIVE TEST: Câu ghép kết hợp Lịch sử hội thoại (1 vế Context cũ + 1 vế Entity mới)")
    void testCompoundQueryWithConversationHistory() {
        // Lượt 1: Đã lưu Trụ sở chính vào Context Memory
        memory.recordTurn(currentUser.getId(), List.of(), null, EntityRef.branch(100L, "Trụ sở chính"), List.of());

        // Lượt 2: Người dùng hỏi câu ghép: "Địa chỉ ở đâu và phòng Kỹ thuật phụ trách mảng gì"
        // Vế 1: "Địa chỉ ở đâu" -> Khuyết chủ ngữ, kế thừa CONTEXT_BRANCH
        // Vế 2: "phòng Kỹ thuật phụ trách mảng gì" -> Thực thể mới NAMED_DEPARTMENT
        String compoundQuery = "Địa chỉ ở đâu và phòng Kỹ thuật phụ trách mảng gì";

        StructuredQueryPlan planContext = new StructuredQueryPlan(
                "Địa chỉ ở đâu",
                new SubjectPipeline(new SeedSpec(SeedType.CONTEXT_BRANCH, null), List.of()),
                null,
                List.of()
        );
        StructuredQueryPlan planDept = new StructuredQueryPlan(
                "phòng Kỹ thuật phụ trách mảng gì",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "Phòng Kỹ thuật"), List.of()),
                null,
                List.of()
        );

        when(compiler.compile(eq("Địa chỉ ở đâu"), eq(currentUser))).thenReturn(planContext);
        when(compiler.compile(eq("phòng Kỹ thuật phụ trách mảng gì"), eq(currentUser))).thenReturn(planDept);

        when(resolver.resolve(eq(planContext.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        planContext.subjectPipeline(),
                        Set.of(EntityRef.branch(100L, "Trụ sở chính")),
                        Set.of(EntityRef.branch(100L, "Trụ sở chính")),
                        Set.of(),
                        "Ngữ cảnh chi nhánh"
                ));

        var result = executor.execute(compoundQuery, currentUser);

        System.out.println("\n========================================================");
        System.out.println("[LOG TEST LIVE - CÂU GHÉP KẾT HỢP LỊCH SỬ HỘI THOẠI]");
        System.out.println("Query câu ghép: '" + compoundQuery + "'");
        System.out.println("Vế 1 kế thừa context: CONTEXT_BRANCH -> Trụ sở chính");
        System.out.println("Vế 2 thực thể mới: NAMED_DEPARTMENT -> Phòng Kỹ thuật");
        System.out.println("Kết quả trả về kết hợp:\n" + result.renderedAnswer());
        System.out.println("========================================================\n");

        assertNotNull(result);
        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("Tầng 10, Tòa nhà Keangnam"));
        assertTrue(result.renderedAnswer().contains("Phòng Kỹ thuật"));
    }

    @Test
    @DisplayName("LIVE TEST: Phòng Kỹ thuật thuộc Chi nhánh TP.HCM chứ không thuộc Trụ sở chính")
    void testDepartmentBelongsToDifferentBranchThanHq() {
        Branch hcmBranch = Branch.builder().id(200L).branchName("Chi nhánh TP.HCM").branchCode("HCM_BR").build();
        Department techHcm = Department.builder()
                .id(200L)
                .departmentCode("TECH")
                .departmentName("Phòng Kỹ thuật")
                .description("Phụ trách phát triển phần mềm và hạ tầng hệ thống")
                .branch(hcmBranch) // Thuộc TP.HCM, không thuộc Trụ sở chính
                .build();

        when(departmentRepository.findById(200L)).thenReturn(Optional.of(techHcm));

        String query = "Trụ sở chính ở đâu và phòng Kỹ thuật phụ trách mảng gì";

        StructuredQueryPlan planHq = new StructuredQueryPlan(
                "Trụ sở chính ở đâu",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_BRANCH, "Trụ sở chính"), List.of()),
                null,
                List.of()
        );
        StructuredQueryPlan planDept = new StructuredQueryPlan(
                "phòng Kỹ thuật phụ trách mảng gì",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "Phòng Kỹ thuật"), List.of()),
                null,
                List.of()
        );

        when(compiler.compile(eq("Trụ sở chính ở đâu"), eq(currentUser))).thenReturn(planHq);
        when(compiler.compile(eq("phòng Kỹ thuật phụ trách mảng gì"), eq(currentUser))).thenReturn(planDept);

        var result = executor.execute(query, currentUser);

        System.out.println("\n========================================================");
        System.out.println("[LOG TEST LIVE - PHÒNG BAN THUỘC CHI NHÁNH KHÁC]");
        System.out.println("Query câu ghép: '" + query + "'");
        System.out.println("Kết quả trả về:\n" + result.renderedAnswer());
        System.out.println("========================================================\n");

        assertNotNull(result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("Trụ sở chính"));
        assertTrue(result.renderedAnswer().contains("Chi nhánh TP.HCM"), "Phải nêu rõ phòng Kỹ thuật thuộc Chi nhánh TP.HCM");
    }

    @Test
    @DisplayName("Short-Circuit: QueryPlanExecutor lập tức ngắt mạch khi nhân viên hỏi checkin/muộn mà không có ca làm")
    void shouldShortCircuitWhenUserAsksAboutCheckInOrLateWithoutShift() {
        // Mock getAttributeValueWithPreconditions trả về Short-Circuit
        when(dataProvider.getAttributeValueWithPreconditions(eq(currentUser.getId()), eq(AttributeKey.CHECKIN_STATUS), any()))
                .thenReturn(com.attendance.module.chatbot.engine.evaluator.graph.DomainCapabilityGraph.PreconditionEvaluationResult.halt(
                        "Hôm nay bạn không có lịch phân ca làm việc (ngày nghỉ theo lịch). Do đó, việc bạn đến công ty không bị tính là đi làm hay phát sinh lỗi đi muộn.",
                        Collections.emptyMap()
                ));

        String query = "tôi checkin lúc 8h06 có muộn không";
        var result = executor.execute(query, currentUser);

        assertNotNull(result);
        assertEquals(QueryPlanExecutor.ResolutionStatus.ANSWER, result.status());
        assertTrue(result.renderedAnswer().contains("không có lịch phân ca làm việc"), "Phải trả về đúng câu trả lời ngắt mạch sớm");
        assertNull(result.plan(), "Plan phải là null vì đã ngắt mạch trước khi compile");
        // Đảm bảo compiler hoàn toàn KHÔNG bị gọi
        Mockito.verify(compiler, Mockito.never()).compile(any(), any());
    }

    @Test
    @DisplayName("Precondition Normal: QueryPlanExecutor tiếp tục luồng bình thường khi nhân viên có ca")
    void shouldProceedNormallyWhenUserHasShift() {
        when(dataProvider.getAttributeValueWithPreconditions(eq(currentUser.getId()), eq(AttributeKey.CHECKIN_STATUS), any()))
                .thenReturn(com.attendance.module.chatbot.engine.evaluator.graph.DomainCapabilityGraph.PreconditionEvaluationResult.pass(
                        com.attendance.enums.AttendanceStatus.ON_TIME,
                        Collections.emptyMap()
                ));

        StructuredQueryPlan plan = new StructuredQueryPlan(
                "tôi hôm nay đã checkin chưa",
                new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.CHECKIN_STATUS, null, null, TimeWindow.today(), 0))
        );
        when(compiler.compile(eq("tôi hôm nay đã checkin chưa"), eq(currentUser))).thenReturn(plan);
        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(),
                        Set.of(),
                        Set.of(),
                        "Bản thân"
                ));
        when(dataProvider.getAttributeValue(eq(currentUser.getId()), eq(AttributeKey.CHECKIN_STATUS), any()))
                .thenReturn(com.attendance.enums.AttendanceStatus.ON_TIME);

        var result = executor.execute("tôi hôm nay đã checkin chưa", currentUser);

        assertNotNull(result);
        assertEquals(QueryPlanExecutor.ResolutionStatus.ANSWER, result.status());
        Mockito.verify(compiler, Mockito.atLeastOnce()).compile(any(), any());
    }

    @Test
    @DisplayName("Trùng họ tên hoàn toàn: khi có nhiều Nguyễn Văn A, liệt kê thông tin công vụ phân biệt và hỏi lại")
    void shouldClarifyWithPublicDirectoryMetadataWhenMultipleUsersShareSameName() {
        User u1 = User.builder().id(101L).fullName("Nguyễn Văn A").email("vana.hn@demo.local")
                .jobTitle("Kỹ sư phần mềm").department("Phòng Kỹ thuật").build();
        User u2 = User.builder().id(102L).fullName("Nguyễn Văn A").email("vana.hcm@demo.local")
                .jobTitle("Chuyên viên kinh doanh").department("Phòng Kinh doanh").build();
        when(userRepository.findById(101L)).thenReturn(java.util.Optional.of(u1));
        when(userRepository.findById(102L)).thenReturn(java.util.Optional.of(u2));

        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Nguyễn Văn A hôm nay điểm danh chưa",
                new SubjectPipeline(SeedSpec.namedUser("Nguyễn Văn A"), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.CHECKIN_STATUS, QueryOp.ASK, null, TimeWindow.today()))
        );
        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(
                                com.attendance.module.chatbot.engine.subject.EntityRef.user(101L, "Nguyễn Văn A"),
                                com.attendance.module.chatbot.engine.subject.EntityRef.user(102L, "Nguyễn Văn A")
                        ),
                        Set.of(),
                        Set.of(101L, 102L),
                        "2 người"
                ));

        var result = executor.execute(plan, currentUser);

        assertEquals(QueryPlanExecutor.ResolutionStatus.CLARIFICATION, result.status());
        assertTrue(result.renderedAnswer().contains("vana.hn@demo.local"), result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("vana.hcm@demo.local"), result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("Phòng Kỹ thuật"), result.renderedAnswer());
        assertTrue(result.renderedAnswer().contains("Phòng Kinh doanh"), result.renderedAnswer());
    }

    @Test
    @DisplayName("Phân trang làm rõ (>5 người): hiển thị 5/8, xem tiếp 3 người còn lại, và phản hồi khi hết danh sách")
    void shouldPaginateDisambiguationCandidatesBeyondFiveAndHandleExhaustionComplaint() {
        List<com.attendance.module.chatbot.engine.subject.EntityRef> eightRefs = new java.util.ArrayList<>();
        Set<Long> eightIds = new java.util.LinkedHashSet<>();
        for (int i = 1; i <= 8; i++) {
            long id = 200L + i;
            eightIds.add(id);
            eightRefs.add(com.attendance.module.chatbot.engine.subject.EntityRef.user(id, "Nguyễn Văn A"));
            User u = User.builder().id(id).fullName("Nguyễn Văn A")
                    .email("vana" + i + "@demo.local").jobTitle("Nhân viên").department("Phòng " + i).build();
            when(userRepository.findById(id)).thenReturn(java.util.Optional.of(u));
        }

        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Nguyễn Văn A hôm nay điểm danh chưa",
                new SubjectPipeline(SeedSpec.namedUser("Nguyễn Văn A"), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.CHECKIN_STATUS, QueryOp.ASK, null, TimeWindow.today()))
        );
        when(compiler.compile(eq("Nguyễn Văn A hôm nay điểm danh chưa"), eq(currentUser))).thenReturn(plan);
        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        new java.util.LinkedHashSet<>(eightRefs),
                        Set.of(),
                        eightIds,
                        "8 người"
                ));

        // Lượt 1: hiển thị 5/8
        var turn1 = executor.execute("Nguyễn Văn A hôm nay điểm danh chưa", currentUser);
        assertEquals(QueryPlanExecutor.ResolutionStatus.CLARIFICATION, turn1.status());
        assertTrue(turn1.renderedAnswer().contains("hiển thị 5/8 nhân sự đầu tiên"), turn1.renderedAnswer());
        assertTrue(turn1.renderedAnswer().contains("3** nhân sự khác"), turn1.renderedAnswer());

        // Lượt 2: user yêu cầu hiển thị nốt số nhân sự còn lại
        var turn2 = executor.execute("hiển thị nốt 3 người còn lại đi", currentUser);
        assertEquals(QueryPlanExecutor.ResolutionStatus.CLARIFICATION, turn2.status());
        assertTrue(turn2.renderedAnswer().contains("**6–8/8** nhân sự phù hợp"), turn2.renderedAnswer());
        assertTrue(turn2.renderedAnswer().contains("vana8@demo.local"), turn2.renderedAnswer());

        // Lượt 3: user phàn nàn vẫn chưa có người đúng trong danh sách đã gửi
        var turn3 = executor.execute("vẫn chưa có người tôi cần tìm trong danh sách trên", currentUser);
        assertEquals(QueryPlanExecutor.ResolutionStatus.CLARIFICATION, turn3.status());
        assertTrue(turn3.renderedAnswer().contains("Đã hiển thị toàn bộ **8** nhân sự phù hợp rồi"), turn3.renderedAnswer());
    }

    @Test
    @DisplayName("VERIFY BASE_SALARY: Khi giá trị null hoặc sai lệch, KHÔNG bị nhánh UNIVERSAL_ALL nuốt thành 'Đúng vậy'")
    void verifiesBaseSalaryNullMismatchAndExactMatchWithoutUniversalAllHijack() {
        var selfRef = new EntityRef(currentUser.getId(), EntityType.USER, currentUser.getFullName());
        var selfPlan = new StructuredQueryPlan(
                "lương cơ bản của tôi có phải 20 triệu không",
                new SubjectPipeline(SeedSpec.self(), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.BASE_SALARY, QueryOp.VERIFY, 20_000_000L, null, 1)),
                QuantifierType.UNIVERSAL_ALL,
                null
        );
        when(compiler.compile(eq("lương cơ bản của tôi có phải 20 triệu không"), eq(currentUser))).thenReturn(selfPlan);
        when(resolver.resolve(any(), eq(currentUser))).thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                selfPlan.subjectPipeline(), Set.of(selfRef), Set.of(), Set.of(currentUser.getId()), "1 người"
        ));
        when(dataScopeService.canAccessUser(any(), any())).thenReturn(true);

        // Case 1: BASE_SALARY = null -> phải báo chưa có dữ liệu đối chiếu, tuyệt đối không trả "Đúng vậy"
        when(dataProvider.getAttributeValue(eq(currentUser.getId()), eq(AttributeKey.BASE_SALARY), any())).thenReturn(null);
        var nullRes = executor.execute("lương cơ bản của tôi có phải 20 triệu không", currentUser);
        assertEquals(QueryPlanExecutor.ResolutionStatus.ANSWER, nullRes.status());
        assertFalse(nullRes.renderedAnswer().contains("Đúng vậy"), nullRes.renderedAnswer());
        assertTrue(nullRes.renderedAnswer().contains("chưa có dữ liệu"), nullRes.renderedAnswer());

        // Case 2: BASE_SALARY = 15.000.000 != 20.000.000 -> phải đính chính rõ 15.000.000 VNĐ
        when(dataProvider.getAttributeValue(eq(currentUser.getId()), eq(AttributeKey.BASE_SALARY), any())).thenReturn(new java.math.BigDecimal("15000000"));
        var mismatchRes = executor.execute("lương cơ bản của tôi có phải 20 triệu không", currentUser);
        assertTrue(mismatchRes.renderedAnswer().contains("chưa chính xác"), mismatchRes.renderedAnswer());
        assertTrue(mismatchRes.renderedAnswer().contains("15.000.000"), mismatchRes.renderedAnswer());

        // Case 3: BASE_SALARY = 15.000.000 == 15.000.000 -> xác nhận chính xác
        var matchPlan = new StructuredQueryPlan(
                "lương cơ bản của tôi có phải 15 triệu không",
                new SubjectPipeline(SeedSpec.self(), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.BASE_SALARY, QueryOp.VERIFY, 15_000_000L, null, 1)),
                QuantifierType.INDIVIDUAL_LIST,
                null
        );
        when(compiler.compile(eq("lương cơ bản của tôi có phải 15 triệu không"), eq(currentUser))).thenReturn(matchPlan);
        var matchRes = executor.execute("lương cơ bản của tôi có phải 15 triệu không", currentUser);
        assertTrue(matchRes.renderedAnswer().contains("Chính xác"), matchRes.renderedAnswer());
        assertTrue(matchRes.renderedAnswer().contains("15.000.000"), matchRes.renderedAnswer());
    }

    @Test
    @DisplayName("UNIFIED TIMEWINDOW: PAYSLIP_SUMMARY tháng trước & LEAVE_REQUESTS ngày mai không có ca")
    void handlesRelativeMonthPayslipAndTomorrowOffDayLeaveCheck() {
        var selfRef = new EntityRef(currentUser.getId(), EntityType.USER, currentUser.getFullName());
        when(dataScopeService.canAccessUser(any(), any())).thenReturn(true);

        var lastMonthTw = TimeWindow.relative("MONTH", -1, null);
        var payslipPlan = new StructuredQueryPlan(
                "phiếu lương tháng trước của tôi",
                new SubjectPipeline(SeedSpec.self(), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.PAYSLIP_SUMMARY, QueryOp.ASK, null, lastMonthTw, 1))
        );
        when(compiler.compile(eq("phiếu lương tháng trước của tôi"), eq(currentUser))).thenReturn(payslipPlan);
        when(resolver.resolve(any(), eq(currentUser))).thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                payslipPlan.subjectPipeline(), Set.of(selfRef), Set.of(), Set.of(currentUser.getId()), "1 người"
        ));
        when(dataProvider.getAttributeValue(eq(currentUser.getId()), eq(AttributeKey.BASE_SALARY), any())).thenReturn(new java.math.BigDecimal("15000000"));
        when(dataProvider.getAttributeValue(eq(currentUser.getId()), eq(AttributeKey.PAYSLIP_SUMMARY), any()))
                .thenReturn("Phiếu lương tháng: Thực nhận (Net): 14.500.000 VNĐ");
        var payslipRes = executor.execute("phiếu lương tháng trước của tôi", currentUser);
        assertEquals(QueryPlanExecutor.ResolutionStatus.ANSWER, payslipRes.status());
        assertTrue(payslipRes.renderedAnswer().contains("14.500.000"), payslipRes.renderedAnswer());

        var tomorrowTw = TimeWindow.relative("DAY", 1, null);
        var leaveTomorrowPlan = new StructuredQueryPlan(
                "ngày mai tôi có đơn xin nghỉ không",
                new SubjectPipeline(SeedSpec.self(), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.LEAVE_REQUESTS, QueryOp.ASK, null, tomorrowTw, 1))
        );
        when(compiler.compile(eq("ngày mai tôi có đơn xin nghỉ không"), eq(currentUser))).thenReturn(leaveTomorrowPlan);
        when(dataProvider.getAttributeValue(eq(currentUser.getId()), eq(AttributeKey.ASSIGNED_SHIFT), any())).thenReturn("Không có ca");
        when(dataProvider.getAttributeValue(eq(currentUser.getId()), eq(AttributeKey.LEAVE_REQUESTS), any())).thenReturn(List.of());
        var leaveRes = executor.execute("ngày mai tôi có đơn xin nghỉ không", currentUser);
        assertEquals(QueryPlanExecutor.ResolutionStatus.ANSWER, leaveRes.status());
        assertTrue(leaveRes.renderedAnswer().contains("không có ca làm việc nào"), leaveRes.renderedAnswer());
    }
}
