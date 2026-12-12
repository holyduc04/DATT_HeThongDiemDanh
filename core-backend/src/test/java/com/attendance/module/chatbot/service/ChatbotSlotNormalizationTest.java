package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.SlotNormalizer;
import com.attendance.module.chatbot.engine.action.contract.AppointmentBookingContract;
import com.attendance.module.chatbot.engine.action.contract.AttendanceExplanationContract;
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

    private AppointmentBookingContract appointmentContract;
    private AttendanceExplanationContract attendanceExplanationContract;
    private ActionRegistry actionRegistry;
    private ConversationEntityMemory memory;
    private GenericActionNluService nluService;
    private GenericActionOrchestrator actionOrchestrator;
    private ActionManagementTool actionManagementTool;
    private User testUser;

    @BeforeEach
    void setUp() {
        appointmentContract = new AppointmentBookingContract();
        attendanceExplanationContract = new AttendanceExplanationContract();
        actionRegistry = new ActionRegistry(List.of(appointmentContract, attendanceExplanationContract));
        memory = new ConversationEntityMemory();

        nluService = new GenericActionNluService(actionRegistry, new ObjectMapper());
        actionOrchestrator = new GenericActionOrchestrator(actionRegistry, nluService);
        ReflectionTestUtils.setField(actionOrchestrator, "conversationEntityMemory", memory);

        actionManagementTool = new ActionManagementTool();
        ReflectionTestUtils.setField(actionManagementTool, "actionRegistry", actionRegistry);
        ReflectionTestUtils.setField(actionManagementTool, "actionOrchestrator", actionOrchestrator);

        testUser = new User();
        testUser.setId(99L);
        testUser.setFullName("Vũ Ngọc Mai");
        testUser.setEmail("mai.vn@demo.local");
    }

    @Test
    @DisplayName("1. SlotNormalizer: chuẩn hóa alias -> canonical key, loại key lạ, ưu tiên khóa chuẩn")
    void shouldNormalizeAliasesDropUnknownKeysAndPreferCanonical() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("date", "12/12/2026");
        raw.put("time", "14h chiều");
        raw.put("recipientName", "anh Nguyễn Minh Anh");
        raw.put("unknownExtraField", "should-be-dropped");
        raw.put("managerName", "Đặng Hồng Nhung");

        Map<String, Object> normalized = SlotNormalizer.normalize(appointmentContract, raw);

        assertEquals("2026-12-12", normalized.get("appointmentDate"));
        assertEquals("14:00", normalized.get("startTime"));
        assertEquals("Nguyễn Minh Anh", normalized.get("targetPersonName"));
        assertEquals("Đặng Hồng Nhung", normalized.get("managerName"));
        assertFalse(normalized.containsKey("unknownExtraField"));
        assertFalse(normalized.containsKey("date"));
        assertFalse(normalized.containsKey("time"));
        assertFalse(normalized.containsKey("recipientName"));

        // Khóa chuẩn luôn thắng khóa alias dù đứng sau
        Map<String, Object> conflict = new LinkedHashMap<>();
        conflict.put("date", "10/12/2026");
        conflict.put("appointmentDate", "12/12/2026");
        Map<String, Object> conflictNorm = SlotNormalizer.normalize(appointmentContract, conflict);
        assertEquals("2026-12-12", conflictNorm.get("appointmentDate"));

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
        assertEquals(Optional.empty(), SlotNormalizer.parseTime("ngày 12/12 hẹn anh Nguyễn Minh Anh"));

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

        assertTrue(desc.contains("BOOK_APPOINTMENT_REQUEST"));
        assertTrue(desc.contains("targetPersonName (ENTITY_USER, bắt buộc)"));
        assertTrue(desc.contains("appointmentDate (DATE, bắt buộc)"));
        assertTrue(desc.contains("startTime (TIME, bắt buộc)"));
        assertTrue(desc.contains("CREATE_ATTENDANCE_EXPLANATION"));
        assertTrue(desc.contains("attendanceDate (DATE, bắt buộc)"));
    }

    @Test
    @DisplayName("4. Regression BOOK_APPOINTMENT_REQUEST với alias {date, time} và {appointmentDate, appointmentTime, recipientName}")
    void shouldCreateAppointmentDraftFromAliasSlots() {
        // Case A: alias {date, time} + tên người trong utterance
        Optional<ChatResponse> resA = actionOrchestrator.orchestrateStructured(
                "BOOK_APPOINTMENT_REQUEST",
                null,
                Map.of("date", "12/12/2026", "time", "2h chiều"),
                "đặt lịch hẹn với anh Nguyễn Minh Anh",
                testUser,
                null);

        assertTrue(resA.isPresent());
        ChatResponse.ActionDraft draftA = resA.get().getActionDraft();
        assertNotNull(draftA);
        assertEquals("BOOK_APPOINTMENT_REQUEST", draftA.getActionType());
        assertEquals("Nguyễn Minh Anh", draftA.getPayload().get("targetPersonName"));
        assertEquals("2026-12-12", draftA.getPayload().get("appointmentDate"));
        assertEquals("14:00", draftA.getPayload().get("startTime"));

        // Reset session cho Case B
        memory.getOrCreateDialogueSession(testUser.getId()).reset(java.time.Instant.now());

        // Case B: alias {appointmentDate, appointmentTime, recipientName}
        Optional<ChatResponse> resB = actionOrchestrator.orchestrateStructured(
                "BOOK_APPOINTMENT_REQUEST",
                null,
                Map.of(
                        "appointmentDate", "12/12/2026",
                        "appointmentTime", "14h chiều",
                        "recipientName", "anh Nguyễn Minh Anh"
                ),
                "đặt lịch",
                testUser,
                null);

        assertTrue(resB.isPresent());
        ChatResponse.ActionDraft draftB = resB.get().getActionDraft();
        assertNotNull(draftB);
        assertEquals("Nguyễn Minh Anh", draftB.getPayload().get("targetPersonName"));
        assertEquals("2026-12-12", draftB.getPayload().get("appointmentDate"));
        assertEquals("14:00", draftB.getPayload().get("startTime"));
    }

    @Test
    @DisplayName("5. Regression đa lượt: đang COLLECTING_SLOTS trả lời '14h chiều' -> ghép startTime và sinh ActionDraft")
    void shouldCollectStartTimeFromShortReplyAndProduceDraft() {
        // Lượt 1: thiếu startTime -> COLLECTING_SLOTS, chưa có draft
        Optional<ActionStateEnvelope> turn1 = actionOrchestrator.orchestrateStructuredEnvelope(
                "BOOK_APPOINTMENT_REQUEST",
                null,
                Map.of("date", "12/12/2026", "recipientName", "anh Nguyễn Minh Anh"),
                "đặt lịch hẹn với anh Nguyễn Minh Anh ngày 12/12/2026",
                testUser,
                null);

        assertTrue(turn1.isPresent());
        assertEquals(DialogueState.COLLECTING_SLOTS.name(), turn1.get().lifecycleState());
        assertNull(turn1.get().draft());
        assertTrue(turn1.get().missingSlots().contains("startTime"));

        // Lượt 2: người dùng chỉ trả lời "14h chiều", LLM không truyền slots -> deterministic NLU trích startTime="14:00"
        Optional<ActionStateEnvelope> turn2 = actionOrchestrator.orchestrateStructuredEnvelope(
                "BOOK_APPOINTMENT_REQUEST",
                null,
                null,
                "14h chiều",
                testUser,
                null);

        assertTrue(turn2.isPresent());
        assertNotNull(turn2.get().draft());
        assertEquals("Nguyễn Minh Anh", turn2.get().draft().getPayload().get("targetPersonName"));
        assertEquals("2026-12-12", turn2.get().draft().getPayload().get("appointmentDate"));
        assertEquals("14:00", turn2.get().draft().getPayload().get("startTime"));
    }

    @Test
    @DisplayName("6. Chốt chặn chống bịa trạng thái trong UnifiedAgentOrchestrator khi còn thiếu slot")
    void shouldOverrideHallucinatedConfirmationWhenCollectingSlots() {
        ChatbotToolRegistry toolRegistry = new ChatbotToolRegistry(List.of(actionManagementTool));
        UnifiedAgentOrchestrator agent = new UnifiedAgentOrchestrator(toolRegistry);
        ChatModelClient mockClient = mock(ChatModelClient.class);
        when(mockClient.isAvailable()).thenReturn(true);

        ToolCall call = new ToolCall(
                "call-1",
                ActionManagementTool.TOOL_NAME,
                Map.of(
                        "actionCode", "BOOK_APPOINTMENT_REQUEST",
                        "userUtterance", "đặt lịch hẹn với anh Nguyễn Minh Anh ngày 12/12/2026",
                        "slots", Map.of("date", "12/12/2026", "recipientName", "anh Nguyễn Minh Anh")
                )
        );
        when(mockClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(call)))
                .thenReturn(new ModelTurnResult(
                        "Đang tiến hành đặt lịch hẹn với anh Nguyễn Minh Anh ngày 12/12/2026 và sẽ thông báo khi xong!",
                        List.of()));
        agent.setOverrideChatClient(mockClient);

        UnifiedAgentOrchestrator.AgentLoopOutcome outcome = agent.runLoopWithOutcome(
                "đặt lịch hẹn với anh Nguyễn Minh Anh ngày 12/12/2026",
                testUser,
                Set.of(),
                null);

        assertTrue(outcome.result().isPresent());
        ChatResponse response = outcome.result().get().response();
        assertNull(response.getActionDraft());
        assertFalse(response.getReply().contains("Đang tiến hành đặt lịch"));
        assertTrue(response.getReply().contains("Giờ bắt đầu"));
    }
}
