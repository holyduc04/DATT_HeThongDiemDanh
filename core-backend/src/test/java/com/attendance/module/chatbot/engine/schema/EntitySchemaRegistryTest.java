package com.attendance.module.chatbot.engine.schema;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.subject.EntityType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

class EntitySchemaRegistryTest {

    private BranchRepository branchRepository;
    private DepartmentRepository departmentRepository;
    private UserRepository userRepository;
    private DataScopeService dataScopeService;
    private EntitySchemaRegistry registry;

    private Branch tscBranch;
    private Department itDept;
    private User normalUser;
    private User managerUser;

    @BeforeEach
    void setUp() {
        branchRepository = Mockito.mock(BranchRepository.class);
        departmentRepository = Mockito.mock(DepartmentRepository.class);
        userRepository = Mockito.mock(UserRepository.class);
        dataScopeService = Mockito.mock(DataScopeService.class);

        managerUser = User.builder()
                .id(1L)
                .fullName("Nguyễn Minh Anh")
                .email("ceo@demo.local")
                .role("ROLE_DIRECTOR")
                .jobTitle("Tổng Giám Đốc")
                .phoneNumber("0912345678")
                .build();

        tscBranch = Branch.builder()
                .id(100L)
                .branchCode("TSC")
                .branchName("Trụ sở chính")
                .address("Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội")
                .radiusMeters(150.0)
                .isHeadquarters(true)
                .manager(managerUser)
                .build();

        itDept = Department.builder()
                .id(200L)
                .departmentCode("CNTT")
                .departmentName("Phòng Công Nghệ Thông Tin")
                .description("Phòng phát triển hạ tầng và phần mềm")
                .branch(tscBranch)
                .manager(managerUser)
                .build();

        normalUser = User.builder()
                .id(2L)
                .fullName("Vũ Ngọc Mai")
                .email("employee.hn@demo.local")
                .role("ROLE_EMPLOYEE")
                .jobTitle("Chuyên viên Kinh doanh")
                .branch(tscBranch)
                .departmentEntity(itDept)
                .phoneNumber("0987654321")
                .build();

        when(branchRepository.findById(100L)).thenReturn(Optional.of(tscBranch));
        when(departmentRepository.findById(200L)).thenReturn(Optional.of(itDept));
        when(userRepository.findById(1L)).thenReturn(Optional.of(managerUser));
        when(userRepository.findById(2L)).thenReturn(Optional.of(normalUser));

        registry = new EntitySchemaRegistry(branchRepository, departmentRepository, userRepository, dataScopeService);
        registry.init();
    }

    @Test
    @DisplayName("Registry quét và nạp đầy đủ annotation @EntitySchema và @SchemaField cho toàn bộ các miền nghiệp vụ")
    void testRegistryInitialization() {
        var branchSchema = registry.getSchema(EntityType.BRANCH);
        assertNotNull(branchSchema);
        assertEquals("Chi nhánh / Trụ sở", branchSchema.getTypeName());
        assertNotNull(branchSchema.getField("address"));
        assertNotNull(branchSchema.getField("branchCode"));
        assertNotNull(branchSchema.getField("manager"));

        var deptSchema = registry.getSchema(EntityType.DEPARTMENT);
        assertNotNull(deptSchema);
        assertNotNull(deptSchema.getField("departmentName"));
        assertNotNull(deptSchema.getField("branch"));

        var userSchema = registry.getSchema(EntityType.USER);
        assertNotNull(userSchema);
        assertNotNull(userSchema.getField("fullName"));
        assertNull(userSchema.getField("baseSalary"));
        assertNotNull(userSchema.getField("phoneNumber"));
        assertFalse(userSchema.getField("phoneNumber").isPublic());

        var shiftSchema = registry.getSchema(EntityType.SHIFT);
        assertNotNull(shiftSchema);
        assertEquals("Ca làm việc", shiftSchema.getTypeName());
        assertNotNull(shiftSchema.getField("startTime"));
        assertNotNull(shiftSchema.getField("endTime"));
        assertNotNull(shiftSchema.getField("breakStartTime"));

        var leaveTypeSchema = registry.getSchema(EntityType.LEAVE_TYPE);
        assertNotNull(leaveTypeSchema);
        assertEquals("Chế độ nghỉ phép", leaveTypeSchema.getTypeName());
        assertNotNull(leaveTypeSchema.getField("isPaid"));
        assertNotNull(leaveTypeSchema.getField("maxDaysAllowed"));

        var policySchema = registry.getSchema(EntityType.POLICY);
        assertNotNull(policySchema);
        assertNotNull(policySchema.getField("title"));
        assertNotNull(policySchema.getField("summary"));

        var jobTitleSchema = registry.getSchema(EntityType.JOB_TITLE);
        assertNotNull(jobTitleSchema);
        assertNotNull(jobTitleSchema.getField("titleName"));
        assertNotNull(jobTitleSchema.getField("description"));

        var alpSchema = registry.getSchema(EntityType.ANNUAL_LEAVE_PERIOD);
        assertNotNull(alpSchema);
        assertNotNull(alpSchema.getField("leaveYear"));
        assertNotNull(alpSchema.getField("grantedDays"));
    }

    @Test
    @DisplayName("Khớp trường thuộc tính theo ngôn ngữ tự nhiên (Field Matching) đa miền")
    void testFieldMatching() {
        var addrField = registry.matchField(EntityType.BRANCH, "cho tôi xin địa chỉ của TSC ở đâu");
        assertTrue(addrField.isPresent());
        assertEquals("address", addrField.get().getFieldName());

        var radiusField = registry.matchField(EntityType.BRANCH, "bán kính chấm công là bao nhiêu mét");
        assertTrue(radiusField.isPresent());
        assertEquals("radiusMeters", radiusField.get().getFieldName());

        var phoneField = registry.matchField(EntityType.USER, "số điện thoại cá nhân của tôi");
        assertTrue(phoneField.isPresent());
        assertEquals("phoneNumber", phoneField.get().getFieldName());

        var shiftStartField = registry.matchField(EntityType.SHIFT, "ca sáng vào lúc mấy giờ");
        assertTrue(shiftStartField.isPresent());
        assertEquals("startTime", shiftStartField.get().getFieldName());

        var breakStartField = registry.matchField(EntityType.SHIFT, "giờ nghỉ trưa từ mấy giờ");
        assertTrue(breakStartField.isPresent());
        assertEquals("breakStartTime", breakStartField.get().getFieldName());

        var leaveDaysField = registry.matchField(EntityType.LEAVE_TYPE, "nghỉ kết hôn được mấy ngày");
        assertTrue(leaveDaysField.isPresent());
        assertEquals("maxDaysAllowed", leaveDaysField.get().getFieldName());

        var leavePaidField = registry.matchField(EntityType.LEAVE_TYPE, "nghỉ ốm có được trả lương không");
        assertTrue(leavePaidField.isPresent());
        assertEquals("isPaid", leavePaidField.get().getFieldName());

        var policySummaryField = registry.matchField(EntityType.POLICY, "tóm tắt nội dung quy chế làm việc");
        assertTrue(policySummaryField.isPresent());
        assertEquals("summary", policySummaryField.get().getFieldName());
    }

    @Test
    @DisplayName("Kết xuất trả lời cho câu hỏi trường đơn lẻ (Single Field Answer)")
    void testRenderSingleFieldAnswer() {
        var addrField = registry.matchField(EntityType.BRANCH, "địa chỉ").orElseThrow();
        String answer = registry.renderSingleFieldAnswer(EntityType.BRANCH, 100L, addrField, normalUser);

        assertTrue(answer.contains("Địa chỉ"));
        assertTrue(answer.contains("Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội"));
    }

    @Test
    @DisplayName("Kết xuất thông tin thực thể đầy đủ theo Schema")
    void testRenderEntityDetail() {
        String detail = registry.renderEntityDetail(EntityType.BRANCH, 100L, null, normalUser);

        assertTrue(detail.contains("Chi nhánh / Trụ sở"));
        assertTrue(detail.contains("TSC"));
        assertTrue(detail.contains("Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội"));
        assertTrue(detail.contains("Nguyễn Minh Anh"));
    }

    @Test
    @DisplayName("Bảo vệ trường riêng tư (Private fields) khi người dùng không có quyền")
    void testProtectedFieldMasking() {
        // User bình thường (ID=2) xem chi tiết User khác (ID=1)
        when(dataScopeService.canAccessUser(1L, "user:read_sensitive")).thenReturn(false);

        String detail = registry.renderEntityDetail(EntityType.USER, 1L, null, normalUser);
        assertFalse(detail.contains("0912345678"));
        assertTrue(detail.contains("Dữ liệu được bảo mật theo chính sách quyền hạn"));
    }
}
