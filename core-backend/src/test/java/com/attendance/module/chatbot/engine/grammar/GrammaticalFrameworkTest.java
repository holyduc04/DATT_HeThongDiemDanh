package com.attendance.module.chatbot.engine.grammar;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.relation.RelationOp;
import com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.engine.subject.SeedSpec;
import com.attendance.module.chatbot.engine.subject.SeedType;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class GrammaticalFrameworkTest {

    private GrammaticalQueryAnalyzer analyzer;
    private EntitySchemaRegistry registry;
    private BranchRepository branchRepository;
    private DepartmentRepository departmentRepository;
    private UserRepository userRepository;
    private ShiftRepository shiftRepository;

    @BeforeEach
    void setUp() {
        analyzer = new GrammaticalQueryAnalyzer();

        branchRepository = mock(BranchRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        userRepository = mock(UserRepository.class);
        shiftRepository = mock(ShiftRepository.class);

        Branch hq = Branch.builder()
                .id(1L)
                .branchCode("HN_HQ")
                .branchName("Trụ sở chính (Hà Nội)")
                .address("Tầng 5, Tòa nhà Detech, Số 8 Tôn Thất Thuyết, Hà Nội")
                .isHeadquarters(true)
                .build();
        when(branchRepository.findAll()).thenReturn(List.of(hq));
        when(branchRepository.findById(1L)).thenReturn(Optional.of(hq));

        Department tech = Department.builder()
                .id(2L)
                .departmentCode("TECH")
                .departmentName("Phòng Kỹ thuật")
                .description("Phụ trách phát triển phần mềm và hạ tầng hệ thống")
                .domain("TECH")
                .build();
        when(departmentRepository.findAll()).thenReturn(List.of(tech));
        when(departmentRepository.findById(2L)).thenReturn(Optional.of(tech));

        Shift morning = Shift.builder()
                .id(3L)
                .shiftCode("SHIFT_M")
                .shiftName("Ca sáng")
                .build();
        when(shiftRepository.findAll()).thenReturn(List.of(morning));
        when(shiftRepository.findById(3L)).thenReturn(Optional.of(morning));

        registry = new EntitySchemaRegistry(
                branchRepository,
                departmentRepository,
                userRepository,
                shiftRepository,
                null,
                null,
                null,
                null,
                null
        );
        registry.init();
    }

    @Test
    @DisplayName("S-V-O: Câu hỏi tra cứu thông tin trụ sở chính phải là INQUIRY trên NAMED_BRANCH và KHÔNG có điều kiện lọc")
    void testInquiryOnNamedBranchDoesNotRequireCondition() {
        SeedSpec seed = new SeedSpec(SeedType.NAMED_BRANCH, "Trụ sở chính (Hà Nội)");
        GrammaticalFrame frame = analyzer.analyze("Cho tôi xin thông tin của trụ sở chính", seed, List.of());

        assertEquals(GrammaticalFrame.SubjectRole.INDIVIDUAL_NAMED, frame.subjectRole());
        assertEquals(GrammaticalFrame.PragmaticAction.INQUIRY, frame.action());
        assertFalse(frame.requiresConditionTree(), "Câu hỏi tra cứu thông tin thực thể đơn lẻ không được phép sinh cây điều kiện lọc!");
    }

    @Test
    @DisplayName("S-V-O: Câu hỏi lược giản hỏi địa chỉ phải là INQUIRY trên CONTEXT_BRANCH và KHÔNG có điều kiện lọc")
    void testEllipticalAddressInquiryDoesNotRequireCondition() {
        SeedSpec seed = SeedSpec.contextBranch();
        GrammaticalFrame frame = analyzer.analyze("địa chỉ đâu", seed, List.of());

        assertEquals(GrammaticalFrame.SubjectRole.INDIVIDUAL_CONTEXT, frame.subjectRole());
        assertEquals(GrammaticalFrame.PragmaticAction.INQUIRY, frame.action());
        assertFalse(frame.requiresConditionTree());
    }

    @Test
    @DisplayName("S-V-O: Câu hỏi tra cứu số buổi đi muộn cá nhân phải là INQUIRY trên SELF và KHÔNG có điều kiện lọc")
    void testPersonalLateCountInquiryDoesNotRequireCondition() {
        SeedSpec seed = SeedSpec.self();
        GrammaticalFrame frame = analyzer.analyze("Tháng này tôi muộn bao nhiêu buổi", seed, List.of());

        assertEquals(GrammaticalFrame.SubjectRole.INDIVIDUAL_SELF, frame.subjectRole());
        assertEquals(GrammaticalFrame.PragmaticAction.INQUIRY, frame.action());
        assertFalse(frame.requiresConditionTree());
    }

    @Test
    @DisplayName("S-V-O: Câu hỏi xác minh cá nhân phải là VERIFY và KHÔNG có điều kiện lọc")
    void testPersonalVerifyDoesNotRequireCondition() {
        SeedSpec seed = SeedSpec.self();
        GrammaticalFrame frame = analyzer.analyze("Hôm nay tôi đã check in đúng giờ chưa", seed, List.of());

        assertEquals(GrammaticalFrame.SubjectRole.INDIVIDUAL_SELF, frame.subjectRole());
        assertEquals(GrammaticalFrame.PragmaticAction.VERIFY, frame.action());
        assertFalse(frame.requiresConditionTree());
    }

    @Test
    @DisplayName("S-V-O: Câu hỏi lọc danh sách tập hợp nhân viên PHẢI là FILTER và BẮT BUỘC có điều kiện lọc")
    void testCollectiveFilteringRequiresCondition() {
        SeedSpec seed = SeedSpec.allTenant();
        GrammaticalFrame frame = analyzer.analyze("Những ai đã nộp đơn xin nghỉ phép trong tuần này?", seed, List.of(RelationOp.MEMBERS));

        assertEquals(GrammaticalFrame.SubjectRole.COLLECTIVE_SCOPE, frame.subjectRole());
        assertEquals(GrammaticalFrame.PragmaticAction.FILTER, frame.action());
        assertTrue(frame.requiresConditionTree(), "Câu hỏi lọc tập thể phải bật cây điều kiện lọc!");
    }

    @Test
    @DisplayName("EntitySchemaRegistry: Phân giải động tổng quát cho mọi Entity (Branch, Department, Shift)")
    void testGenericEntityResolutionAcrossTypes() {
        // Tra cứu Trụ sở chính bằng alias "trụ sở chính"
        var branchOpt = registry.findEntity("cho tôi xin thông tin của trụ sở chính");
        assertTrue(branchOpt.isPresent());
        assertEquals(EntityType.BRANCH, branchOpt.get().type());
        assertEquals(1L, branchOpt.get().id());
        assertEquals("Trụ sở chính (Hà Nội)", branchOpt.get().displayName());

        // Tra cứu Phòng ban bằng alias "phòng kỹ thuật"
        var deptOpt = registry.findEntity("thông tin phòng kỹ thuật");
        assertTrue(deptOpt.isPresent());
        assertEquals(EntityType.DEPARTMENT, deptOpt.get().type());
        assertEquals(2L, deptOpt.get().id());
        assertEquals("Phòng Kỹ thuật", deptOpt.get().displayName());

        // Tra cứu Ca làm việc bằng alias "ca sáng"
        var shiftOpt = registry.findEntity("ca sáng bắt đầu lúc mấy giờ");
        assertTrue(shiftOpt.isPresent());
        assertEquals(EntityType.SHIFT, shiftOpt.get().type());
        assertEquals(3L, shiftOpt.get().id());
        assertEquals("Ca sáng", shiftOpt.get().displayName());
    }

    @Test
    @DisplayName("EntitySchemaRegistry: Kết xuất tổng quát renderEntityAnswer hỗ trợ cả trường con và tổng thể")
    void testGenericRenderEntityAnswer() {
        User currentUser = User.builder().id(99L).fullName("Vũ Ngọc Mai").role("ROLE_EMPLOYEE").build();

        // Hỏi trường cụ thể "địa chỉ"
        String singleField = registry.renderEntityAnswer(EntityType.BRANCH, 1L, "địa chỉ đâu", currentUser);
        assertNotNull(singleField);
        assertTrue(singleField.contains("Địa chỉ") && singleField.contains("Tầng 5, Tòa nhà Detech"));

        // Hỏi tổng quan "thông tin"
        String fullDetail = registry.renderEntityAnswer(EntityType.BRANCH, 1L, "cho tôi xin thông tin", currentUser);
        assertNotNull(fullDetail);
        assertTrue(fullDetail.contains("HN_HQ"));
        assertTrue(fullDetail.contains("Trụ sở chính (Hà Nội)"));
    }

    @Test
    @DisplayName("LIVE TEST: Phân tích câu 'hôm nay tôi chưa điểm danh phải không'")
    void testLiveQueryAnalysisForTodayAttendanceVerification() {
        String query = "hôm nay tôi chưa điểm danh phải không";
        SeedSpec seed = SeedSpec.self();
        GrammaticalFrame frame = analyzer.analyze(query, seed, List.of());

        System.out.println("\n========================================================");
        System.out.println("[LOG TEST LIVE - S-V-O & PRAGMATIC ACTION FRAMEWORK]");
        System.out.println("Query đầu vào: '" + query + "'");
        System.out.println("- Chủ ngữ (SubjectRole): " + frame.subjectRole());
        System.out.println("- Hành động ngữ dụng (PragmaticAction): " + frame.action());
        System.out.println("- Tập thể hay cá nhân (isCollectiveFilter): " + frame.isCollectiveFilter());
        System.out.println("- Cần cây điều kiện lọc không (requiresConditionTree): " + frame.requiresConditionTree());
        System.out.println("========================================================\n");

        assertEquals(GrammaticalFrame.SubjectRole.INDIVIDUAL_SELF, frame.subjectRole());
        assertEquals(GrammaticalFrame.PragmaticAction.VERIFY, frame.action());
        assertFalse(frame.isCollectiveFilter());
        assertFalse(frame.requiresConditionTree());
    }

    @Test
    @DisplayName("LIVE TEST: Phân biệt 'tôi muốn xin địa chỉ trụ sở chính' vs 'tôi muốn xin nghỉ phép'")
    void testXinDiaChiVsXinNghiPhep() {
        String q1 = "tôi muốn xin địa chỉ trụ sở chính";
        String q2 = "tôi muốn xin nghỉ phép";

        var entity1Opt = registry.findEntity(q1);
        SeedSpec seed1 = entity1Opt.map(e -> new SeedSpec(SeedType.NAMED_BRANCH, e.displayName()))
                                   .orElseGet(SeedSpec::self);
        GrammaticalFrame frame1 = analyzer.analyze(q1, seed1, List.of());

        var entity2Opt = registry.findEntity(q2);
        SeedSpec seed2 = entity2Opt.map(e -> new SeedSpec(SeedType.NAMED_USER, e.displayName()))
                                   .orElseGet(SeedSpec::self);
        GrammaticalFrame frame2 = analyzer.analyze(q2, seed2, List.of());

        System.out.println("\n========================================================");
        System.out.println("[TEST SO SÁNH 2 CÂU CÙNG CÓ TỪ 'XIN']");
        System.out.println("--- CÂU 1: '" + q1 + "' ---");
        System.out.println("Entity tìm thấy: " + (entity1Opt.isPresent() ? entity1Opt.get().type() + " -> " + entity1Opt.get().displayName() : "None"));
        System.out.println("SubjectRole: " + frame1.subjectRole());
        System.out.println("PragmaticAction: " + frame1.action());
        System.out.println("requiresConditionTree: " + frame1.requiresConditionTree());

        System.out.println("\n--- CÂU 2: '" + q2 + "' ---");
        System.out.println("Entity tìm thấy: " + (entity2Opt.isPresent() ? entity2Opt.get().type() + " -> " + entity2Opt.get().displayName() : "None"));
        System.out.println("SubjectRole: " + frame2.subjectRole());
        System.out.println("PragmaticAction: " + frame2.action());
        System.out.println("requiresConditionTree: " + frame2.requiresConditionTree());
        System.out.println("========================================================\n");

        // Câu 1: Tân ngữ là Địa chỉ Trụ sở chính -> Entity Branch, không được sinh ConditionTree lọc đơn
        assertTrue(entity1Opt.isPresent());
        assertEquals(EntityType.BRANCH, entity1Opt.get().type());
        assertEquals(GrammaticalFrame.SubjectRole.INDIVIDUAL_NAMED, frame1.subjectRole());
        assertEquals(GrammaticalFrame.PragmaticAction.INQUIRY, frame1.action());
        assertFalse(frame1.requiresConditionTree());

        // Câu 2: Tân ngữ là Nghỉ phép (đối tượng cá nhân SELF) -> INQUIRY về thủ tục/số phép cá nhân, không lọc tập thể
        assertEquals(GrammaticalFrame.SubjectRole.INDIVIDUAL_SELF, frame2.subjectRole());
        assertEquals(GrammaticalFrame.PragmaticAction.INQUIRY, frame2.action());
        assertFalse(frame2.requiresConditionTree());
    }
}
