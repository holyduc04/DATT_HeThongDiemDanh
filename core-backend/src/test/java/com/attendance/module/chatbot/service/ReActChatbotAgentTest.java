package com.attendance.module.chatbot.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.JobTitle;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.tool.*;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReActChatbotAgentTest {

    private Branch hqBranch;
    private Branch hnBranch;
    private Department hrDept;
    private Department accDept;
    private Department salesDept;
    private User ceoUser;
    private User hrMgr;
    private User employee;

    private UserRepository userRepository;
    private DepartmentRepository departmentRepository;
    private BranchRepository branchRepository;
    private AttendanceRepository attendanceRepository;
    private ContractSalaryVersionRepository salaryVersionRepository;
    private DataScopeService dataScopeService;
    private PolicyEmbeddingService embeddingService;
    private PolicyRepository policyRepository;
    private ConversationEntityMemory memory;

    private OrganizationQueryTool orgTool;
    private EmployeeQueryTool empTool;
    private AttendanceQueryTool attendanceTool;
    private PayrollQueryTool payrollTool;
    private PolicySearchTool policySearchTool;
    private UnifiedAgentOrchestrator orchestrator;
    private ChatModelClient mockClient;

    @BeforeEach
    void setUp() {
        JobTitle mgrTitle = JobTitle.builder().titleCode("MANAGER").titleName("Trưởng phòng").defaultRole("ROLE_MANAGER").build();
        JobTitle staffTitle = JobTitle.builder().titleCode("STAFF").titleName("Nhân viên").defaultRole("ROLE_EMPLOYEE").build();

        hqBranch = Branch.builder().id(1L).branchCode("TSC").branchName("Trụ sở chính")
                .address("Tầng 10, Tòa nhà Keangnam Landmark 72, Hà Nội").isHeadquarters(true).radiusMeters(100.0).build();
        hnBranch = Branch.builder().id(2L).branchCode("HN").branchName("Chi nhánh Hà Nội")
                .address("25 Lý Thường Kiệt, Hà Nội").isHeadquarters(false).radiusMeters(100.0).build();

        ceoUser = User.builder().id(1L).fullName("Nguyễn Minh Anh").email("ceo@demo.local").role("ROLE_ADMIN")
                .bankName("Vietcombank").baseSalary(50000000L).branch(hqBranch).build();
        hrMgr = User.builder().id(2L).fullName("Đặng Hồng Nhung").email("nhung.dh@demo.local").role("ROLE_MANAGER")
                .jobTitleEntity(mgrTitle).bankName("Techcombank").baseSalary(25000000L).branch(hqBranch).build();
        employee = User.builder().id(3L).fullName("Vũ Ngọc Mai").email("employee.hn@demo.local").role("ROLE_EMPLOYEE")
                .jobTitleEntity(staffTitle).bankName("BIDV").baseSalary(18000000L).branch(hnBranch).build();

        hrDept = Department.builder().id(11L).departmentCode("HN-HR").departmentName("Phòng Nhân sự")
                .description("Quản trị nhân lực, chấm công và chế độ phúc lợi").branch(hqBranch).manager(hrMgr).build();
        accDept = Department.builder().id(12L).departmentCode("HN-ACC").departmentName("Phòng Kế toán - Tài chính")
                .description("Quản trị dòng tiền và tính lương").branch(hqBranch).build();
        salesDept = Department.builder().id(13L).departmentCode("HN-SALES").departmentName("Phòng Kinh doanh")
                .description("Khai thác thị trường").branch(hnBranch).build();

        hrMgr.setDepartmentEntity(hrDept);
        employee.setDepartmentEntity(salesDept);
        hqBranch.setManager(ceoUser);

        userRepository = mock(UserRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        branchRepository = mock(BranchRepository.class);
        attendanceRepository = mock(AttendanceRepository.class);
        salaryVersionRepository = mock(ContractSalaryVersionRepository.class);
        dataScopeService = mock(DataScopeService.class);
        embeddingService = mock(PolicyEmbeddingService.class);
        policyRepository = mock(PolicyRepository.class);
        memory = new ConversationEntityMemory();

        when(userRepository.findAll()).thenReturn(List.of(ceoUser, hrMgr, employee));
        when(userRepository.findById(1L)).thenReturn(Optional.of(ceoUser));
        when(userRepository.findById(2L)).thenReturn(Optional.of(hrMgr));
        when(userRepository.findById(3L)).thenReturn(Optional.of(employee));
        when(departmentRepository.findAll()).thenReturn(List.of(hrDept, accDept, salesDept));
        when(branchRepository.findAll()).thenReturn(List.of(hqBranch, hnBranch));
        when(branchRepository.findById(1L)).thenReturn(Optional.of(hqBranch));
        when(branchRepository.findById(2L)).thenReturn(Optional.of(hnBranch));

        ChatbotQuerySupport support = new ChatbotQuerySupport(new ObjectMapper());
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(support, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(support, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(support, "conversationEntityMemory", memory);

        orgTool = new OrganizationQueryTool(support);
        ReflectionTestUtils.setField(orgTool, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(orgTool, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(orgTool, "userRepository", userRepository);

        empTool = new EmployeeQueryTool(support);
        ReflectionTestUtils.setField(empTool, "userRepository", userRepository);
        ReflectionTestUtils.setField(empTool, "branchRepository", branchRepository);

        attendanceTool = new AttendanceQueryTool(support);
        ReflectionTestUtils.setField(attendanceTool, "attendanceRepository", attendanceRepository);

        payrollTool = new PayrollQueryTool(support);
        ReflectionTestUtils.setField(payrollTool, "contractSalaryVersionRepository", salaryVersionRepository);

        policySearchTool = new PolicySearchTool();
        ReflectionTestUtils.setField(policySearchTool, "embeddingService", embeddingService);
        ReflectionTestUtils.setField(policySearchTool, "policyRepository", policyRepository);

        ChatbotToolRegistry registry = new ChatbotToolRegistry(
                List.of(orgTool, empTool, attendanceTool, payrollTool, policySearchTool));
        orchestrator = new UnifiedAgentOrchestrator(registry);
        mockClient = mock(ChatModelClient.class);
        when(mockClient.isAvailable()).thenReturn(true);
        orchestrator.setOverrideChatClient(mockClient);
        ReflectionTestUtils.setField(orchestrator, "conversationEntityMemory", memory);
    }

    @Test
    @DisplayName("1. OrganizationQueryTool: Lọc phòng ban theo Trụ sở chính trả đúng 2 phòng ban kèm khóa ngoại branchId")
    void shouldQueryDepartmentsByBranchHonestlyWithForeignKeys() throws Exception {
        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String json = orgTool.execute(ctx, Map.of(
                "entity", "DEPARTMENT",
                "branchName", "Trụ sở chính"
        ));
        var node = new ObjectMapper().readTree(json);
        assertEquals("OK", node.get("status").asText());
        assertEquals("DEPARTMENT", node.get("entity").asText());
        assertEquals(2, node.get("totalDepartments").asInt());
        assertEquals(1L, node.get("departments").get(0).get("branchId").asLong());
    }

    @Test
    @DisplayName("2. AttendanceQueryTool: Khoảng ngày ISO 2026-11-01..2026-11-26 trả đúng tổng hợp (gồm LATE + LATE_AND_EARLY_LEAVE) & chi tiết từng ngày, không có field count gây nhầm")
    void shouldQueryAttendanceByIsoDateRangeWithSummaryAndDailyRecords() throws Exception {
        Attendance onTime = Attendance.builder()
                .date(Date.valueOf("2026-11-02"))
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 2, 8, 0)))
                .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 2, 17, 30)))
                .build();
        Attendance lateDay = Attendance.builder()
                .date(Date.valueOf("2026-11-10"))
                .status(AttendanceStatus.LATE_AND_EARLY_LEAVE)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 10, 8, 25)))
                .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 10, 16, 45)))
                .build();
        when(attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf("2026-11-01"), Date.valueOf("2026-11-26"), List.of(3L)))
                .thenReturn(List.of(onTime, lateDay));

        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String json = attendanceTool.execute(ctx, Map.of(
                "self", true,
                "startDate", "2026-11-01",
                "endDate", "2026-11-26"
        ));
        var node = new ObjectMapper().readTree(json);
        assertEquals("OK", node.get("status").asText());
        assertNull(node.get("count"), "Không được trả field count dễ gây LLM nhầm với lateCount");
        assertEquals("2026-11-01", node.get("period").get("startDate").asText());
        assertEquals("2026-11-26", node.get("period").get("endDate").asText());
        assertEquals(2, node.get("summary").get("workingDays").asInt());
        assertEquals(1, node.get("summary").get("lateCount").asInt());
        assertEquals(1, node.get("summary").get("earlyLeaveCount").asInt());
        assertEquals(2, node.get("records").size());
        assertEquals("2026-11-10", node.get("records").get(1).get("date").asText());
    }

    @Test
    @DisplayName("3. PayrollQueryTool & EmployeeQueryTool RBAC: Chặn xem lương người khác (PERMISSION_DENIED), cho xem của bản thân và ẩn thông tin ngân hàng người khác")
    void shouldEnforceHardRbacOnPayrollAndPrivateEmployeeFields() throws Exception {
        when(dataScopeService.canAccessUser(eq(1L), anyString())).thenReturn(false);

        ToolExecutionContext deniedCtx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String deniedJson = payrollTool.execute(deniedCtx, Map.of("userName", "Nguyễn Minh Anh", "month", 11, "year", 2026));
        assertTrue(deniedJson.contains("PERMISSION_DENIED"), deniedJson);
        assertTrue(deniedCtx.isHardPermissionDeniedOnly());

        ToolExecutionContext selfCtx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String selfJson = payrollTool.execute(selfCtx, Map.of("self", true, "month", 11, "year", 2026));
        assertTrue(selfJson.contains("18000000"), selfJson);
        assertFalse(selfCtx.isHardPermissionDeniedOnly());

        // Danh bạ công khai của người khác: có email nhưng KHÔNG lộ thông tin ngân hàng
        ToolExecutionContext dirCtx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String dirJson = empTool.execute(dirCtx, Map.of("name", "Nguyễn Minh Anh"));
        assertTrue(dirJson.contains("ceo@demo.local"));
        assertFalse(dirJson.contains("Vietcombank"), "Không được lộ thông tin ngân hàng cá nhân của người khác");
    }

    @Test
    @DisplayName("4. ReAct 2 bước thật: Địa chỉ Phòng Nhân sự -> Step 0 query_organization(DEPARTMENT) -> Step 1 query_organization(BRANCH, id=1) -> Step 2 trả địa chỉ")
    void shouldExecuteTrueTwoStepReActLoopForDepartmentAddress() {
        when(mockClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("c1", OrganizationQueryTool.TOOL_NAME, Map.of(
                                "entity", "DEPARTMENT",
                                "name", "Phòng Hành chính Nhân sự"))
                )))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("c2", OrganizationQueryTool.TOOL_NAME, Map.of(
                                "entity", "BRANCH",
                                "id", 1))
                )))
                .thenReturn(new ModelTurnResult(
                        "Phòng Nhân sự thuộc Trụ sở chính, địa chỉ tại Tầng 10, Tòa nhà Keangnam Landmark 72, Hà Nội.",
                        List.of()
                ));

        Optional<ChatResponse> resp = orchestrator.runLoop("địa chỉ của phòng hành chính nhân sự", employee, Set.of(), null);
        assertTrue(resp.isPresent());
        assertTrue(resp.get().getReply().contains("Keangnam Landmark 72"), resp.get().getReply());
        verify(mockClient, times(3)).generateWithTools(anyString(), anyList(), anyList());
    }

    @Test
    @DisplayName("5. Zero-Oracle RBAC: Khi query_payroll trả PERMISSION_DENIED -> cắt ngắn ngay ở step 0, KHÔNG gọi LLM lần 2")
    void shouldShortCircuitImmediatelyOnHardPermissionDenied() {
        when(dataScopeService.canAccessUser(eq(1L), anyString())).thenReturn(false);
        when(mockClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("c1", PayrollQueryTool.TOOL_NAME, Map.of("userId", 1, "month", 11, "year", 2026))
                )));

        Optional<ChatResponse> resp = orchestrator.runLoop("lương của Nguyễn Minh Anh bao nhiêu", employee, Set.of(), null);
        assertTrue(resp.isPresent());
        assertTrue(resp.get().getReply().contains("không có quyền"), resp.get().getReply());
        verify(mockClient, times(1)).generateWithTools(anyString(), anyList(), anyList());
    }

    @Test
    @DisplayName("6. Multi-turn Context, Defensive Parsing & Policy RAG: Nạp ConversationContextGraph, bỏ qua id=0 / id đoán nhầm và thu thập sources")
    void shouldInjectEntityGraphHandleDefensiveIdsAndCollectPolicySources() throws Exception {
        // Bỏ qua id=0 mặc định trên BRANCH
        String branchJson = orgTool.execute(new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null),
                Map.of("entity", "BRANCH", "id", 0, "managerId", 0));
        assertEquals(2, new ObjectMapper().readTree(branchJson).get("totalBranches").asInt());

        // Chặn id=3 đoán nhầm khi name="Nguyễn Minh Anh"
        String empJson = empTool.execute(new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null),
                Map.of("id", 3, "name", "Nguyễn Minh Anh", "departmentId", 13));
        var empNode = new ObjectMapper().readTree(empJson);
        assertEquals(1L, empNode.get("employees").get(0).get("id").asLong());

        // Lượt 1: tra Phòng Nhân sự -> tự động lưu DEPARTMENT(id=11) vào ConversationContextGraph
        orgTool.execute(new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null),
                Map.of("entity", "DEPARTMENT", "name", "Phòng Nhân sự"));

        Policy policy = Policy.builder().id(1L).title("Quy chế 2026").isActive(true)
                .visibility(PolicyVisibility.PUBLIC).effectiveFrom(LocalDate.of(2026, 11, 1)).build();
        when(policyRepository.findAll()).thenReturn(List.of(policy));
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(policy));
        when(embeddingService.searchRelevantChunks(eq("phạt đi muộn"), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of(new PolicyEmbeddingService.ScoredChunk(
                        10L, 1L, "Điều 4", "Đi muộn", "Đi muộn quá 15 phút phạt 150.000 VNĐ", 0.91)));

        when(mockClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("p1", PolicySearchTool.TOOL_NAME, Map.of("query", "phạt đi muộn"))
                )))
                .thenReturn(new ModelTurnResult("Theo Quy chế 2026, đi muộn quá 15 phút phạt 150.000 VNĐ.", List.of()));

        AuthenticatedUserService authSvc = mock(AuthenticatedUserService.class);
        when(authSvc.getCurrentUser()).thenReturn(employee);
        PolicyChatService chatService = new PolicyChatService(policyRepository, authSvc, orchestrator);
        ReflectionTestUtils.setField(chatService, "conversationEntityMemory", memory);

        ChatResponse resp = chatService.chat(ChatRequest.builder().message("mức phạt đi muộn là bao nhiêu").build());
        assertFalse(resp.isFallback());
        assertTrue(resp.getReply().contains("150.000 VNĐ"));
        assertEquals(1, resp.getSources().size());

        ArgumentCaptor<String> sysPromptCaptor = ArgumentCaptor.forClass(String.class);
        verify(mockClient, atLeastOnce()).generateWithTools(sysPromptCaptor.capture(), anyList(), anyList());
        assertTrue(sysPromptCaptor.getValue().contains("DEPARTMENT#11 (Phòng Nhân sự)"),
                "Prompt lượt sau phải chứa thực thể kèm Typed Ref từ ConversationContextGraph");
        assertTrue(sysPromptCaptor.getValue().contains("branch -> BRANCH#1 (Trụ sở chính)"),
                "Prompt lượt sau phải chứa cạnh quan hệ cha-con từ ConversationContextGraph");
    }
}
