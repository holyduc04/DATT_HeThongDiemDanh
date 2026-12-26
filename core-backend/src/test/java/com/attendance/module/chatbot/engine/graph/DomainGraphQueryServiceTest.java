package com.attendance.module.chatbot.engine.graph;

import com.attendance.enums.PermissionGrantStatus;
import com.attendance.module.auth.model.*;
import com.attendance.module.auth.repository.*;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.tool.*;
import com.attendance.module.chatbot.service.UnifiedAgentOrchestrator;
import com.attendance.module.chatbot.service.client.AgentMessage;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("DomainGraphQueryService & Dynamic Permission Overlay Tests")
class DomainGraphQueryServiceTest {

    @Mock private BranchRepository branchRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private UserRepository userRepository;
    @Mock private PermissionGrantRepository permissionGrantRepository;
    @Mock private PolicySearchTool policySearchTool;
    @Mock private ScheduleQueryTool scheduleQueryTool;
    @Mock private AttendanceQueryTool attendanceQueryTool;
    @Mock private LeaveQueryTool leaveQueryTool;
    @Mock private PayrollQueryTool payrollQueryTool;

    private ObjectMapper objectMapper;
    private ChatbotQuerySupport support;
    private OrganizationGraphService graphService;
    private OrgGraphInspectTool orgGraphInspectTool;
    private OrgGraphTraceTool orgGraphTraceTool;
    private OrgDomainContributor orgDomainContributor;
    private PermissionDomainContributor permissionDomainContributor;
    private PolicyDomainContributor policyDomainContributor;
    private DomainContextCoordinator coordinator;
    private DomainGraphQueryService domainGraphQueryService;
    private DomainGraphQueryTool domainGraphQueryTool;

    private Branch hq;
    private Department hrDept;
    private Department techDept;
    private User director;
    private User hrManager;
    private User staff;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        support = new ChatbotQuerySupport(objectMapper);
        ReflectionTestUtils.setField(support, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(support, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "permissionGrantRepository", permissionGrantRepository);

        graphService = new OrganizationGraphService(support);
        ReflectionTestUtils.setField(graphService, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(graphService, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(graphService, "userRepository", userRepository);

        orgGraphInspectTool = new OrgGraphInspectTool(graphService, support);
        ReflectionTestUtils.setField(orgGraphInspectTool, "userRepository", userRepository);
        orgGraphTraceTool = new OrgGraphTraceTool(graphService, support);

        orgDomainContributor = new OrgDomainContributor(graphService);
        permissionDomainContributor = new PermissionDomainContributor(support);
        policyDomainContributor = new PolicyDomainContributor(policySearchTool, objectMapper);
        coordinator = new DomainContextCoordinator(
                List.of(orgDomainContributor, permissionDomainContributor, policyDomainContributor), support);

        domainGraphQueryService = new DomainGraphQueryService(graphService, support, objectMapper);
        ReflectionTestUtils.setField(domainGraphQueryService, "domainContextCoordinator", coordinator);
        ReflectionTestUtils.setField(domainGraphQueryService, "orgGraphInspectTool", orgGraphInspectTool);
        ReflectionTestUtils.setField(domainGraphQueryService, "orgGraphTraceTool", orgGraphTraceTool);
        ReflectionTestUtils.setField(domainGraphQueryService, "permissionDomainContributor", permissionDomainContributor);
        ReflectionTestUtils.setField(domainGraphQueryService, "policySearchTool", policySearchTool);
        ReflectionTestUtils.setField(domainGraphQueryService, "scheduleQueryTool", scheduleQueryTool);
        ReflectionTestUtils.setField(domainGraphQueryService, "attendanceQueryTool", attendanceQueryTool);
        ReflectionTestUtils.setField(domainGraphQueryService, "leaveQueryTool", leaveQueryTool);
        ReflectionTestUtils.setField(domainGraphQueryService, "payrollQueryTool", payrollQueryTool);

        domainGraphQueryTool = new DomainGraphQueryTool(domainGraphQueryService, support);

        hq = Branch.builder().id(1L).branchCode("HQ").branchName("Trụ sở chính").isHeadquarters(true).build();
        JobTitle dirTitle = JobTitle.builder().id(1L).titleCode("DIRECTOR").titleName("Giám đốc").level(3).build();
        JobTitle mgrTitle = JobTitle.builder().id(2L).titleCode("DEPT_HEAD").titleName("Trưởng phòng").level(2).build();
        JobTitle staffTitle = JobTitle.builder().id(3L).titleCode("STAFF").titleName("Chuyên viên").level(1).build();

        director = User.builder().id(1L).fullName("Nguyễn Hoàng Phúc").email("phuc@company.vn")
                .role("ROLE_ADMIN").branch(hq).jobTitleEntity(dirTitle).build();
        hq.setManager(director);

        hrDept = Department.builder().id(3L).departmentCode("HR").departmentName("Phòng Nhân sự").branch(hq).build();
        techDept = Department.builder().id(4L).departmentCode("TECH").departmentName("Phòng Kỹ thuật").branch(hq).build();

        hrManager = User.builder().id(19L).fullName("Đặng Hồng Nhung").email("nhung@company.vn")
                .role("ROLE_MANAGER").branch(hq).departmentEntity(hrDept).jobTitleEntity(mgrTitle).build();
        hrDept.setManager(hrManager);

        staff = User.builder().id(20L).fullName("Trần Minh Khôi").email("khoi@company.vn")
                .role("ROLE_EMPLOYEE").branch(hq).departmentEntity(hrDept).jobTitleEntity(staffTitle).build();

        lenient().when(branchRepository.findAll()).thenReturn(List.of(hq));
        lenient().when(departmentRepository.findAll()).thenReturn(List.of(hrDept, techDept));
        lenient().when(userRepository.findAll()).thenReturn(List.of(director, hrManager, staff));
    }

    private PermissionGrant grant(Long userId, String code, String name, String module, String scopeType, Long deptId) {
        Permission perm = Permission.builder().code(code).name(name).module(module).build();
        return PermissionGrant.builder()
                .userId(userId)
                .permission(perm)
                .scopeType(scopeType)
                .scopeKey(deptId != null ? "DEPT:" + deptId : scopeType)
                .departmentId(deptId)
                .status(PermissionGrantStatus.ACTIVE)
                .validFrom(LocalDateTime.now().minusDays(1))
                .build();
    }

    @Test
    @DisplayName("1. Trưởng phòng Nhân sự hỏi quyền thêm ca OT -> trả đúng shift:write, schedule:assign, leave:approve_ot từ permission_grants")
    void shouldResolveDynamicOtPermissionsForHrManager() throws Exception {
        when(permissionGrantRepository.findActiveGrantsForSubject(eq(19L), any()))
                .thenReturn(List.of(
                        grant(19L, "shift:write", "Tạo và chỉnh sửa ca làm việc", "SCHEDULE", "SCOPE_TENANT", null),
                        grant(19L, "schedule:assign", "Phân ca làm việc cho nhân sự", "SCHEDULE", "SCOPE_TENANT", null),
                        grant(19L, "leave:approve_ot", "Phê duyệt đơn làm thêm giờ (OT)", "LEAVE", "SCOPE_TENANT", null),
                        grant(19L, "payroll:read", "Xem bảng lương", "PAYROLL", "SCOPE_SELF", null)
                ));
        when(scheduleQueryTool.execute(any(), any()))
                .thenReturn("{\"status\":\"OK\",\"dayType\":\"HOLIDAY\",\"holidayName\":\"Tết Dương lịch\"}");

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("ORG", "PERMISSION", "SCHEDULE"),
                "self", true,
                "date", "2027-01-01",
                "query", "ca ot"
        ));

        var root = objectMapper.readTree(json);
        assertEquals("OK", root.get("status").asText());
        var permNode = root.get("results").get("PERMISSION");
        assertEquals(3, permNode.get("activePermissionCount").asInt());
        assertTrue(permNode.toString().contains("shift:write"));
        assertTrue(permNode.toString().contains("schedule:assign"));
        assertTrue(permNode.toString().contains("leave:approve_ot"));
        assertTrue(permNode.toString().contains("Toàn công ty"));
        assertEquals("HOLIDAY", root.get("results").get("SCHEDULE").get("dayType").asText());
    }

    @Test
    @DisplayName("2. Cạnh quyền trên DEPARTMENT chỉ lọc quyền áp dụng cho phòng đó (SCOPE_TENANT + SCOPE_DEPT_DIRECT khớp dept)")
    void shouldFilterPermissionsForSpecificDepartment() throws Exception {
        when(permissionGrantRepository.findActiveGrantsForSubject(eq(19L), any()))
                .thenReturn(List.of(
                        grant(19L, "schedule:assign", "Phân ca làm việc", "SCHEDULE", "SCOPE_TENANT", null),
                        grant(19L, "attendance:read", "Xem chấm công", "ATTENDANCE", "SCOPE_DEPT_DIRECT", 3L),
                        grant(19L, "leave:approve", "Duyệt đơn nghỉ", "LEAVE", "SCOPE_DEPT_DIRECT", 4L),
                        grant(19L, "payroll:read", "Xem lương cá nhân", "PAYROLL", "SCOPE_SELF", null)
                ));

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("ORG"),
                "nodeType", "DEPARTMENT",
                "departmentName", "Phòng Nhân sự"
        ));

        var root = objectMapper.readTree(json);
        var deptNode = root.get("results").get("ORG").get("nodes").get(0);
        assertEquals("Phòng Nhân sự", deptNode.get("name").asText());
        assertEquals(2, deptNode.get("myDepartmentPermissionCount").asInt());
        String deptPermsText = deptNode.get("myDepartmentPermissions").toString();
        assertTrue(deptPermsText.contains("schedule:assign"));
        assertTrue(deptPermsText.contains("attendance:read"));
        assertFalse(deptPermsText.contains("leave:approve"), "Quyền SCOPE_DEPT_DIRECT của phòng Kỹ thuật không được lọt vào phòng Nhân sự");
        assertFalse(deptPermsText.contains("payroll:read"), "Quyền SCOPE_SELF không phải quyền cấp phòng ban");
    }

    @Test
    @DisplayName("3. Soi nhân sự khác KHÔNG được lộ permission_grants của người đó")
    void shouldNotLeakOtherUserPermissionsOnOrgInspect() throws Exception {
        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("ORG"),
                "nodeType", "USER",
                "name", "Trần Minh Khôi"
        ));

        var root = objectMapper.readTree(json);
        var staffNode = root.get("results").get("ORG").get("nodes").get(0);
        assertEquals("Trần Minh Khôi", staffNode.get("name").asText());
        assertNull(staffNode.get("myActivePermissions"), "Không được gắn quyền khi soi người khác");
    }

    @Test
    @DisplayName("4. Truy vết quan hệ trên Base Graph (traceTo) đi chung qua query_domain_graph")
    void shouldTraceRelationThroughUnifiedGraphTool() throws Exception {
        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "self", true,
                "traceTo", "Nguyễn Hoàng Phúc"
        ));

        var root = objectMapper.readTree(json);
        assertEquals("OK", root.get("status").asText());
        assertTrue(root.get("results").has("TRACE"));
        assertTrue(root.get("results").get("TRACE").get("connected").asBoolean());
        assertTrue(root.get("results").get("TRACE").get("approvalAuthority").asText().contains("LÀ quản lý trực tiếp"));
    }

    @Test
    @DisplayName("5. ChatbotToolRegistry: Chat Agent chỉ thấy query_domain_graph, trong khi DocumentParserService vẫn thấy org_graph_inspect")
    void shouldExposeOnlyUnifiedReadToolToChatAgentWhilePreservingParserAccess() {
        ChatbotToolRegistry registry = new ChatbotToolRegistry(List.of(
                domainGraphQueryTool, orgGraphInspectTool, orgGraphTraceTool
        ));

        List<String> chatTools = registry.getSpecsForChatAgent(hrManager).stream().map(ToolSpec::name).toList();
        assertEquals(List.of("query_domain_graph"), chatTools);

        List<String> allTools = registry.getSpecsForUser(null).stream().map(ToolSpec::name).toList();
        assertTrue(allTools.contains("org_graph_inspect"));
        assertTrue(allTools.contains("query_domain_graph"));
    }

    @Test
    @DisplayName("6. Plan-before-Execute Guard hoạt động chuẩn với query_domain_graph")
    void shouldEnforcePlanBeforeExecuteGuardWithUnifiedGraphTool() {
        ToolCall proposeLeave = new ToolCall(
                "c1",
                "propose_api_action",
                Map.of("operationId", "create_leave_request",
                        "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "Việc gia đình"))
        );
        Set<String> available = Set.of("query_domain_graph", "propose_api_action");

        String blocked = UnifiedAgentOrchestrator.checkPlanBeforeExecuteGuard(proposeLeave, Set.of(), available);
        assertNotNull(blocked);
        assertTrue(blocked.contains("query_domain_graph"));
        assertTrue(blocked.contains("SCHEDULE"));
        assertTrue(blocked.contains("LEAVE"));

        String allowed = UnifiedAgentOrchestrator.checkPlanBeforeExecuteGuard(
                proposeLeave, Set.of("query_domain_graph", "query_schedule", "query_leave"), available);
        assertNull(allowed, "Khi đã gọi query_domain_graph cho SCHEDULE + LEAVE thì cho phép tạo thẻ");
    }

    @Test
    @DisplayName("7. focus=[POLICY] truyền đủ month/year/documentType/onlySuperseded và không lặp POLICY trong linkedContext")
    void shouldRoutePolicyCatalogAndSupersededWithoutDuplicatingInLinkedContext() throws Exception {
        when(policySearchTool.execute(any(), any())).thenReturn(
                "{\"status\":\"OK\",\"matchedCount\":2,\"supersededPolicies\":[{\"title\":\"Lịch nghỉ Tết cũ\"}]}");

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L, 2L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("POLICY"),
                "month", 12,
                "year", 2026,
                "documentType", "ANNOUNCEMENT",
                "onlySuperseded", true
        ));

        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(policySearchTool).execute(eq(ctx), captor.capture());
        assertEquals(12, captor.getValue().get("month"));
        assertEquals(2026, captor.getValue().get("year"));
        assertEquals("ANNOUNCEMENT", captor.getValue().get("documentType"));
        assertEquals(true, captor.getValue().get("onlySuperseded"));

        var root = objectMapper.readTree(json);
        assertEquals("OK", root.get("status").asText());
        assertEquals(2, root.get("results").get("POLICY").get("matchedCount").asInt());
        assertTrue(root.get("linkedContext") == null || !root.get("linkedContext").has("POLICY"),
                "Không được lặp POLICY vào linkedContext khi POLICY đã là focus");
    }

    @Test
    @DisplayName("8. Tự động kéo DAG xuyên miền: hỏi SCHEDULE ngày 2027-01-01 tự kéo ORG + PERMISSION(lọc schedule/ot) + POLICY(tháng 1/2027)")
    void shouldAutoEnrichLinkedContextAcrossOrgPermissionAndPolicyWhenQueryingSchedule() throws Exception {
        when(scheduleQueryTool.execute(any(), any()))
                .thenReturn("{\"status\":\"OK\",\"dayType\":\"HOLIDAY\",\"holidayName\":\"Tết Dương lịch\"}");
        when(permissionGrantRepository.findActiveGrantsForSubject(eq(19L), any()))
                .thenReturn(List.of(
                        grant(19L, "shift:write", "Tạo ca làm việc", "SCHEDULE", "SCOPE_TENANT", null),
                        grant(19L, "payroll:read", "Xem bảng lương", "PAYROLL", "SCOPE_SELF", null)
                ));
        when(policySearchTool.execute(any(), any()))
                .thenReturn("{\"status\":\"OK\",\"matchedCount\":1,\"policies\":[{\"title\":\"Lịch nghỉ Tết Dương lịch 2027\"}]}");

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("SCHEDULE"),
                "self", true,
                "date", "2027-01-01"
        ));

        var root = objectMapper.readTree(json);
        assertEquals("OK", root.get("status").asText());
        var linked = root.get("linkedContext");
        assertNotNull(linked, "Phải tự động kéo linkedContext trên DAG");
        assertTrue(linked.has("ORG"), "Phải kéo ORG của anchorUserId=19");
        assertTrue(linked.has("PERMISSION"), "Phải kéo PERMISSION động");
        assertTrue(linked.get("PERMISSION").toString().contains("shift:write"));
        assertFalse(linked.get("PERMISSION").toString().contains("payroll:read"),
                "Khi focus=SCHEDULE, PERMISSION overlay chỉ nên lọc quyền liên quan SCHEDULE/OT");
        assertTrue(linked.has("POLICY"), "Phải tự kéo POLICY thông báo tháng 01/2027");
        assertTrue(linked.get("POLICY").toString().contains("Tết Dương lịch 2027"));
    }

    @Test
    @DisplayName("9. Zero-Oracle: khi ATTENDANCE/PAYROLL bị PERMISSION_DENIED thì status=PERMISSION_DENIED và KHÔNG kéo linkedContext")
    void shouldNotLeakLinkedContextWhenFocusReturnsPermissionDenied() throws Exception {
        when(attendanceQueryTool.execute(any(), any()))
                .thenReturn("{\"status\":\"PERMISSION_DENIED\",\"message\":\"Bạn không có quyền xem chấm công toàn công ty.\"}");

        ToolExecutionContext ctx = new ToolExecutionContext(staff, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("ATTENDANCE"),
                "scope", "COMPANY",
                "month", 12,
                "year", 2026
        ));

        var root = objectMapper.readTree(json);
        assertEquals("PERMISSION_DENIED", root.get("status").asText());
        assertNull(root.get("linkedContext"), "Tuyệt đối không kéo linkedContext khi bị PERMISSION_DENIED");
    }

    @Test
    @DisplayName("10. scope=COMPANY & detail=records định tuyến đúng tham số và KHÔNG gán nhầm anchorUserId cá nhân")
    void shouldRouteCompanyScopeAndDetailRecordsWithoutLeakingPersonalAnchor() throws Exception {
        when(attendanceQueryTool.execute(any(), any()))
                .thenReturn("{\"status\":\"OK\",\"scope\":\"COMPANY\",\"totalEmployees\":25}");
        when(leaveQueryTool.execute(any(), any()))
                .thenReturn("{\"status\":\"OK\",\"requests\":[]}");

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("ATTENDANCE", "LEAVE"),
                "scope", "COMPANY",
                "month", 12,
                "year", 2026,
                "detail", "records"
        ));

        ArgumentCaptor<Map<String, Object>> attCap = ArgumentCaptor.forClass(Map.class);
        verify(attendanceQueryTool).execute(eq(ctx), attCap.capture());
        assertEquals("COMPANY", attCap.getValue().get("scope"));
        assertEquals("records", attCap.getValue().get("mode"));
        assertEquals("2026-12-01", attCap.getValue().get("startDate"));
        assertEquals("2026-12-24", attCap.getValue().get("endDate"), "Tháng hiện tại phải cắt tại today (24/12)");

        ArgumentCaptor<Map<String, Object>> leaveCap = ArgumentCaptor.forClass(Map.class);
        verify(leaveQueryTool).execute(eq(ctx), leaveCap.capture());
        assertEquals("requests", leaveCap.getValue().get("mode"));
        assertEquals(2026, leaveCap.getValue().get("year"));

        var root = objectMapper.readTree(json);
        assertTrue(root.get("linkedContext") == null || !root.get("linkedContext").has("ORG"),
                "Truy vấn scope=COMPANY không được tự gắn hồ sơ cá nhân currentUser làm ORG anchor");
    }

    @Test
    @DisplayName("11. Trùng nhiều tên nhân sự -> không tự ý chọn bừa found.get(0) làm anchorUserId")
    void shouldNotGuessAnchorUserWhenMultipleUsersShareSameName() throws Exception {
        User dup1 = User.builder().id(31L).fullName("Nguyễn Văn An").email("an1@company.vn")
                .role("ROLE_EMPLOYEE").branch(hq).departmentEntity(hrDept).build();
        User dup2 = User.builder().id(32L).fullName("Nguyễn Văn An").email("an2@company.vn")
                .role("ROLE_EMPLOYEE").branch(hq).departmentEntity(techDept).build();
        when(userRepository.findAll()).thenReturn(List.of(director, hrManager, staff, dup1, dup2));
        graphService.invalidate();

        when(attendanceQueryTool.execute(any(), any()))
                .thenReturn("{\"status\":\"AMBIGUOUS\",\"message\":\"Có 2 nhân sự tên Nguyễn Văn An\"}");

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("ATTENDANCE"),
                "name", "Nguyễn Văn An",
                "month", 11,
                "year", 2026
        ));

        var root = objectMapper.readTree(json);
        assertTrue(root.get("linkedContext") == null || !root.get("linkedContext").has("ORG"),
                "Khi trùng 2 nhân sự cùng tên, không được tự chọn bừa 1 người làm ORG anchor");
    }

    @Test
    @DisplayName("12. Đầu vào bất thường từ LLM: focus dạng chuỗi phẩy, focus rỗng, tháng quá khứ & tháng tương lai")
    void shouldHandleStringFocusEmptyFocusAndPastFutureMonthRanges() throws Exception {
        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);

        // 12a. focus rỗng -> EMPTY rõ ràng
        String emptyJson = domainGraphQueryTool.execute(ctx, Map.of("self", true));
        assertEquals("EMPTY", objectMapper.readTree(emptyJson).get("status").asText());

        // 12b. focus dạng chuỗi "org, INVALID_X" -> tự chuẩn hóa, bỏ miền sai
        String strFocusJson = domainGraphQueryTool.execute(ctx, Map.of("focus", "org, INVALID_X", "self", true));
        var strRoot = objectMapper.readTree(strFocusJson);
        assertEquals("OK", strRoot.get("status").asText());
        assertEquals(1, strRoot.get("focus").size());
        assertEquals("ORG", strRoot.get("focus").get(0).asText());

        // 12c. Tháng quá khứ (11/2026 -> 01..30/11) và tháng tương lai (01/2027 -> 01..31/01)
        when(scheduleQueryTool.execute(any(), any())).thenReturn("{\"status\":\"OK\"}");
        domainGraphQueryTool.execute(ctx, Map.of("focus", List.of("SCHEDULE"), "self", true, "month", 11, "year", 2026));
        domainGraphQueryTool.execute(ctx, Map.of("focus", List.of("SCHEDULE"), "self", true, "month", 1, "year", 2027));

        ArgumentCaptor<Map<String, Object>> cap = ArgumentCaptor.forClass(Map.class);
        verify(scheduleQueryTool, times(2)).execute(eq(ctx), cap.capture());
        assertEquals("2026-11-01", cap.getAllValues().get(0).get("startDate"));
        assertEquals("2026-11-30", cap.getAllValues().get(0).get("endDate"));
        assertEquals("2027-01-01", cap.getAllValues().get(1).get("startDate"));
        assertEquals("2027-01-31", cap.getAllValues().get(1).get("endDate"));
    }

    @Test
    @DisplayName("13. Khử trùng lặp permission (chọn phạm vi rộng nhất) & SCOPE_DEPT_DIRECT không ghi departmentId rơi đúng phòng của user")
    void shouldDeduplicatePermissionsByWidestScopeAndResolveImplicitOwnDepartment() {
        when(permissionGrantRepository.findActiveGrantsForSubject(eq(19L), any()))
                .thenReturn(List.of(
                        grant(19L, "shift:write", "Tạo ca", "SCHEDULE", "SCOPE_SELF", null),
                        grant(19L, "shift:write", "Tạo ca", "SCHEDULE", "SCOPE_TENANT", null),
                        grant(19L, "attendance:read", "Xem chấm công", "ATTENDANCE", "SCOPE_DEPT_DIRECT", null)
                ));

        List<Map<String, Object>> all = support.myActivePermissions(hrManager, null);
        assertEquals(2, all.size(), "Cùng mã shift:write phải gộp thành 1 bản ghi");
        Map<String, Object> shiftPerm = all.stream()
                .filter(m -> "shift:write".equals(m.get("code"))).findFirst().orElseThrow();
        assertEquals("SCOPE_TENANT", shiftPerm.get("scopeType"));
        assertEquals("Toàn công ty", shiftPerm.get("scopeLabel"));

        // Phòng Nhân sự (id=3, phòng của hrManager) -> khớp cả shift:write (TENANT) và attendance:read (DEPT_DIRECT null -> phòng của user)
        List<Map<String, Object>> hrPerms = support.myPermissionsOnDepartment(hrManager, 3L);
        assertEquals(2, hrPerms.size());

        // Phòng Kỹ thuật (id=4, khác phòng của hrManager) -> chỉ khớp shift:write (TENANT), KHÔNG khớp attendance:read
        List<Map<String, Object>> techPerms = support.myPermissionsOnDepartment(hrManager, 4L);
        assertEquals(1, techPerms.size());
        assertEquals("shift:write", techPerms.get(0).get("code"));
    }

    @Test
    @DisplayName("14. focus=[SCHEDULE, LEAVE] cho ngày năm mới 2027-01-15 truyền đủ year=2027 & startDate=endDate=2027-01-15")
    void shouldPassCorrectYear2027ToLeaveAndScheduleForFutureDate() throws Exception {
        when(scheduleQueryTool.execute(any(), any())).thenReturn("{\"status\":\"OK\",\"workday\":true}");
        when(leaveQueryTool.execute(any(), any())).thenReturn("{\"status\":\"OK\",\"annualLeavePeriodInitialized\":false}");

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("SCHEDULE", "LEAVE"),
                "self", true,
                "date", "2027-01-15"
        ));

        ArgumentCaptor<Map<String, Object>> leaveCap = ArgumentCaptor.forClass(Map.class);
        verify(leaveQueryTool).execute(eq(ctx), leaveCap.capture());
        assertEquals(2027, leaveCap.getValue().get("year"), "Phải tự trích year=2027 từ date=2027-01-15");
        assertEquals("2027-01-15", leaveCap.getValue().get("startDate"));
        assertEquals("2027-01-15", leaveCap.getValue().get("endDate"));

        var root = objectMapper.readTree(json);
        assertFalse(root.get("results").get("LEAVE").get("annualLeavePeriodInitialized").asBoolean());
    }

    @Test
    @DisplayName("15. End-to-end ReAct Loop với query_domain_graph: chặn nhảy cóc -> gọi graph -> mở khóa propose_api_action -> đổi ngày chặn lại")
    void shouldRunFullReActPlanGuardLoopWithUnifiedDomainGraphTool() {
        ChatbotTool fakeProposeTool = new ChatbotTool() {
            @Override public String getName() { return "propose_api_action"; }
            @Override public ToolSpec specForUser(User u) {
                return new ToolSpec("propose_api_action", "Propose action", Map.of("type", "object", "properties", Map.of()));
            }
            @Override public String execute(ToolExecutionContext ctx, Map<String, Object> args) {
                return "DRAFT_CREATED_OK";
            }
        };
        when(scheduleQueryTool.execute(any(), any())).thenReturn("{\"status\":\"OK\",\"workday\":true}");
        when(leaveQueryTool.execute(any(), any())).thenReturn("{\"status\":\"OK\",\"remainingDays\":5}");

        ChatbotToolRegistry registry = new ChatbotToolRegistry(List.of(domainGraphQueryTool, fakeProposeTool));
        UnifiedAgentOrchestrator orchestrator = new UnifiedAgentOrchestrator(registry);

        List<String> observedToolResults = new ArrayList<>();
        AtomicInteger stepCounter = new AtomicInteger(0);
        ChatModelClient scriptClient = new ChatModelClient() {
            @Override public boolean isAvailable() { return true; }
            @Override public String getProviderName() { return "mock"; }
            @Override public String generateResponse(String sys, String user) { return ""; }
            @Override
            public ModelTurnResult generateWithTools(String sys, List<AgentMessage> messages, List<ToolSpec> tools) {
                // Ghi lại kết quả tool của bước trước
                for (AgentMessage m : messages) {
                    if (m.role() == AgentMessage.Role.TOOL && m.text() != null && !observedToolResults.contains(m.text())) {
                        observedToolResults.add(m.text());
                    }
                }
                // Đảm bảo Chat Agent chỉ nhìn thấy query_domain_graph + propose_api_action
                assertTrue(tools.stream().anyMatch(t -> "query_domain_graph".equals(t.name())));
                assertFalse(tools.stream().anyMatch(t -> "query_schedule".equals(t.name())));

                return switch (stepCounter.getAndIncrement()) {
                    // Step 0: nhảy cóc gọi propose_api_action -> phải bị PLAN_GUARD chặn
                    case 0 -> new ModelTurnResult(null, List.of(new ToolCall("c0", "propose_api_action",
                            Map.of("operationId", "create_leave_request",
                                    "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "Việc gia đình")))));
                    // Step 1: gọi query_domain_graph(SCHEDULE, LEAVE) cho 2027-01-15 -> mở khóa
                    case 1 -> new ModelTurnResult(null, List.of(new ToolCall("c1", "query_domain_graph",
                            Map.of("focus", List.of("SCHEDULE", "LEAVE"), "self", true, "date", "2027-01-15"))));
                    // Step 2: gọi lại propose_api_action cho 2027-01-15 -> thành công DRAFT_CREATED_OK
                    case 2 -> new ModelTurnResult(null, List.of(new ToolCall("c2", "propose_api_action",
                            Map.of("operationId", "create_leave_request",
                                    "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "Việc gia đình")))));
                    // Step 3: đổi sang ngày 2027-01-20 mà không kiểm tra lại -> phải bị PLAN_GUARD chặn lại
                    case 3 -> new ModelTurnResult(null, List.of(new ToolCall("c3", "propose_api_action",
                            Map.of("operationId", "create_leave_request",
                                    "payload", Map.of("startDate", "2027-01-20", "endDate", "2027-01-20", "reason", "Việc khác")))));
                    default -> new ModelTurnResult("Đã xử lý xong.", List.of());
                };
            }
        };
        orchestrator.setOverrideChatClient(scriptClient);

        Optional<ChatResponse> resp = orchestrator.runLoop("Xin nghỉ 15/01/2027", hrManager, Set.of(1L), null);
        assertTrue(resp.isPresent());
        assertTrue(observedToolResults.stream().anyMatch(r -> r.startsWith("PLAN_GUARD:") && r.contains("query_domain_graph")),
                "Step 0 phải bị PLAN_GUARD chặn");
        assertTrue(observedToolResults.contains("DRAFT_CREATED_OK"),
                "Step 2 phải được mở khóa sau khi gọi query_domain_graph");
        long planGuardCount = observedToolResults.stream().filter(r -> r.startsWith("PLAN_GUARD:")).count();
        assertTrue(planGuardCount >= 1);
    }

    @Test
    @DisplayName("16. Public Policy Cache: chỉ cacheable khi focus duy nhất là POLICY, tuyệt đối không cache khi có PERMISSION/SCHEDULE")
    void shouldOnlyMarkPublicPolicyCacheableWhenFocusIsStrictlyPolicy() {
        CanonicalTurnBundle policyBundle = new CanonicalTurnBundle(
                List.of(), null, List.of(),
                List.of(ChatResponse.SourceItem.builder().build()),
                null, null, null, false);

        ToolCall policyOnly = new ToolCall("1", "query_domain_graph", Map.of("focus", List.of("POLICY"), "query", "phạt đi muộn"));
        ToolCall policyAndSchedule = new ToolCall("2", "query_domain_graph", Map.of("focus", List.of("POLICY", "SCHEDULE")));
        ToolCall permOnly = new ToolCall("3", "query_domain_graph", Map.of("focus", List.of("PERMISSION")));

        assertTrue(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(
                UnifiedAgentOrchestrator.class, "isPublicPolicyCacheable", List.of(policyOnly), policyBundle)));
        assertFalse(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(
                UnifiedAgentOrchestrator.class, "isPublicPolicyCacheable", List.of(policyAndSchedule), policyBundle)));
        assertFalse(Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(
                UnifiedAgentOrchestrator.class, "isPublicPolicyCacheable", List.of(permOnly), policyBundle)));
    }

    @Test
    @DisplayName("17. Tra cứu PAYROLL của nhân sự khác truyền đúng userName và PERMISSION overlay vẫn chỉ là của currentUser")
    void shouldRouteOtherUserPayrollCorrectlyAndKeepPermissionOverlayScopedToCurrentUser() throws Exception {
        when(payrollQueryTool.execute(any(), any()))
                .thenReturn("{\"status\":\"OK\",\"contractSalary\":{\"configured\":true,\"contractBaseSalaryVnd\":15000000}}");
        when(permissionGrantRepository.findActiveGrantsForSubject(eq(19L), any()))
                .thenReturn(List.of(grant(19L, "payroll:read_all", "Xem toàn bộ bảng lương", "PAYROLL", "SCOPE_TENANT", null)));

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("PAYROLL"),
                "name", "Trần Minh Khôi",
                "month", 11,
                "year", 2026
        ));

        ArgumentCaptor<Map<String, Object>> cap = ArgumentCaptor.forClass(Map.class);
        verify(payrollQueryTool).execute(eq(ctx), cap.capture());
        assertEquals("Trần Minh Khôi", cap.getValue().get("userName"));
        assertEquals(11, cap.getValue().get("month"));
        assertEquals(2026, cap.getValue().get("year"));

        var root = objectMapper.readTree(json);
        var permOverlay = root.get("linkedContext").get("PERMISSION");
        assertNotNull(permOverlay);
        assertEquals(19L, permOverlay.get("subjectUserId").asLong(), "PERMISSION overlay luôn phải của currentUser (19), không phải nhân sự đích (20)");
        verify(permissionGrantRepository, never()).findActiveGrantsForSubject(eq(20L), any());
    }

    @Test
    @DisplayName("18. Hỏi danh mục ca làm việc (không có ngày, query chứa 'ca') tự động bật catalogOnly=true cho ScheduleQueryTool")
    void shouldEnableCatalogOnlyWhenQueryingShiftCatalogWithoutDate() throws Exception {
        when(scheduleQueryTool.execute(any(), any()))
                .thenReturn("{\"status\":\"OK\",\"shifts\":[{\"shiftName\":\"Ca hành chính\"}]}");

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 24), Set.of(1L), null);
        domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("SCHEDULE"),
                "query", "danh sách ca làm việc"
        ));

        ArgumentCaptor<Map<String, Object>> cap = ArgumentCaptor.forClass(Map.class);
        verify(scheduleQueryTool).execute(eq(ctx), cap.capture());
        assertEquals(true, cap.getValue().get("catalogOnly"));
    }

    @Test
    @DisplayName("19. Cây phân cấp Branch.parent -> TSC & Department.parent: BFS nối thông 2 nhân sự ở 2 chi nhánh con khác nhau qua Trụ sở chính (TSC)")
    void shouldConnectChildBranchesToHqAndDepartmentsToParentForCrossBranchBfs() {
        User hqDirector = User.builder().id(101L).fullName("Nguyễn Tổng Giám Đốc").email("ceo@demo.local").branch(hq).build();
        hq.setManager(hqDirector);

        Branch hnBranch = Branch.builder().id(2L).branchCode("CN_HN").branchName("Chi nhánh Hà Nội").parent(hq).build();
        Branch hcmBranch = Branch.builder().id(3L).branchCode("CN_HCM").branchName("Chi nhánh TP.HCM").parent(hq).build();

        User hnManager = User.builder().id(102L).fullName("Trần Giám Đốc Hà Nội").email("hn.dir@demo.local").branch(hnBranch).build();
        hnBranch.setManager(hnManager);
        User hcmManager = User.builder().id(103L).fullName("Võ Giám Đốc HCM").email("hcm.dir@demo.local").branch(hcmBranch).build();
        hcmBranch.setManager(hcmManager);

        Department hnDept = Department.builder().id(20L).departmentCode("HN_SALE").departmentName("Phòng Kinh doanh HN").branch(hnBranch).build();
        Department hnSubDept = Department.builder().id(21L).departmentCode("HN_SALE_B2B").departmentName("Nhóm B2B HN").branch(hnBranch).parent(hnDept).build();
        Department hcmDept = Department.builder().id(30L).departmentCode("HCM_OPS").departmentName("Phòng Vận hành HCM").branch(hcmBranch).build();

        User hnStaff = User.builder().id(201L).fullName("Lê Nhân Viên HN").email("hn.staff@demo.local").branch(hnBranch).departmentEntity(hnSubDept).build();
        User hcmStaff = User.builder().id(202L).fullName("Phạm Nhân Viên HCM").email("hcm.staff@demo.local").branch(hcmBranch).departmentEntity(hcmDept).build();

        when(branchRepository.findAll()).thenReturn(List.of(hq, hnBranch, hcmBranch));
        when(departmentRepository.findAll()).thenReturn(List.of(hnDept, hnSubDept, hcmDept));
        when(userRepository.findAll()).thenReturn(List.of(hqDirector, hnManager, hcmManager, hnStaff, hcmStaff));
        graphService.invalidate();

        OrgGraphSnapshot snap = graphService.getSnapshot();

        // 1. Chi nhánh con nối BELONGS_TO lên TSC; phòng con nối BELONGS_TO lên phòng cha
        assertTrue(snap.getOutEdges("BRANCH:2").stream()
                .anyMatch(e -> OrgGraphSnapshot.REL_BELONGS_TO.equals(e.relation()) && "BRANCH:1".equals(e.toId())));
        assertTrue(snap.getOutEdges("BRANCH:3").stream()
                .anyMatch(e -> OrgGraphSnapshot.REL_BELONGS_TO.equals(e.relation()) && "BRANCH:1".equals(e.toId())));
        assertTrue(snap.getOutEdges("DEPT:21").stream()
                .anyMatch(e -> OrgGraphSnapshot.REL_BELONGS_TO.equals(e.relation()) && "DEPT:20".equals(e.toId())));

        // 2. Giám đốc chi nhánh con báo cáo trực tiếp (REPORTS_TO) lên Giám đốc TSC
        assertTrue(snap.getOutEdges("USER:102").stream()
                .anyMatch(e -> OrgGraphSnapshot.REL_REPORTS_TO.equals(e.relation()) && "USER:101".equals(e.toId())));
        assertTrue(snap.getOutEdges("USER:103").stream()
                .anyMatch(e -> OrgGraphSnapshot.REL_REPORTS_TO.equals(e.relation()) && "USER:101".equals(e.toId())));

        // 3. BFS giữa 2 chi nhánh con hội tụ qua Trụ sở chính (BRANCH:1) trong 2 bước
        Map<String, Object> branchTrace = graphService.traceRelation(snap, snap.getNode("BRANCH:2"), snap.getNode("BRANCH:3"));
        assertEquals(true, branchTrace.get("connected"));
        @SuppressWarnings("unchecked")
        List<String> branchPath = (List<String>) branchTrace.get("path");
        assertEquals(2, branchPath.size());
        assertTrue(branchPath.stream().anyMatch(step -> step.contains("BRANCH:1") && step.contains("Trụ sở chính")),
                "Đường nối BFS giữa 2 chi nhánh con phải đi qua Trụ sở chính (BRANCH:1): " + branchPath);

        // 4. BFS giữa 2 nhân viên ở 2 chi nhánh con khác nhau hội tụ qua Trụ sở chính (BRANCH:1)
        Map<String, Object> trace = graphService.traceRelation(snap, snap.getNode("USER:201"), snap.getNode("USER:202"));
        assertEquals(true, trace.get("connected"));
        assertEquals(false, trace.get("sameBranch"));
        @SuppressWarnings("unchecked")
        List<String> path = (List<String>) trace.get("path");
        assertNotNull(path);
        assertFalse(path.isEmpty());
        assertTrue(path.stream().anyMatch(step -> step.contains("BRANCH:1") && step.contains("Trụ sở chính")),
                "Đường nối BFS giữa 2 chi nhánh con phải hội tụ qua Trụ sở chính (BRANCH:1): " + path);
    }

    @Test
    @DisplayName("20. Semantic Vector + Token thuần (0% hardcode): hỏi 'khởi tạo phép năm' khớp đúng leave:policy_manage và KHÔNG xả 40 quyền khác")
    void shouldMatchMultiWordVietnamesePermissionQueryWithoutDumpingUnrelatedGrants() throws Exception {
        EmbeddingClient semanticClient = mock(EmbeddingClient.class);
        when(semanticClient.isAvailable()).thenReturn(true);
        when(semanticClient.getProviderName()).thenReturn("local-onnx");
        when(semanticClient.embedQuery("khởi tạo phép năm")).thenReturn(new float[]{1.0f, 0.0f});
        when(semanticClient.embedBatch(any())).thenAnswer(inv -> {
            List<String> texts = inv.getArgument(0);
            List<float[]> vecs = new ArrayList<>(texts.size());
            for (String t : texts) {
                if (t.contains("leave:policy_manage")) vecs.add(new float[]{0.95f, 0.05f});
                else if (t.contains("holiday:manage")) vecs.add(new float[]{0.55f, 0.45f});
                else vecs.add(new float[]{0.0f, 1.0f}); // không liên quan
            }
            return vecs;
        });
        EmbeddingClientFactory factory = mock(EmbeddingClientFactory.class);
        when(factory.getClient()).thenReturn(semanticClient);
        ReflectionTestUtils.setField(support, "embeddingClientFactory", factory);

        List<PermissionGrant> manyGrants = new ArrayList<>();
        manyGrants.add(grant(19L, "leave:policy_manage", "Quản lý chính sách phép", "LEAVE", "SCOPE_TENANT", null));
        manyGrants.add(grant(19L, "holiday:manage", "Quản lý ngày lễ & loại phép", "LEAVE", "SCOPE_TENANT", null));
        manyGrants.add(grant(19L, "leave:approve", "Phê duyệt đơn nghỉ/OT", "LEAVE", "SCOPE_TENANT", null));
        for (int i = 0; i < 40; i++) {
            manyGrants.add(grant(19L, "bank:config_" + i, "Cấu hình ngân hàng " + i, "SYSTEM", "SCOPE_TENANT", null));
        }
        when(permissionGrantRepository.findActiveGrantsForSubject(eq(19L), any())).thenReturn(manyGrants);

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 25), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("PERMISSION"),
                "self", true,
                "query", "khởi tạo phép năm"
        ));

        var root = objectMapper.readTree(json);
        var permNode = root.get("results").get("PERMISSION");
        assertNull(permNode.get("departmentPermissions"), "Không được xả mảng departmentPermissions trăm phần tử");
        assertTrue(permNode.get("activePermissionCount").asInt() >= 1);
        assertTrue(permNode.get("activePermissionCount").asInt() <= 8, "Chỉ trả tối đa 8 quyền liên quan nhất");
        assertEquals("leave:policy_manage", permNode.get("activePermissions").get(0).get("code").asText(),
                "leave:policy_manage phải đứng đầu nhờ semantic vector + token overlap");
        assertFalse(permNode.toString().contains("bank:config_"), "Tuyệt đối không lọt quyền ngân hàng/hệ thống");
    }

    @Test
    @DisplayName("21. Hỏi quyền chung chung không có query/focusDomain -> chỉ trả tóm tắt theo module, không xả 40+ quyền thô")
    void shouldReturnModuleSummaryInsteadOfDumpingAllPermissionsWhenNoFilterProvided() throws Exception {
        List<PermissionGrant> manyGrants = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            manyGrants.add(grant(19L, "payroll:op_" + i, "Nghiệp vụ lương " + i, "PAYROLL", "SCOPE_TENANT", null));
        }
        manyGrants.add(grant(19L, "leave:policy_manage", "Quản lý chính sách phép", "LEAVE", "SCOPE_TENANT", null));
        when(permissionGrantRepository.findActiveGrantsForSubject(eq(19L), any())).thenReturn(manyGrants);

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 25), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("PERMISSION"),
                "self", true
        ));

        var permNode = objectMapper.readTree(json).get("results").get("PERMISSION");
        assertEquals(21, permNode.get("totalActivePermissionCount").asInt());
        assertEquals(20, permNode.get("permissionSummaryByGroup").get("Bảng lương & Tạm ứng").asInt());
        assertEquals(1, permNode.get("permissionSummaryByGroup").get("Nghỉ phép & Tăng ca").asInt());
        assertFalse(permNode.get("permissionSummaryByGroup").has("PAYROLL"), "Không được lộ mã kỹ thuật PAYROLL ra summary");
        assertNotNull(permNode.get("hint"));
        assertNull(permNode.get("activePermissions"), "Không xả mảng quyền thô khi không có bộ lọc");
    }

    @Test
    @DisplayName("22. Lọc thẳng ở MySQL theo permissionModule=POLICY -> chỉ trả đúng 2 quyền Chính sách, KHÔNG query/lộ PAYROLL hay LEAVE")
    void shouldQuerySinglePermissionModuleDirectlyFromDbWithoutLeakingOtherModules() throws Exception {
        when(permissionGrantRepository.findActiveGrantsForSubjectAndModule(eq(19L), eq("POLICY"), any()))
                .thenReturn(List.of(
                        grant(19L, "policy:manage", "Quản lý chính sách", "POLICY", "SCOPE_TENANT", null),
                        grant(19L, "policy:read", "Xem chính sách công khai", "POLICY", "SCOPE_TENANT", null)
                ));

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 25), Set.of(1L), null);
        String json = domainGraphQueryTool.execute(ctx, Map.of(
                "focus", List.of("PERMISSION"),
                "self", true,
                "permissionModule", "POLICY"
        ));

        var permNode = objectMapper.readTree(json).get("results").get("PERMISSION");
        assertEquals("Chính sách & Quy chế", permNode.get("moduleLabel").asText());
        assertEquals(2, permNode.get("activePermissionCount").asInt());
        assertTrue(permNode.toString().contains("policy:manage"));
        assertTrue(permNode.toString().contains("policy:read"));
        assertFalse(permNode.toString().contains("PAYROLL"));
        assertFalse(permNode.toString().contains("LEAVE"));
        verify(permissionGrantRepository, never()).findActiveGrantsForSubject(eq(19L), any());
    }

    @Test
    @DisplayName("Miền OVERVIEW trong query_domain_graph: quản lý nhận đúng số liệu DashboardOverviewService, nhân viên thường bị chặn Zero-Oracle PERMISSION_DENIED")
    void shouldRouteOverviewDomainAndEnforcePermissionBoundary() throws Exception {
        com.attendance.module.system.service.DashboardOverviewService mockOverview =
                mock(com.attendance.module.system.service.DashboardOverviewService.class);
        ReflectionTestUtils.setField(domainGraphQueryService, "dashboardOverviewService", mockOverview);

        when(mockOverview.canAccessOverview(hrManager)).thenReturn(true);
        when(mockOverview.canAccessOverview(staff)).thenReturn(false);
        when(mockOverview.getOverview(eq(hrManager), eq(LocalDate.of(2026, 12, 25)), isNull()))
                .thenReturn(com.attendance.module.system.dto.DashboardOverviewDTO.builder()
                        .date("2026-12-25")
                        .scopeLabel("Toàn công ty")
                        .totalPendingActions(3)
                        .kpis(com.attendance.module.system.dto.DashboardOverviewDTO.KpiSummary.builder()
                                .totalEmployees(12).checkedInCount(10).lateCount(2).attendanceRate(83.3).build())
                        .build());

        ToolExecutionContext mgrCtx = new ToolExecutionContext(hrManager, LocalDate.of(2026, 12, 25), Set.of(1L), null);
        String mgrJson = domainGraphQueryTool.execute(mgrCtx, Map.of("focus", List.of("OVERVIEW")));
        var mgrRoot = objectMapper.readTree(mgrJson);
        assertEquals("OK", mgrRoot.get("status").asText());
        assertEquals(12, mgrRoot.get("results").get("OVERVIEW").get("kpis").get("totalEmployees").asInt());
        assertEquals(3, mgrRoot.get("results").get("OVERVIEW").get("totalPendingActions").asInt());

        ToolExecutionContext staffCtx = new ToolExecutionContext(staff, LocalDate.of(2026, 12, 25), Set.of(1L), null);
        String staffJson = domainGraphQueryTool.execute(staffCtx, Map.of("focus", List.of("OVERVIEW")));
        var staffRoot = objectMapper.readTree(staffJson);
        assertEquals("PERMISSION_DENIED", staffRoot.get("status").asText());
        assertTrue(staffCtx.isHardPermissionDeniedOnly());
        verify(mockOverview, never()).getOverview(eq(staff), any(), any());
    }

    @Test
    @DisplayName("ChatbotQuerySupport.resolveTarget: mở rộng quyền attendance:read -> attendance:read_all cho scope=COMPANY và tự phân giải departmentName -> departmentId")
    void shouldResolveCompanyAttendanceViaReadAllAndDepartmentByName() {
        com.attendance.module.auth.service.DataScopeService mockScope =
                mock(com.attendance.module.auth.service.DataScopeService.class);
        ReflectionTestUtils.setField(support, "dataScopeService", mockScope);

        // User có attendance:read_all (SCOPE_TENANT), không có mã literal "attendance:read"
        when(mockScope.authorize(anyString(), any())).thenAnswer(inv -> "attendance:read_all".equals(inv.getArgument(0)));
        when(mockScope.canAccessDepartment(eq(hrDept.getId()), anyString()))
                .thenAnswer(inv -> "attendance:read_all".equals(inv.getArgument(1)));

        // 1. scope=COMPANY -> OK nhờ attendance:read_all
        var companyRes = support.resolveTarget(Map.of("scope", "COMPANY"), hrManager, "attendance:read");
        assertTrue(companyRes.isOk(), "Người có attendance:read_all toàn công ty phải xem được scope=COMPANY");
        assertEquals("COMPANY", companyRes.unitScope());

        // 2. scope=DEPARTMENT kèm departmentName (và kể cả self=true) -> tự phân giải departmentId -> OK
        var deptRes = support.resolveTarget(
                Map.of("scope", "DEPARTMENT", "departmentName", "Phòng Nhân sự", "self", true),
                hrManager,
                "attendance:read");
        assertTrue(deptRes.isOk(), "Phải phân giải được departmentName thành departmentId khi gọi scope=DEPARTMENT");
        assertEquals(hrDept.getId(), deptRes.departmentId());

        // 3. Nhân viên không có quyền nào trong nhóm attendance:read* -> vẫn bị chặn PERMISSION_DENIED
        when(mockScope.authorize(anyString(), any())).thenReturn(false);
        var deniedRes = support.resolveTarget(Map.of("scope", "COMPANY"), staff, "attendance:read");
        assertTrue(deniedRes.isPermissionDenied());
    }
}
