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
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.chatbot.engine.tool.*;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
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
    private User salesMgr;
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

    private OrganizationGraphService graphService;
    private OrgGraphInspectTool graphInspectTool;
    private OrgGraphTraceTool graphTraceTool;
    private AttendanceQueryTool attendanceTool;
    private PayrollQueryTool payrollTool;
    private PolicySearchTool policySearchTool;
    private UnifiedAgentOrchestrator orchestrator;
    private ChatModelClient mockClient;

    @BeforeEach
    void setUp() {
        JobTitle mgrTitle = JobTitle.builder().id(2L).titleCode("MANAGER").titleName("Trưởng phòng").defaultRole("ROLE_MANAGER").build();
        JobTitle staffTitle = JobTitle.builder().id(3L).titleCode("STAFF").titleName("Nhân viên").defaultRole("ROLE_EMPLOYEE").build();

        hqBranch = Branch.builder().id(1L).branchCode("TSC").branchName("Trụ sở chính")
                .address("Tầng 10, Tòa nhà Keangnam Landmark 72, Hà Nội").isHeadquarters(true).radiusMeters(100.0).build();
        hnBranch = Branch.builder().id(4L).branchCode("CNHN").branchName("Chi nhánh Hà Nội")
                .address("Số 1 Đại Cồ Việt, Hai Bà Trưng, Hà Nội").isHeadquarters(false).radiusMeters(100.0).build();

        ceoUser = User.builder().id(1L).fullName("Nguyễn Minh Anh").email("ceo@demo.local").role("ROLE_ADMIN")
                .bankName("Vietcombank").branch(hqBranch).build();
        hrMgr = User.builder().id(2L).fullName("Đặng Hồng Nhung").email("nhung.dh@demo.local").role("ROLE_MANAGER")
                .jobTitleEntity(mgrTitle).bankName("Techcombank").branch(hqBranch).build();
        salesMgr = User.builder().id(3L).fullName("Trần Quốc Bảo").email("manager.hn@demo.local").role("ROLE_MANAGER")
                .jobTitleEntity(mgrTitle).bankName("ACB").branch(hnBranch).build();
        employee = User.builder().id(4L).fullName("Vũ Ngọc Mai").email("employee.hn@demo.local").role("ROLE_EMPLOYEE")
                .jobTitleEntity(staffTitle).bankName("BIDV").branch(hqBranch).build();

        hrDept = Department.builder().id(11L).departmentCode("HN-HR").departmentName("Phòng Nhân sự")
                .description("Quản trị nhân lực, chấm công và chế độ phúc lợi").branch(hqBranch).manager(hrMgr).build();
        accDept = Department.builder().id(12L).departmentCode("HN-ACC").departmentName("Phòng Kế toán - Tài chính")
                .description("Quản trị dòng tiền và tính lương").branch(hqBranch).build();
        salesDept = Department.builder().id(13L).departmentCode("HN-SALES").departmentName("Phòng Kinh doanh")
                .description("Khai thác thị trường").branch(hnBranch).manager(salesMgr).build();

        hrMgr.setDepartmentEntity(hrDept);
        salesMgr.setDepartmentEntity(salesDept);
        employee.setDepartmentEntity(hrDept);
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

        when(userRepository.findAll()).thenReturn(List.of(ceoUser, hrMgr, salesMgr, employee));
        when(userRepository.findById(1L)).thenReturn(Optional.of(ceoUser));
        when(userRepository.findById(2L)).thenReturn(Optional.of(hrMgr));
        when(userRepository.findById(3L)).thenReturn(Optional.of(salesMgr));
        when(userRepository.findById(4L)).thenReturn(Optional.of(employee));
        when(departmentRepository.findAll()).thenReturn(List.of(hrDept, accDept, salesDept));
        when(branchRepository.findAll()).thenReturn(List.of(hqBranch, hnBranch));
        when(branchRepository.findById(1L)).thenReturn(Optional.of(hqBranch));
        when(branchRepository.findById(4L)).thenReturn(Optional.of(hnBranch));

        ChatbotQuerySupport support = new ChatbotQuerySupport(new ObjectMapper());
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(support, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(support, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(support, "conversationEntityMemory", memory);

        graphService = new OrganizationGraphService(support);
        ReflectionTestUtils.setField(graphService, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(graphService, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(graphService, "userRepository", userRepository);
        ReflectionTestUtils.setField(graphService, "policyRepository", policyRepository);

        graphInspectTool = new OrgGraphInspectTool(graphService, support);
        ReflectionTestUtils.setField(graphInspectTool, "userRepository", userRepository);

        graphTraceTool = new OrgGraphTraceTool(graphService, support);

        attendanceTool = new AttendanceQueryTool(support);
        ReflectionTestUtils.setField(attendanceTool, "attendanceRepository", attendanceRepository);

        payrollTool = new PayrollQueryTool(support);
        ReflectionTestUtils.setField(payrollTool, "contractSalaryVersionRepository", salaryVersionRepository);
        when(salaryVersionRepository.findEffectiveApproved(eq(4L), any(LocalDate.class)))
                .thenReturn(List.of(ContractSalaryVersion.builder().userId(4L).baseSalary(BigDecimal.valueOf(18000000)).build()));

        policySearchTool = new PolicySearchTool();
        ReflectionTestUtils.setField(policySearchTool, "embeddingService", embeddingService);
        ReflectionTestUtils.setField(policySearchTool, "policyRepository", policyRepository);

        ChatbotToolRegistry registry = new ChatbotToolRegistry(
                List.of(graphInspectTool, graphTraceTool, attendanceTool, payrollTool, policySearchTool));
        orchestrator = new UnifiedAgentOrchestrator(registry);
        mockClient = mock(ChatModelClient.class);
        when(mockClient.isAvailable()).thenReturn(true);
        orchestrator.setOverrideChatClient(mockClient);
        ReflectionTestUtils.setField(orchestrator, "conversationEntityMemory", memory);
        ReflectionTestUtils.setField(orchestrator, "organizationGraphService", graphService);
    }

    @Test
    @DisplayName("1. OrgGraphInspectTool: Soi BRANCH trả kèm toàn bộ phòng ban trực thuộc (inEdges) và lọc giao (branchName + jobTitle)")
    void shouldInspectBranchWithIncomingDepartmentsAndFilterGraphIntersection() throws Exception {
        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String branchJson = graphInspectTool.execute(ctx, Map.of("type", "BRANCH", "name", "Trụ sở chính"));
        var branchNode = new ObjectMapper().readTree(branchJson);
        assertEquals("OK", branchNode.get("status").asText());
        assertEquals(1, branchNode.get("matchedNodeCount").asInt());
        assertEquals("BRANCH:1", branchNode.get("nodes").get(0).get("nodeId").asText());
        assertEquals(2, branchNode.get("nodes").get(0).get("incoming").get("BELONGS_TO").size());

        // Giao tập đỉnh: Trưởng phòng thuộc Trụ sở chính -> chỉ ra Đặng Hồng Nhung (không lẫn Trần Quốc Bảo ở Chi nhánh Hà Nội)
        String mgrJson = graphInspectTool.execute(ctx, Map.of(
                "type", "USER",
                "branchName", "Trụ sở chính",
                "jobTitle", "Trưởng phòng"
        ));
        var mgrNode = new ObjectMapper().readTree(mgrJson);
        assertEquals(1, mgrNode.get("matchedNodeCount").asInt());
        assertEquals("USER:2", mgrNode.get("nodes").get(0).get("nodeId").asText());
        assertTrue(mgrNode.get("nodes").get(0).get("scopedRole").asText().contains("Phòng Nhân sự"));
    }

    @Test
    @DisplayName("2. OrgGraphTraceTool: BFS kiểm tra quyền duyệt nghỉ phép -> phát hiện Trần Quốc Bảo KHÔNG phải quản lý trực tiếp của Vũ Ngọc Mai (quản lý thật là Đặng Hồng Nhung)")
    void shouldTraceRelationAndDetectNonDirectManagerAccurately() throws Exception {
        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String json = graphTraceTool.execute(ctx, Map.of(
                "fromSelf", true,
                "toName", "Trần Quốc Bảo"
        ));
        var node = new ObjectMapper().readTree(json);
        assertEquals("OK", node.get("status").asText());
        assertFalse(node.get("isDirectLineManager").asBoolean());
        assertFalse(node.get("sameDepartment").asBoolean());
        assertFalse(node.get("sameBranch").asBoolean());
        assertEquals("Đặng Hồng Nhung", node.get("actualLineManagerOfFrom").get("name").asText());
        assertEquals("nhung.dh@demo.local", node.get("actualLineManagerOfFrom").get("email").asText());
        assertTrue(node.get("approvalAuthority").asText().startsWith("KHÔNG:"),
                "Phải kết luận dứt khoát KHÔNG liên hệ người không phải quản lý trực tiếp");
    }

    @Test
    @DisplayName("3. AttendanceQueryTool: Khoảng ngày ISO 2026-11-01..2026-11-26 trả tổng hợp (LATE + LATE_AND_EARLY_LEAVE) & chi tiết từng ngày, không có field count gây nhầm")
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
                Date.valueOf("2026-11-01"), Date.valueOf("2026-11-26"), List.of(4L)))
                .thenReturn(List.of(onTime, lateDay));

        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String json = attendanceTool.execute(ctx, Map.of(
                "self", true,
                "startDate", "2026-11-01",
                "endDate", "2026-11-26"
        ));
        var node = new ObjectMapper().readTree(json);
        assertEquals("OK", node.get("status").asText());
        assertNull(node.get("count"));
        assertEquals(2, node.get("summary").get("workingDays").asInt());
        assertEquals(1, node.get("summary").get("lateCount").asInt());
        assertEquals(1, node.get("summary").get("earlyLeaveCount").asInt());
        assertEquals(2, node.get("records").size());
    }

    @Test
    @DisplayName("4. RBAC & Zero-Oracle: Chặn xem lương người khác qua userName, cho xem bản thân và ẩn thông tin ngân hàng người khác trên Graph")
    void shouldEnforceHardRbacOnPayrollAndGraphPrivateFields() throws Exception {
        when(dataScopeService.canAccessUser(eq(1L), anyString())).thenReturn(false);

        ToolExecutionContext deniedCtx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String deniedJson = payrollTool.execute(deniedCtx, Map.of("userName", "Nguyễn Minh Anh", "month", 11, "year", 2026));
        assertTrue(deniedJson.contains("PERMISSION_DENIED"), deniedJson);
        assertTrue(deniedCtx.isHardPermissionDeniedOnly());

        ToolExecutionContext selfCtx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String selfJson = payrollTool.execute(selfCtx, Map.of("self", true, "month", 11, "year", 2026));
        assertTrue(selfJson.contains("18000000"), selfJson);

        ToolExecutionContext dirCtx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        String dirJson = graphInspectTool.execute(dirCtx, Map.of("type", "USER", "name", "Nguyễn Minh Anh"));
        assertTrue(dirJson.contains("ceo@demo.local"));
        assertFalse(dirJson.contains("Vietcombank"), "Không được lộ thông tin ngân hàng cá nhân của người khác");

        // Zero-Oracle short-circuit trong Orchestrator
        when(mockClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("c1", PayrollQueryTool.TOOL_NAME, Map.of("userName", "Nguyễn Minh Anh", "month", 11, "year", 2026))
                )));
        Optional<ChatResponse> resp = orchestrator.runLoop("lương của Nguyễn Minh Anh bao nhiêu", employee, Set.of(), null);
        assertTrue(resp.isPresent());
        assertTrue(resp.get().getReply().contains("không có quyền"));
        verify(mockClient, times(1)).generateWithTools(anyString(), anyList(), anyList());
    }

    @Test
    @DisplayName("5. Ego-Subgraph & Multi-turn Context & Policy RAG: Nạp Ego-Subgraph của currentUser + ConversationContextGraph + sources từ search_policy")
    void shouldInjectEgoSubgraphEntityGraphAndCollectPolicySources() {
        // Lượt 1: soi Phòng Nhân sự -> tự động lưu DEPARTMENT#11 vào ConversationContextGraph
        graphInspectTool.execute(new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null),
                Map.of("type", "DEPARTMENT", "name", "Phòng Nhân sự"));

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
        String sysPrompt = sysPromptCaptor.getValue();
        assertTrue(sysPrompt.contains("Mốc lịch chuẩn:"),
                "System prompt phải nạp sẵn mốc lịch Thứ Hai..Chủ Nhật do Java tính chuẩn");
        assertTrue(sysPrompt.contains("USER:4 --[REPORTS_TO]--> USER:2 (Đặng Hồng Nhung"),
                "System prompt phải nạp sẵn Ego-Subgraph gắn chặt quản lý trực tiếp của currentUser");
        assertTrue(sysPrompt.contains("DEPARTMENT#11 (Phòng Nhân sự)"),
                "Prompt lượt sau phải chứa thực thể đã lưu trong ConversationContextGraph");
    }

    @Test
    @DisplayName("6. OrganizationGraphService Cache Invalidation: Gọi invalidate() làm tươi ngay lập tức khi dữ liệu DB thay đổi")
    void shouldRefreshSnapshotImmediatelyOnInvalidate() {
        var first = graphService.getSnapshot();
        assertEquals(2, first.getNodesByType("BRANCH").size());

        Branch dnBranch = Branch.builder().id(5L).branchCode("CNDN").branchName("Chi nhánh Đà Nẵng")
                .address("Đà Nẵng").isHeadquarters(false).build();
        when(branchRepository.findAll()).thenReturn(List.of(hqBranch, hnBranch, dnBranch));

        graphService.invalidate();
        var second = graphService.getSnapshot();
        assertEquals(3, second.getNodesByType("BRANCH").size());
        assertNotNull(second.getNode("BRANCH:5"));
    }

    @Test
    @DisplayName("7. Blackboard & DomainContextCoordinator: query_attendance trống ngày công tự liên kết SCHEDULE & LEAVE qua Blackboard và tái dùng cache không query lặp")
    void shouldEnrichCrossDomainContextViaBlackboardAndReuseCache() throws Exception {
        UserShiftScheduleRepository scheduleRepo = mock(UserShiftScheduleRepository.class);
        EmployeeRequestRepository leaveRepo = mock(EmployeeRequestRepository.class);
        when(scheduleRepo.findByUserIdAndScheduleDateBetween(eq(4L), any(), any())).thenReturn(List.of());
        when(leaveRepo.findByRequestTypeInAndUserIdOrderByCreatedAtDesc(any(), eq(4L))).thenReturn(List.of());
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), eq(List.of(4L)))).thenReturn(List.of());

        ChatbotQuerySupport support = new ChatbotQuerySupport(new ObjectMapper());
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "dataScopeService", dataScopeService);

        ScheduleQueryTool scheduleTool = new ScheduleQueryTool(support);
        ReflectionTestUtils.setField(scheduleTool, "userShiftScheduleRepository", scheduleRepo);
        LeaveQueryTool leaveTool = new LeaveQueryTool(support);
        ReflectionTestUtils.setField(leaveTool, "employeeRequestRepository", leaveRepo);

        DomainContextCoordinator coordinator = new DomainContextCoordinator(
                List.of(scheduleTool, leaveTool, attendanceTool), support);
        ReflectionTestUtils.setField(attendanceTool, "domainContextCoordinator", coordinator);
        ReflectionTestUtils.setField(payrollTool, "domainContextCoordinator", coordinator);

        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(), null);
        // Truyền endDate=2026-11-30 (cuối tháng) -> AttendanceQueryTool phải tự kẹp về today=2026-11-26 và tạo causalSummary
        String firstJson = attendanceTool.execute(ctx, Map.of("self", true, "startDate", "2026-11-01", "endDate", "2026-11-30"));
        var node = new ObjectMapper().readTree(firstJson);
        assertEquals("2026-11-26", node.get("period").get("endDate").asText(), "Chấm công phải tự kẹp endDate tối đa đến today");
        assertEquals(0, node.get("linkedDomainContext").get("SCHEDULE").get("scheduledShiftDays").asInt());
        assertEquals(0, node.get("linkedDomainContext").get("LEAVE").get("approvedLeaveRequestsInPeriod").asInt());
        assertTrue(node.get("causalSummary").asText().contains("không có ca làm việc nào theo lịch"),
                "Phải có causalSummary nêu nguyên nhân (không có ca theo lịch) trước kết luận (0 lần đi muộn)");

        // Gọi lần 2 trong cùng ToolExecutionContext -> Blackboard hit, không query lại scheduleRepo/leaveRepo
        attendanceTool.execute(ctx, Map.of("self", true, "startDate", "2026-11-01", "endDate", "2026-11-26"));
        verify(scheduleRepo, times(1)).findByUserIdAndScheduleDateBetween(eq(4L), any(), any());
        verify(leaveRepo, times(1)).findByRequestTypeInAndUserIdOrderByCreatedAtDesc(any(), eq(4L));

        // PayrollQueryTool chỉ truyền {userId, month=11, year=2026} (khuôn cố định của PAYROLL),
        // Coordinator tự chiếu sang {userId, startDate=2026-11-01, endDate=2026-11-26} của ATTENDANCE!
        String payrollJson = payrollTool.execute(ctx, Map.of("self", true, "month", 11, "year", 2026));
        var payrollNode = new ObjectMapper().readTree(payrollJson);
        assertEquals("2026-11-01..2026-11-26", payrollNode.get("linkedDomainContext").get("ATTENDANCE").get("period").asText());
        assertEquals(0, payrollNode.get("linkedDomainContext").get("ATTENDANCE").get("workingDays").asInt());
    }

    @Test
    @DisplayName("8. Policy Catalog trên Graph & Thống kê Chấm công theo Phòng ban qua ResourceContext (không cache quyền theo lượt)")
    void shouldInspectPolicyCatalogOnGraphAndEnforceDepartmentScopeOnUnitAttendanceStats() throws Exception {
        Policy p1 = Policy.builder().id(1L).title("Quy chế Chấm công 2026").isActive(true)
                .visibility(PolicyVisibility.PUBLIC).effectiveFrom(LocalDate.of(2026, 11, 1)).build();
        Policy p2 = Policy.builder().id(2L).title("Quy chế Nội bộ Ban Giám đốc").isActive(true)
                .visibility(PolicyVisibility.PUBLIC).effectiveFrom(LocalDate.of(2026, 11, 5)).build();
        when(policyRepository.findAll()).thenReturn(List.of(p1, p2));
        graphService.invalidate();

        // Nhân viên chỉ được cấp quyền xem policyId=1 -> org_graph_inspect(type="POLICY") chỉ trả 1 quy chế
        ToolExecutionContext policyCtx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(1L), null);
        String policyJson = graphInspectTool.execute(policyCtx, Map.of("type", "POLICY"));
        var policyNode = new ObjectMapper().readTree(policyJson);
        assertEquals("OK", policyNode.get("status").asText());
        assertEquals(1, policyNode.get("matchedNodeCount").asInt());
        assertEquals("Quy chế Chấm công 2026", policyNode.get("nodes").get(0).get("name").asText());

        // Nhân viên thường hỏi thống kê chấm công cả Phòng Nhân sự (departmentId=11) -> bị chặn qua canAccessDepartment
        when(dataScopeService.canAccessDepartment(11L, "attendance:read")).thenReturn(false);
        ToolExecutionContext deniedUnitCtx = new ToolExecutionContext(employee, LocalDate.of(2026, 11, 26), Set.of(1L), null);
        String deniedUnitJson = attendanceTool.execute(deniedUnitCtx,
                Map.of("departmentId", 11, "startDate", "2026-11-01", "endDate", "2026-11-26"));
        assertTrue(deniedUnitJson.contains("PERMISSION_DENIED"), deniedUnitJson);

        // Trưởng phòng Nhân sự (hrMgr) có quyền canAccessDepartment(11L, "attendance:read") -> trả thống kê cả phòng
        when(dataScopeService.canAccessDepartment(11L, "attendance:read")).thenReturn(true);
        ToolExecutionContext mgrUnitCtx = new ToolExecutionContext(hrMgr, LocalDate.of(2026, 11, 26), Set.of(1L, 2L), null);
        String okUnitJson = attendanceTool.execute(mgrUnitCtx,
                Map.of("departmentId", 11, "startDate", "2026-11-01", "endDate", "2026-11-26"));
        var unitNode = new ObjectMapper().readTree(okUnitJson);
        assertEquals("OK", unitNode.get("status").asText());
        assertEquals(2, unitNode.get("unitSummary").get("totalEmployees").asInt());
    }

    @Test
    @DisplayName("9. ActionContract.evaluatePrerequisites: Duyệt DAG bắc cầu trên Blackboard (SCHEDULE -> LEAVE -> ATTENDANCE -> PAYROLL) không cần hardcode ACTION_* vào enrichesDomains")
    void shouldEvaluateActionContractPrerequisitesViaTransitiveCausalBlackboard() {
        var scheduleRepo = mock(com.attendance.module.schedule.repository.UserShiftScheduleRepository.class);
        var leaveRepo = mock(com.attendance.module.leave.repository.EmployeeRequestRepository.class);
        ChatbotQuerySupport support = new ChatbotQuerySupport(new ObjectMapper());
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "dataScopeService", dataScopeService);

        ScheduleQueryTool scheduleTool = new ScheduleQueryTool(support);
        ReflectionTestUtils.setField(scheduleTool, "userShiftScheduleRepository", scheduleRepo);
        LeaveQueryTool leaveTool = new LeaveQueryTool(support);
        ReflectionTestUtils.setField(leaveTool, "employeeRequestRepository", leaveRepo);

        var coordinator = new com.attendance.module.chatbot.engine.tool.DomainContextCoordinator(
                List.of(scheduleTool, leaveTool, attendanceTool, payrollTool), support);

        var explanationContract = new com.attendance.module.chatbot.engine.action.contract.AttendanceExplanationContract(coordinator);
        var shiftChangeContract = new com.attendance.module.chatbot.engine.action.contract.ShiftChangeRequestContract(coordinator);

        // Case 1: Ngày 2026-11-15 nhân viên không có ca làm việc (scheduledShiftDays == 0)
        // -> Đơn giải trình trả NO_ACTION_NEEDED; Đơn đổi ca trả FATAL_GUARD_REJECTED
        when(scheduleRepo.findByUserIdAndScheduleDateBetween(eq(4L), any(), any())).thenReturn(List.of());
        when(leaveRepo.findByRequestTypeInAndUserIdOrderByCreatedAtDesc(any(), eq(4L))).thenReturn(List.of());

        var expNoShift = explanationContract.evaluatePrerequisites(employee,
                Map.of("attendanceDate", "2026-11-15", "reason", "Quên chấm công"));
        assertTrue(expNoShift.noActionNeeded(), "Ngày không có ca không cần tạo đơn giải trình");
        assertTrue(expNoShift.advisoryFactText().contains("chưa được phân công ca làm việc"));

        var shiftNoBase = shiftChangeContract.evaluatePrerequisites(employee,
                Map.of("targetDate", "2026-11-15", "requestedShift", "Ca Chiều"));
        assertFalse(shiftNoBase.valid(), "Ngày chưa có ca gốc không thể tạo đơn xin đổi ca");

        // Case 2: Ngày 2026-11-16 có ca Hành chính và đã chấm công Đúng giờ đủ giờ vào/ra -> Đơn giải trình trả NO_ACTION_NEEDED
        var shiftEntity = new com.attendance.module.schedule.model.Shift();
        shiftEntity.setShiftName("Ca Hành chính");
        var schedRow = new com.attendance.module.schedule.model.UserShiftSchedule();
        schedRow.setScheduleDate(java.sql.Date.valueOf("2026-11-16"));
        schedRow.setShift(shiftEntity);
        when(scheduleRepo.findByUserIdAndScheduleDateBetween(eq(4L),
                eq(java.sql.Date.valueOf("2026-11-16")), eq(java.sql.Date.valueOf("2026-11-16"))))
                .thenReturn(List.of(schedRow));

        var onTimeAtt = new com.attendance.module.attendance.model.Attendance();
        onTimeAtt.setDate(java.sql.Date.valueOf("2026-11-16"));
        onTimeAtt.setStatus(com.attendance.enums.AttendanceStatus.ON_TIME);
        onTimeAtt.setCheckInTime(java.sql.Timestamp.valueOf("2026-11-16 07:55:00"));
        onTimeAtt.setCheckOutTime(java.sql.Timestamp.valueOf("2026-11-16 17:35:00"));
        when(attendanceRepository.findByDateBetweenAndUserIdIn(
                eq(java.sql.Date.valueOf("2026-11-16")), eq(java.sql.Date.valueOf("2026-11-16")), eq(List.of(4L))))
                .thenReturn(List.of(onTimeAtt));

        var expOnTime = explanationContract.evaluatePrerequisites(employee,
                Map.of("attendanceDate", "2026-11-16", "reason", "Kiểm tra lại công"));
        assertTrue(expOnTime.noActionNeeded(), "Đã chấm công đúng giờ đầy đủ thì không cần gửi đơn giải trình");
    }

    @Test
    @DisplayName("10. Plan-before-Execute Guard (Cách A): Chặn propose_api_action nếu chưa gọi Read Tools kiểm tra lịch/phép thật trong DB")
    void shouldEnforcePlanBeforeExecuteGuardForProposeApiAction() {
        ToolCall proposeLeave = new ToolCall(
                "c1",
                "propose_api_action",
                Map.of("operationId", "create_leave_or_overtime_request",
                        "payload", Map.of("startDate", "2026-12-20", "reason", "Đi khám"))
        );
        Set<String> available = Set.of("query_schedule", "query_leave", "propose_api_action");

        String blocked = UnifiedAgentOrchestrator.checkPlanBeforeExecuteGuard(proposeLeave, Set.of(), available);
        assertNotNull(blocked, "Phải chặn nếu chưa gọi query_schedule và query_leave");
        assertTrue(blocked.startsWith("PLAN_GUARD:"));
        assertTrue(blocked.contains("query_schedule"));
        assertTrue(blocked.contains("query_leave"));

        String stillBlocked = UnifiedAgentOrchestrator.checkPlanBeforeExecuteGuard(
                proposeLeave, Set.of("query_schedule"), available);
        assertNotNull(stillBlocked, "Vẫn phải chặn nếu mới gọi query_schedule mà chưa gọi query_leave");
        assertTrue(stillBlocked.contains("query_leave"));

        String allowed = UnifiedAgentOrchestrator.checkPlanBeforeExecuteGuard(
                proposeLeave, Set.of("query_schedule", "query_leave"), available);
        assertNull(allowed, "Khi đã gọi đủ query_schedule + query_leave thì phải cho phép propose_api_action");

        ToolCall updateContact = new ToolCall(
                "c2",
                "propose_api_action",
                Map.of("operationId", "update_own_contact", "payload", Map.of("phone", "0901234567"))
        );
        assertNull(UnifiedAgentOrchestrator.checkPlanBeforeExecuteGuard(updateContact, Set.of(), available),
                "Cập nhật liên hệ cá nhân không bắt buộc đọc lịch/phép");
    }
}
