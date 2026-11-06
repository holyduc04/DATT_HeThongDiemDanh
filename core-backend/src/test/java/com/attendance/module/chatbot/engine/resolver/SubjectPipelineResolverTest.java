package com.attendance.module.chatbot.engine.resolver;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.model.AttributeKey;
import com.attendance.module.chatbot.engine.model.EntityRef;
import com.attendance.module.chatbot.engine.model.ProjectionClause;
import com.attendance.module.chatbot.engine.model.RelationOp;
import com.attendance.module.chatbot.engine.model.SeedSpec;
import com.attendance.module.chatbot.engine.model.SeedType;
import com.attendance.module.chatbot.engine.model.SubjectPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

class SubjectPipelineResolverTest {

    private UserRepository userRepository;
    private DepartmentRepository departmentRepository;
    private BranchRepository branchRepository;
    private DataScopeService dataScopeService;
    private SubjectPipelineResolver resolver;

    private User userSelf;
    private User managerBob;
    private User devAlice;
    private Department techDept;
    private Branch hqBranch;

    @BeforeEach
    void setUp() {
        userRepository = Mockito.mock(UserRepository.class);
        departmentRepository = Mockito.mock(DepartmentRepository.class);
        branchRepository = Mockito.mock(BranchRepository.class);
        dataScopeService = Mockito.mock(DataScopeService.class);

        hqBranch = Branch.builder().id(100L).branchName("Trụ sở Hà Nội").build();

        managerBob = User.builder()
                .id(20L)
                .fullName("Trần Quản Lý")
                .email("bob@congty.com")
                .branch(hqBranch)
                .build();

        techDept = Department.builder()
                .id(10L)
                .departmentName("Phòng Công Nghệ")
                .manager(managerBob)
                .branch(hqBranch)
                .build();

        managerBob.setDepartmentEntity(techDept);

        devAlice = User.builder()
                .id(30L)
                .fullName("Lê Lập Trình")
                .email("alice@congty.com")
                .departmentEntity(techDept)
                .branch(hqBranch)
                .build();

        userSelf = User.builder()
                .id(1L)
                .fullName("Nguyễn Văn Tôi")
                .email("toi@congty.com")
                .departmentEntity(techDept)
                .branch(hqBranch)
                .build();

        resolver = new SubjectPipelineResolver(userRepository, departmentRepository, branchRepository, dataScopeService);
    }

    @Test
    @DisplayName("RESOLVER: Giải quyết Seed SELF trả về chính currentUser")
    void shouldResolveSelfSeed() {
        SubjectPipeline pipeline = SubjectPipeline.self();
        var result = resolver.resolve(pipeline, userSelf);

        assertEquals(Set.of(1L), result.resolvedUserIds());
        assertFalse(result.finalEntities().isEmpty());
    }

    @Test
    @DisplayName("RESOLVER: Hỗ trợ chuỗi 3 bước nhảy bắc cầu USER -> DEPARTMENT -> BRANCH -> MEMBERS")
    void shouldResolveMultiHopChainCorrectly() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(userSelf));
        when(userRepository.findAll()).thenReturn(List.of(userSelf, managerBob, devAlice));
        when(departmentRepository.findById(10L)).thenReturn(Optional.of(techDept));

        // Chuỗi 3 bước: Bắt đầu từ USER (userSelf)
        // Bước 1: DEPARTMENT_OF -> Phòng Công Nghệ
        // Bước 2: BRANCH_OF -> Trụ sở Hà Nội
        // Bước 3: MEMBERS_OF -> Các thành viên thuộc chi nhánh
        SubjectPipeline pipeline = new SubjectPipeline(
                new SeedSpec(SeedType.SELF, null),
                List.of(RelationOp.DEPARTMENT_OF, RelationOp.BRANCH_OF, RelationOp.MEMBERS_OF)
        );

        var result = resolver.resolve(pipeline, userSelf);

        assertTrue(result.resolvedUserIds().containsAll(Set.of(1L, 20L, 30L)));
        assertEquals(3, result.resolvedUserIds().size());
    }

    @Test
    @DisplayName("RESOLVER: Tìm kiếm mờ không dấu cho NAMED_USER")
    void shouldResolveFuzzyNamedUser() {
        when(userRepository.findAll()).thenReturn(List.of(userSelf, managerBob, devAlice));

        // Tìm "le lap trinh" không dấu
        SubjectPipeline pipeline = new SubjectPipeline(
                new SeedSpec(SeedType.NAMED_USER, "le lap trinh"),
                List.of()
        );

        var result = resolver.resolve(pipeline, userSelf);

        assertEquals(Set.of(30L), result.resolvedUserIds());
    }

    @Test
    @DisplayName("RESOLVER: Giới hạn an toàn tối đa MAX_HOPS = 5 tự động giới hạn bước nhảy")
    void shouldEnforceMaxHopsLimit() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(userSelf));

        // 7 bước nhảy liên tiếp
        List<RelationOp> excessiveSteps = List.of(
                RelationOp.COLLEAGUES_OF,
                RelationOp.COLLEAGUES_OF,
                RelationOp.COLLEAGUES_OF,
                RelationOp.COLLEAGUES_OF,
                RelationOp.COLLEAGUES_OF,
                RelationOp.COLLEAGUES_OF,
                RelationOp.COLLEAGUES_OF
        );

        SubjectPipeline pipeline = new SubjectPipeline(
                new SeedSpec(SeedType.SELF, null),
                excessiveSteps
        );

        assertEquals(SubjectPipeline.MAX_HOPS, pipeline.steps().size(), "Phải tự động giới hạn tối đa MAX_HOPS = 5");
    }

    @Test
    @DisplayName("RESOLVER (STAGE 5): Giải ngữ cảnh CONTEXT_USER -> SUBORDINATES_OF và CONTEXT_DEPARTMENT -> MEMBERS_OF")
    void shouldResolveContextUserAndContextDepartmentFromMemory() {
        when(userRepository.findAll()).thenReturn(List.of(userSelf, managerBob, devAlice));
        when(departmentRepository.findAll()).thenReturn(List.of(techDept));

        ConversationEntityMemory memory = resolver.getConversationEntityMemory();
        memory.recordTurn(
                userSelf.getId(),
                List.of(EntityRef.user(managerBob.getId(), managerBob.getFullName())),
                EntityRef.department(techDept.getId(), techDept.getDepartmentName()),
                EntityRef.branch(hqBranch.getId(), hqBranch.getBranchName()),
                List.of(ProjectionClause.ask(AttributeKey.USER_FULL_NAME))
        );

        // 1. CONTEXT_USER (managerBob - 20L) -> SUBORDINATES_OF -> trả về userSelf (1L) và devAlice (30L)
        SubjectPipeline userCtxPipeline = new SubjectPipeline(
                SeedSpec.contextUser(),
                List.of(RelationOp.SUBORDINATES_OF)
        );
        var userCtxRes = resolver.resolve(userCtxPipeline, userSelf);
        assertEquals(Set.of(1L, 30L), userCtxRes.resolvedUserIds());

        // 2. CONTEXT_DEPARTMENT (techDept - 10L) -> MEMBERS_OF -> trả về cả 3 thành viên (1L, 20L, 30L)
        SubjectPipeline deptCtxPipeline = new SubjectPipeline(
                SeedSpec.contextDepartment(),
                List.of(RelationOp.MEMBERS_OF)
        );
        var deptCtxRes = resolver.resolve(deptCtxPipeline, userSelf);
        assertEquals(Set.of(1L, 20L, 30L), deptCtxRes.resolvedUserIds());

        // 3. Khi xóa memory (hoặc hết hạn TTL), CONTEXT_USER trả về tập rỗng, KHÔNG fallback về userSelf
        memory.clear(userSelf.getId());
        var emptyCtxRes = resolver.resolve(new SubjectPipeline(SeedSpec.contextUser(), List.of()), userSelf);
        assertTrue(emptyCtxRes.resolvedUserIds().isEmpty());
    }
}
