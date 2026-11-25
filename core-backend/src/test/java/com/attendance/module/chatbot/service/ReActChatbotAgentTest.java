package com.attendance.module.chatbot.service;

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
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.tool.*;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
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
import java.time.LocalDate;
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
    private DataScopeService dataScopeService;
    private AttributeDataProvider attributeDataProvider;
    private PolicyEmbeddingService embeddingService;
    private PolicyRepository policyRepository;
    private ConversationEntityMemory memory;

    private EntityQueryTool entityQueryTool;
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
                .bankName("Vietcombank").branch(hqBranch).build();
        hrMgr = User.builder().id(2L).fullName("Đặng Hồng Nhung").email("nhung.dh@demo.local").role("ROLE_MANAGER")
                .jobTitleEntity(mgrTitle).bankName("Techcombank").branch(hqBranch).build();
        employee = User.builder().id(3L).fullName("Vũ Ngọc Mai").email("employee.hn@demo.local").role("ROLE_EMPLOYEE")
                .jobTitleEntity(staffTitle).bankName("BIDV").branch(hnBranch).build();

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
        dataScopeService = mock(DataScopeService.class);
        attributeDataProvider = mock(AttributeDataProvider.class);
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

        entityQueryTool = new EntityQueryTool(new ObjectMapper());
        ReflectionTestUtils.setField(entityQueryTool, "userRepository", userRepository);
        ReflectionTestUtils.setField(entityQueryTool, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(entityQueryTool, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(entityQueryTool, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(entityQueryTool, "attributeDataProvider", attributeDataProvider);
        ReflectionTestUtils.setField(entityQueryTool, "conversationEntityMemory", memory);

        policySearchTool = new PolicySearchTool();
        ReflectionTestUtils.setField(policySearchTool, "embeddingService", embeddingService);
        ReflectionTestUtils.setField(policySearchTool, "policyRepository", policyRepository);

        ChatbotToolRegistry registry = new ChatbotToolRegistry(List.of(entityQueryTool, policySearchTool));
        orchestrator = new UnifiedAgentOrchestrator(registry);
        mockClient = mock(ChatModelClient.class);
        when(mockClient.isAvailable()).thenReturn(true);
        orchestrator.setOverrideChatClient(mockClient);
        ReflectionTestUtils.setField(orchestrator, "conversationEntityMemory", memory);
    }

    @Test
    @DisplayName("1. EntityQueryTool: Đếm phòng ban thuộc Trụ sở chính trả đúng 2 phòng ban kèm khóa ngoại branchId, KHÔNG rơi về bảng users")
    void shouldCountDepartmentsByBranchHonestlyWithForeignKeys() throws Exception {
        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.now(), Set.of(), null);
        String json = entityQueryTool.execute(ctx, Map.of(
                "entity", "DEPARTMENT",
                "op", "COUNT",
                "filter", Map.of("branchName", "Trụ sở chính")
        ));
        var node = new ObjectMapper().readTree(json);
        assertEquals("OK", node.get("status").asText());
        assertEquals("DEPARTMENT", node.get("entity").asText());
        assertEquals(2, node.get("count").asInt());
        assertEquals(1L, node.get("items").get(0).get("branchId").asLong());
    }

    @Test
    @DisplayName("2. EntityQueryTool RBAC: Nhân viên thường xem lương người khác -> PERMISSION_DENIED; xem của bản thân (self=true) -> OK")
    void shouldEnforceHardRbacOnPersonalLedgersAndPrivateUserFields() throws Exception {
        when(dataScopeService.canAccessUser(eq(1L), anyString())).thenReturn(false);
        when(attributeDataProvider.getAttributeValue(eq(3L), eq(AttributeKey.BASE_SALARY), any()))
                .thenReturn(new BigDecimal("18000000"));

        ToolExecutionContext deniedCtx = new ToolExecutionContext(employee, LocalDate.now(), Set.of(), null);
        String deniedJson = entityQueryTool.execute(deniedCtx, Map.of(
                "entity", "PAYROLL",
                "filter", Map.of("name", "Nguyễn Minh Anh")
        ));
        assertTrue(deniedJson.contains("PERMISSION_DENIED"), deniedJson);
        assertTrue(deniedCtx.isHardPermissionDeniedOnly());

        ToolExecutionContext selfCtx = new ToolExecutionContext(employee, LocalDate.now(), Set.of(), null);
        String selfJson = entityQueryTool.execute(selfCtx, Map.of(
                "entity", "PAYROLL",
                "self", true
        ));
        assertTrue(selfJson.contains("18000000"), selfJson);
        assertFalse(selfCtx.isHardPermissionDeniedOnly());

        // Danh bạ công khai của người khác: có email/phòng ban nhưng KHÔNG lộ SĐT cá nhân
        ToolExecutionContext dirCtx = new ToolExecutionContext(employee, LocalDate.now(), Set.of(), null);
        String dirJson = entityQueryTool.execute(dirCtx, Map.of(
                "entity", "USER",
                "filter", Map.of("name", "Nguyễn Minh Anh")
        ));
        assertTrue(dirJson.contains("ceo@demo.local"));
        assertFalse(dirJson.contains("Vietcombank"), "Không được lộ thông tin ngân hàng cá nhân của người khác");
    }

    @Test
    @DisplayName("3. ReAct 2 bước thật: Địa chỉ Phòng Nhân sự -> Step 0 query DEPARTMENT (lấy branchId=1) -> Step 1 query BRANCH(id=1) -> Step 2 trả địa chỉ")
    void shouldExecuteTrueTwoStepReActLoopForDepartmentAddress() {
        when(mockClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("c1", EntityQueryTool.TOOL_NAME, Map.of(
                                "entity", "DEPARTMENT",
                                "op", "GET",
                                "filter", Map.of("name", "Phòng Hành chính Nhân sự")))
                )))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("c2", EntityQueryTool.TOOL_NAME, Map.of(
                                "entity", "BRANCH",
                                "op", "GET",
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
    @DisplayName("4. Zero-Oracle RBAC: Khi tool trả PERMISSION_DENIED -> cắt ngắn ngay ở step 0, KHÔNG gọi LLM lần 2")
    void shouldShortCircuitImmediatelyOnHardPermissionDenied() {
        when(dataScopeService.canAccessUser(eq(1L), anyString())).thenReturn(false);
        when(mockClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("c1", EntityQueryTool.TOOL_NAME, Map.of(
                                "entity", "PAYROLL",
                                "filter", Map.of("name", "Nguyễn Minh Anh")))
                )));

        Optional<ChatResponse> resp = orchestrator.runLoop("lương của Nguyễn Minh Anh bao nhiêu", employee, Set.of(), null);
        assertTrue(resp.isPresent());
        assertTrue(resp.get().getReply().contains("không có quyền"), resp.get().getReply());
        verify(mockClient, times(1)).generateWithTools(anyString(), anyList(), anyList());
    }

    @Test
    @DisplayName("5. Multi-turn Context & Policy RAG: Nạp ConversationContextGraph vào prompt lượt sau và thu thập sources từ search_policy")
    void shouldInjectEntityGraphAcrossTurnsAndCollectPolicySources() {
        // Lượt 1: tra Phòng Nhân sự -> tự động lưu DEPARTMENT(id=11) vào ConversationContextGraph
        entityQueryTool.execute(new ToolExecutionContext(employee, LocalDate.now(), Set.of(), null),
                Map.of("entity", "DEPARTMENT", "filter", Map.of("name", "Phòng Nhân sự")));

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
        assertEquals("Quy chế 2026", resp.getSources().get(0).getPolicyTitle());

        ArgumentCaptor<String> sysPromptCaptor = ArgumentCaptor.forClass(String.class);
        verify(mockClient, atLeastOnce()).generateWithTools(sysPromptCaptor.capture(), anyList(), anyList());
        assertTrue(sysPromptCaptor.getValue().contains("DEPARTMENT(id=11): Phòng Nhân sự"),
                "Prompt lượt sau phải chứa thực thể đã lưu trong ConversationContextGraph");
    }
}
