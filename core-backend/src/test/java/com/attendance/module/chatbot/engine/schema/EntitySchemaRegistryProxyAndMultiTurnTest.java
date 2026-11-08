package com.attendance.module.chatbot.engine.schema;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.ast.StructuredQueryPlan;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.engine.subject.SeedType;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EntitySchemaRegistryProxyAndMultiTurnTest {

    private BranchRepository branchRepository;
    private EntitySchemaRegistry registry;
    private ConversationEntityMemory memory;

    @BeforeEach
    void setUp() {
        branchRepository = mock(BranchRepository.class);
        registry = new EntitySchemaRegistry(branchRepository, null, null, null);
        registry.init();
        memory = new ConversationEntityMemory();
    }

    @Test
    @DisplayName("Branch reflection đọc qua getter method trả về địa chỉ Keangnam chính xác thay vì null")
    void testBranchAddressGetterInvocation() {
        Branch branch = Branch.builder()
                .id(1L)
                .branchCode("TSC")
                .branchName("Trụ sở chính")
                .address("Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội")
                .radiusMeters(100.0)
                .status(AccountStatus.ACTIVE)
                .build();

        when(branchRepository.findById(1L)).thenReturn(Optional.of(branch));

        User currentUser = User.builder().id(6L).fullName("Vũ Ngọc Mai").build();

        // 1. renderSingleFieldAnswer cho 'address'
        var fieldOpt = registry.matchField(EntityType.BRANCH, "cho tôi xin địa chỉ của trụ sở chính");
        assertTrue(fieldOpt.isPresent(), "Phải khớp trường address");
        assertEquals("address", fieldOpt.get().getFieldName());

        String singleAnswer = registry.renderSingleFieldAnswer(EntityType.BRANCH, 1L, fieldOpt.get(), currentUser);
        assertNotNull(singleAnswer);
        assertTrue(singleAnswer.contains("Tầng 10, Tòa nhà Keangnam Landmark 72"), "Phải chứa địa chỉ Keangnam");

        // 2. renderEntityDetail cho toàn bộ thông tin TSC
        String detailAnswer = registry.renderEntityDetail(EntityType.BRANCH, 1L, null, currentUser);
        assertNotNull(detailAnswer);
        assertTrue(detailAnswer.contains("Mã chi nhánh:"), "Phải có mã");
        assertTrue(detailAnswer.contains("TSC"), "Mã phải là TSC");
        assertTrue(detailAnswer.contains("Trụ sở chính"), "Tên phải là Trụ sở chính");
        assertTrue(detailAnswer.contains("Tầng 10, Tòa nhà Keangnam Landmark 72"), "Địa chỉ phải là Keangnam");
        assertTrue(detailAnswer.contains("Bán kính chấm công cho phép:"), "Phải có bán kính");
    }

    @Test
    @DisplayName("Chuỗi hội thoại đa lượt: Lượt 1 hỏi TSC -> Lượt 2 hỏi 'địa chỉ đâu' kế thừa CONTEXT_BRANCH")
    void testMultiTurnContextInheritance() {
        User currentUser = User.builder().id(6L).fullName("Vũ Ngọc Mai").build();

        // Lượt 1: Ghi nhận snapshot TSC vào memory
        memory.recordTurn(
                currentUser.getId(),
                List.of(),
                null,
                EntityRef.branch(1L, "Trụ sở chính"),
                List.of()
        );

        // Khởi tạo compiler với memory
        SemanticConditionCompiler compiler = new SemanticConditionCompiler(
                null,
                null,
                null,
                null,
                null,
                branchRepository,
                memory
        );

        // Lượt 2: Người dùng hỏi rút gọn "địa chỉ đâu"
        com.attendance.module.chatbot.engine.grammar.GrammaticalQueryAnalyzer analyzer = new com.attendance.module.chatbot.engine.grammar.GrammaticalQueryAnalyzer();
        StructuredQueryPlan plan = compiler.compile("địa chỉ đâu", currentUser);
        var frame = analyzer.analyze("địa chỉ đâu", plan.subjectPipeline().seed(), plan.subjectPipeline().steps());

        var fieldOpt = registry.matchField(EntityType.BRANCH, "địa chỉ đâu");
        Branch branch = Branch.builder()
                .id(1L)
                .branchCode("TSC")
                .branchName("Trụ sở chính")
                .address("Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội")
                .status(AccountStatus.ACTIVE)
                .build();
        when(branchRepository.findById(1L)).thenReturn(Optional.of(branch));
        String rendered = registry.renderSingleFieldAnswer(EntityType.BRANCH, 1L, fieldOpt.orElse(null), currentUser);

        System.out.println("\n========================================================");
        System.out.println("[BẢNG NHẬT KÝ PHÂN TÍCH CHI TIẾT - CONTEXT LIÊN KẾT ĐA LƯỢT]");
        System.out.println("1. TRẠNG THÁI BỘ NHỚ NGỮ CẢNH (ConversationEntityMemory):");
        System.out.println("   - RequesterUserId: " + currentUser.getId() + " (" + currentUser.getFullName() + ")");
        System.out.println("   - Focus Entity được lưu từ Lượt 1: " + memory.getSnapshot(currentUser.getId()).get().resolvedBranch());
        System.out.println("\n2. PHÂN TÍCH CÚ PHÁP & NGỮ DỤNG (GrammaticalQueryAnalyzer) CHO LƯỢT 2 ('địa chỉ đâu'):");
        System.out.println("   - Chủ ngữ (SubjectRole): " + frame.subjectRole() + " (Được xác định là thực thể ngữ cảnh)");
        System.out.println("   - Hành vi (PragmaticAction): " + frame.action() + " (Hỏi thông tin địa chỉ)");
        System.out.println("   - Lọc tập hợp (isCollectiveFilter): " + frame.isCollectiveFilter());
        System.out.println("   - Cần cây điều kiện lọc (requiresConditionTree): " + frame.requiresConditionTree());
        System.out.println("\n3. BIÊN DỊCH KẾ HOẠCH TRUY VẤN (SemanticConditionCompiler):");
        System.out.println("   - Gốc đối tượng (SeedSpec): " + plan.subjectPipeline().seed());
        System.out.println("   - Cây điều kiện (ConditionTree): " + plan.conditionTree());
        System.out.println("\n4. PHÂN GIẢI THỰC THỂ & TRƯỜNG DỮ LIỆU (EntitySchemaRegistry):");
        System.out.println("   - Khớp trường (Field Match): " + (fieldOpt.isPresent() ? fieldOpt.get().getFieldName() + " (" + fieldOpt.get().getLabel() + ")" : "None"));
        System.out.println("   - Trích xuất DB: Branch ID=1, Address='" + branch.getAddress() + "'");
        System.out.println("   - Kết quả Render cuối cùng:\n   " + rendered);
        System.out.println("========================================================\n");

        assertNotNull(plan);
        assertNotNull(plan.subjectPipeline());
        assertNotNull(plan.subjectPipeline().seed());
        assertEquals(SeedType.CONTEXT_BRANCH, plan.subjectPipeline().seed().type(),
                "Hỏi rút gọn 'địa chỉ đâu' phải kế thừa CONTEXT_BRANCH từ lượt trước");
        assertTrue(fieldOpt.isPresent());
        assertEquals("address", fieldOpt.get().getFieldName());
        assertNotNull(rendered);
        assertTrue(rendered.contains("Keangnam"));
    }

    @Test
    @DisplayName("TimeWindow trích xuất tuần này và tuần sau đúng khoảng ngày từ Thứ Hai đến Chủ Nhật")
    void testWeekTimeWindowRange() {
        SemanticConditionCompiler compiler = new SemanticConditionCompiler(
                null, null, null, null, null, null, memory
        );

        TimeWindow thisWeek = compiler.extractTimeWindow("cho tôi xin lịch làm việc của tuần này");
        assertNotNull(thisWeek);
        assertTrue(thisWeek.isRange(), "Tuần này phải là Date Range");
        assertEquals("THIS_WEEK", thisWeek.scope());
        assertNotNull(thisWeek.startDate());
        assertNotNull(thisWeek.endDate());
        assertEquals(java.time.DayOfWeek.MONDAY, thisWeek.startDate().getDayOfWeek());
        assertEquals(java.time.DayOfWeek.SUNDAY, thisWeek.endDate().getDayOfWeek());
        assertTrue(thisWeek.describeDateLabel().contains("trong tuần này"));

        TimeWindow nextWeek = compiler.extractTimeWindow("cho tôi xin lịch làm việc của tuần sau");
        assertNotNull(nextWeek);
        assertTrue(nextWeek.isRange(), "Tuần sau phải là Date Range");
        assertEquals("NEXT_WEEK", nextWeek.scope());
        assertEquals(java.time.DayOfWeek.MONDAY, nextWeek.startDate().getDayOfWeek());
        assertEquals(java.time.DayOfWeek.SUNDAY, nextWeek.endDate().getDayOfWeek());
        assertTrue(nextWeek.describeDateLabel().contains("trong tuần sau"));
    }

    @Test
    @DisplayName("Câu hỏi giao tiếp lịch sự 'cho tôi xin thông tin của trụ sở chính' không được sinh condition LEAVE_REQUESTS")
    void testPoliteInformationRequestDoesNotGenerateLeaveCondition() {
        Branch branch = Branch.builder()
                .id(1L)
                .branchCode("TSC")
                .branchName("Trụ sở chính")
                .address("Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội")
                .status(AccountStatus.ACTIVE)
                .build();
        when(branchRepository.findAll()).thenReturn(List.of(branch));

        User currentUser = User.builder().id(6L).fullName("Vũ Ngọc Mai").build();

        SemanticConditionCompiler compiler = new SemanticConditionCompiler(
                null, null, null, null, null, branchRepository, memory
        );

        StructuredQueryPlan plan = compiler.compile("cho tôi xin thông tin của trụ sở chính", currentUser);
        assertNotNull(plan);
        assertEquals(SeedType.NAMED_BRANCH, plan.subjectPipeline().seed().type());
        assertNull(plan.conditionTree(), "Câu hỏi 'cho tôi xin thông tin' KHÔNG được sinh điều kiện lọc nghỉ phép");
    }
}
