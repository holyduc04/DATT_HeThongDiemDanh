package com.attendance.module.chatbot.engine.executor;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.evaluator.ConditionTreeEvaluator;
import com.attendance.module.chatbot.engine.model.*;
import com.attendance.module.chatbot.engine.resolver.SubjectPipelineResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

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

    @BeforeEach
    void setUp() {
        compiler = Mockito.mock(SemanticConditionCompiler.class);
        resolver = Mockito.mock(SubjectPipelineResolver.class);
        evaluator = Mockito.mock(ConditionTreeEvaluator.class);
        dataProvider = Mockito.mock(AttributeDataProvider.class);
        userRepository = Mockito.mock(UserRepository.class);
        dataScopeService = Mockito.mock(DataScopeService.class);

        dept = Department.builder().id(10L).departmentName("Phòng Kế Toán").build();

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

        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(userRepository.findById(99L)).thenReturn(Optional.of(targetOther));

        executor = new QueryPlanExecutor(
                compiler,
                resolver,
                evaluator,
                dataProvider,
                userRepository,
                dataScopeService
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
}
