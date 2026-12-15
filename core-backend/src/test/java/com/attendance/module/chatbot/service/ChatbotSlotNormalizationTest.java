package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.SlotNormalizer;
import com.attendance.module.chatbot.engine.action.contract.AttendanceExplanationContract;
import com.attendance.module.chatbot.engine.action.contract.OvertimeRequestContract;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.DialogueState;
import com.attendance.module.chatbot.engine.tool.ActionManagementTool;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChatbotSlotNormalizationTest {

    private OvertimeRequestContract overtimeContract;
    private AttendanceExplanationContract attendanceExplanationContract;
    private ActionRegistry actionRegistry;
    private ConversationEntityMemory memory;
    private GenericActionNluService nluService;
    private GenericActionOrchestrator actionOrchestrator;
    private ActionManagementTool actionManagementTool;
    private User testUser;

    @BeforeEach
    void setUp() {
        overtimeContract = new OvertimeRequestContract();
        attendanceExplanationContract = new AttendanceExplanationContract();
        actionRegistry = new ActionRegistry(List.of(overtimeContract, attendanceExplanationContract));
        memory = new ConversationEntityMemory();

        nluService = new GenericActionNluService(actionRegistry, new ObjectMapper());
        actionOrchestrator = new GenericActionOrchestrator(actionRegistry, nluService);
        ReflectionTestUtils.setField(actionOrchestrator, "conversationEntityMemory", memory);

        actionManagementTool = new ActionManagementTool();
        DataScopeService mockScope = mock(DataScopeService.class);
        when(mockScope.canAccessUser(org.mockito.ArgumentMatchers.anyLong(), anyString())).thenReturn(true);
        ReflectionTestUtils.setField(actionManagementTool, "actionRegistry", actionRegistry);
        ReflectionTestUtils.setField(actionManagementTool, "actionOrchestrator", actionOrchestrator);
        ReflectionTestUtils.setField(actionManagementTool, "dataScopeService", mockScope);

        testUser = new User();
        testUser.setId(99L);
        testUser.setFullName("Vũ Ngọc Mai");
        testUser.setEmail("mai.vn@demo.local");
    }

    @Test
    @DisplayName("1. SlotNormalizer: chuẩn hóa alias -> canonical key, loại key lạ, ưu tiên khóa chuẩn")
    void shouldNormalizeAliasesDropUnknownKeysAndPreferCanonical() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("date", "16/12/2026");
        raw.put("fromTime", "18h");
        raw.put("toTime", "21h");
        raw.put("reason", "Triển khai bản vá production");
        raw.put("unknownExtraField", "should-be-dropped");
        raw.put("managerName", "Đặng Hồng Nhung");

        Map<String, Object> normalized = SlotNormalizer.normalize(overtimeContract, raw);

        assertEquals("2026-12-16", normalized.get("otDate"));
        assertEquals("18:00", normalized.get("startTime"));
        assertEquals("21:00", normalized.get("endTime"));
        assertEquals("Đặng Hồng Nhung", normalized.get("managerName"));
        assertFalse(normalized.containsKey("unknownExtraField"));
        assertFalse(normalized.containsKey("date"));
        assertFalse(normalized.containsKey("fromTime"));
        assertFalse(normalized.containsKey("toTime"));

        // Khóa chuẩn luôn thắng khóa alias dù đứng sau
        Map<String, Object> conflict = new LinkedHashMap<>();
        conflict.put("date", "10/12/2026");
        conflict.put("otDate", "16/12/2026");
        Map<String, Object> conflictNorm = SlotNormalizer.normalize(overtimeContract, conflict);
        assertEquals("2026-12-16", conflictNorm.get("otDate"));

        // Alias cho AttendanceExplanationContract
        Map<String, Object> attNorm = SlotNormalizer.normalize(
                attendanceExplanationContract,
                Map.of("workDate", "12/12/2026", "reason", "Quên chấm công"));
        assertEquals("2026-12-12", attNorm.get("attendanceDate"));
        assertEquals("Quên chấm công", attNorm.get("reason"));
    }

    @Test
    @DisplayName("2. SlotNormalizer: parseTime, parseDate và stripHonorific chính xác")
    void shouldParseTimeDateAndStripHonorific() {
        assertEquals(Optional.of("14:00"), SlotNormalizer.parseTime("14h chiều"));
        assertEquals(Optional.of("14:00"), SlotNormalizer.parseTime("2h chiều"));
        assertEquals(Optional.of("14:00"), SlotNormalizer.parseTime("14h"));
        assertEquals(Optional.of("14:30"), SlotNormalizer.parseTime("14:30"));
        assertEquals(Optional.empty(), SlotNormalizer.parseTime("ngày 12/12 gặp anh Nguyễn Minh Anh"));

        assertEquals(Optional.of(LocalDate.of(2026, 12, 12)), SlotNormalizer.parseDate("12/12/2026"));
        assertEquals(Optional.of(LocalDate.of(2026, 12, 12)), SlotNormalizer.parseDate("2026-12-12"));

        assertEquals("Nguyễn Minh Anh", SlotNormalizer.stripHonorific("anh Nguyễn Minh Anh"));
        assertEquals("Đặng Hồng Nhung", SlotNormalizer.stripHonorific("chị Đặng Hồng Nhung"));
    }

    @Test
    @DisplayName("3. ActionManagementTool.specForUser: sinh danh sách slot chuẩn theo contract")
    void shouldIncludeCanonicalSlotSchemaInToolSpec() {
        ToolSpec spec = actionManagementTool.specForUser(testUser);
        assertNotNull(spec);
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) spec.parametersSchema().get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> slotsProp = (Map<String, Object>) props.get("slots");
        String desc = String.valueOf(slotsProp.get("description"));

        assertTrue(desc.contains("CREATE_OVERTIME_REQUEST"));
        assertTrue(desc.contains("otDate (DATE, bắt buộc)"));
        assertTrue(desc.contains("startTime (TIME, bắt buộc)"));
        assertTrue(desc.contains("endTime (TIME, bắt buộc)"));
        assertTrue(desc.contains("CREATE_ATTENDANCE_EXPLANATION"));
        assertTrue(desc.contains("attendanceDate (DATE, bắt buộc)"));
    }

    @Test
    @DisplayName("4. Regression CREATE_OVERTIME_REQUEST với alias {date, fromTime, toTime, reason}")
    void shouldCreateOvertimeDraftFromAliasSlots() {
        Optional<ChatResponse> res = actionOrchestrator.orchestrateStructured(
                "CREATE_OVERTIME_REQUEST",
                null,
                Map.of(
                        "date", "16/12/2026",
                        "fromTime", "18h",
                        "toTime", "21h",
                        "reason", "Hỗ trợ triển khai hệ thống"
                ),
                "đăng ký làm thêm giờ ngày 16/12/2026 từ 18h đến 21h",
                testUser,
                null);

        assertTrue(res.isPresent());
        ChatResponse.ActionDraft draft = res.get().getActionDraft();
        assertNotNull(draft);
        assertEquals("CREATE_OVERTIME_REQUEST", draft.getActionType());
        assertEquals("2026-12-16", draft.getPayload().get("otDate"));
        assertEquals("18:00", draft.getPayload().get("startTime"));
        assertEquals("21:00", draft.getPayload().get("endTime"));
    }

    @Test
    @DisplayName("5. Chốt chặn chống bịa trạng thái & chống lộ mã enum trong UnifiedAgentOrchestrator")
    void shouldOverrideHallucinatedConfirmationWhenCollectingSlots() {
        ChatbotToolRegistry toolRegistry = new ChatbotToolRegistry(List.of(actionManagementTool));
        UnifiedAgentOrchestrator agent = new UnifiedAgentOrchestrator(toolRegistry);
        ChatModelClient mockClient = mock(ChatModelClient.class);
        when(mockClient.isAvailable()).thenReturn(true);

        ToolCall call = new ToolCall(
                "call-1",
                ActionManagementTool.TOOL_NAME,
                Map.of(
                        "actionCode", "CREATE_OVERTIME_REQUEST",
                        "userUtterance", "tạo giúp tôi đơn OT ngày 16/12/2026",
                        "slots", Map.of("date", "16/12/2026")
                )
        );
        when(mockClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(call)))
                .thenReturn(new ModelTurnResult(
                        "Đã tạo đơn OT (CREATE_OVERTIME_REQUEST) cho bạn!",
                        List.of()));
        agent.setOverrideChatClient(mockClient);

        UnifiedAgentOrchestrator.AgentLoopOutcome outcome = agent.runLoopWithOutcome(
                "tạo giúp tôi đơn OT ngày 16/12/2026",
                testUser,
                Set.of(),
                "");

        assertNotNull(outcome);
        assertTrue(outcome.result().isPresent());
        ChatResponse reply = outcome.result().get().response();
        assertNotNull(reply);
        assertNull(reply.getActionDraft());
        assertFalse(reply.getReply().contains("CREATE_OVERTIME_REQUEST"));
        assertTrue(reply.getReply().contains("Giờ bắt đầu làm thêm")
                || reply.getReply().contains("Lý do"));
    }
}
