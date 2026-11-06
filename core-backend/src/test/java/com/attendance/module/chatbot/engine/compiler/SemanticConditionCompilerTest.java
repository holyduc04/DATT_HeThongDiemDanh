package com.attendance.module.chatbot.engine.compiler;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.model.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

class SemanticConditionCompilerTest {

    private UserRepository userRepository;
    private DepartmentRepository departmentRepository;
    private BranchRepository branchRepository;
    private SemanticConditionCompiler compiler;

    private User currentUser;

    @BeforeEach
    void setUp() {
        userRepository = Mockito.mock(UserRepository.class);
        departmentRepository = Mockito.mock(DepartmentRepository.class);
        branchRepository = Mockito.mock(BranchRepository.class);

        currentUser = User.builder()
                .id(1L)
                .fullName("Nguyễn Văn Tôi")
                .email("toi@congty.com")
                .build();

        compiler = new SemanticConditionCompiler(
                null, // will fallback to MockEmbeddingClient
                null, // no gemini client
                new ObjectMapper(),
                userRepository,
                departmentRepository,
                branchRepository
        );
    }

    @Test
    @DisplayName("COMPILER: Câu hỏi bản thân -> Seed là SELF")
    void shouldCompileSelfInquiry() {
        StructuredQueryPlan plan = compiler.compile("Hôm nay tôi đã chấm công chưa?", currentUser);

        assertNotNull(plan);
        assertEquals(SeedType.SELF, plan.subjectPipeline().seed().type());
    }

    @Test
    @DisplayName("COMPILER: Câu hỏi nhắc tên phòng ban -> Nhận diện Seed là NAMED_DEPARTMENT")
    void shouldCompileNamedDepartmentInquiry() {
        Department itDept = Department.builder().id(10L).departmentName("Phòng Công Nghệ").build();
        when(departmentRepository.findAll()).thenReturn(List.of(itDept));

        StructuredQueryPlan plan = compiler.compile("Danh sách nhân sự phòng Công Nghệ", currentUser);

        assertNotNull(plan);
        assertEquals(SeedType.NAMED_DEPARTMENT, plan.subjectPipeline().seed().type());
        assertEquals("Phòng Công Nghệ", plan.subjectPipeline().seed().nameFilter());
    }

    @Test
    @DisplayName("COMPILER: Chuỗi >= 3 quan hệ bắc cầu duyệt phải-sang-trái -> Sinh [MANAGER_OF, DEPARTMENT_OF, MEMBERS_OF]")
    void shouldCompileMultiHopTransitiveRelationsRightToLeft() {
        User targetA = User.builder().id(50L).fullName("Nguyễn Văn A").email("a@congty.com").build();
        when(userRepository.findAll()).thenReturn(List.of(currentUser, targetA));

        StructuredQueryPlan plan = compiler.compile(
                "nhân viên trong phòng của quản lý của Nguyễn Văn A",
                currentUser
        );

        assertNotNull(plan);
        assertEquals(SeedType.NAMED_USER, plan.subjectPipeline().seed().type());
        assertEquals("Nguyễn Văn A", plan.subjectPipeline().seed().nameFilter());

        List<RelationOp> steps = plan.subjectPipeline().steps();
        assertNotNull(steps);
        assertTrue(steps.size() >= 3, "Phải sinh ra ít nhất 3 bước nhảy quan hệ bắc cầu");
        assertEquals(
                List.of(RelationOp.MANAGER_OF, RelationOp.DEPARTMENT_OF, RelationOp.MEMBERS_OF),
                steps
        );
    }

    @Test
    @DisplayName("COMPILER: Kết hợp >= 3 điều kiện thuộc 3 Domain khác nhau (SCHEDULE + ATTENDANCE + ADJUSTMENT)")
    void shouldCompileMultiDomainConditionsIntoLogicalGroupAndNode() {
        StructuredQueryPlan plan = compiler.compile(
                "những ai làm ca sáng, đi muộn và chưa có đơn giải trình",
                currentUser
        );

        assertNotNull(plan);
        ConditionNode tree = plan.conditionTree();
        assertNotNull(tree, "Phải trích xuất được cây điều kiện");
        assertInstanceOf(ConditionNode.LogicalGroupNode.class, tree);

        ConditionNode.LogicalGroupNode group = (ConditionNode.LogicalGroupNode) tree;
        assertEquals(LogicalOp.AND, group.operator());
        assertEquals(3, group.children().size(), "Phải có đúng 3 điều kiện nguyên tử");

        Set<BusinessDomain> domains = group.children().stream()
                .filter(c -> c instanceof ConditionNode.AtomicPredicateNode)
                .map(c -> ((ConditionNode.AtomicPredicateNode) c).attribute().domain())
                .collect(Collectors.toSet());

        assertTrue(domains.contains(BusinessDomain.SCHEDULE), "Phải chứa điều kiện thuộc SCHEDULE");
        assertTrue(domains.contains(BusinessDomain.ATTENDANCE), "Phải chứa điều kiện thuộc ATTENDANCE");
        assertTrue(domains.contains(BusinessDomain.ADJUSTMENT), "Phải chứa điều kiện thuộc ADJUSTMENT");

        ConditionNode.AtomicPredicateNode adjPredicate = group.children().stream()
                .map(c -> (ConditionNode.AtomicPredicateNode) c)
                .filter(p -> p.attribute() == AttributeKey.ADJUSTMENT_REQUESTS)
                .findFirst()
                .orElseThrow();
        assertEquals(ComparisonOp.IS_EMPTY, adjPredicate.operator(), "Mệnh đề 'chưa có đơn giải trình' phải mang toán tử IS_EMPTY");
    }

    @Test
    @DisplayName("COMPILER: Multi-Projection kèm trích xuất claimedValue cho QueryOp.VERIFY")
    void shouldCompileMultiProjectionWithVerifyClaimedValue() {
        StructuredQueryPlan plan = compiler.compile(
                "mức lương cơ bản của tôi là 20 triệu đúng không và số ngày phép năm khả dụng của tôi",
                currentUser
        );

        assertNotNull(plan);
        List<ProjectionClause> projections = plan.projections();
        assertNotNull(projections);
        assertEquals(2, projections.size(), "Phải bóc tách được 2 mệnh đề chiếu độc lập");

        ProjectionClause first = projections.get(0);
        assertEquals(AttributeKey.BASE_SALARY, first.attribute());
        assertEquals(QueryOp.VERIFY, first.queryOp());
        assertEquals(20_000_000.0, (Double) first.claimedValue(), 0.01);

        ProjectionClause second = projections.get(1);
        assertEquals(AttributeKey.LEAVE_BALANCE, second.attribute());
    }
}
