package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionDependencyEvaluator;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.engine.action.contract.LeaveRequestContract;
import com.attendance.module.chatbot.engine.action.contract.ShiftChangeRequestContract;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.DialogueState;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GenericActionOrchestratorTest {

    @Mock
    private ActionDependencyEvaluator actionDependencyEvaluator;

    @Mock
    private ChatModelClient chatClient;

    private ConversationEntityMemory memory;
    private ActionRegistry registry;
    private GenericActionNluService nluService;
    private GenericActionOrchestrator orchestrator;
    private User testUser;

    @BeforeEach
    void setUp() {
        memory = new ConversationEntityMemory();
        LeaveRequestContract leaveContract = new LeaveRequestContract(actionDependencyEvaluator);
        ShiftChangeRequestContract shiftContract = new ShiftChangeRequestContract();
        // Contract mới tự do để chứng minh tính mở rộng tổng quát không cần sửa Orchestrator
        ActionContract customContract = new ActionContract() {
            @Override
            public ActionType getActionType() {
                return ActionType.CREATE_SALARY_ADVANCE_REQUEST;
            }

            @Override
            public String getTitle() {
                return "Đơn đề nghị tạm ứng lương";
            }

            @Override
            public List<String> getRequiredSlots() {
                return List.of("policyCode");
            }

            @Override
            public List<SlotDefinition> getSlotDefinitions() {
                return List.of(SlotDefinition.required("policyCode", "Mã văn bản", SlotDefinition.SlotDataType.TEXT, "Mã yêu cầu"));
            }
        };

        registry = new ActionRegistry(List.of(leaveContract, shiftContract, customContract));
        nluService = new GenericActionNluService(registry, new ObjectMapper());
        ReflectionTestUtils.setField(nluService, "chatClient", chatClient);

        orchestrator = new GenericActionOrchestrator(registry, nluService);
        ReflectionTestUtils.setField(orchestrator, "conversationEntityMemory", memory);
        ReflectionTestUtils.setField(orchestrator, "chatClient", chatClient);

        testUser = new User();
        testUser.setId(42L);
        testUser.setFullName("Nguyễn Văn A");
        testUser.setEmail("a.nv@demo.local");
    }

    @Test
    @DisplayName("1. Thiếu slot bắt buộc -> giữ ở COLLECTING_SLOTS, không gọi evaluator, không sinh draft")
    void shouldStayInCollectingSlotsWhenMissingDates() {
        when(chatClient.isAvailable()).thenReturn(false);

        Optional<ChatResponse> res = orchestrator.orchestrate("tôi muốn tạo 1 đơn xin nghỉ phép", testUser, null);

        assertTrue(res.isPresent());
        assertNull(res.get().getActionDraft());
        assertTrue(res.get().getReply().contains("Ngày bắt đầu nghỉ"));
        assertEquals(DialogueState.COLLECTING_SLOTS, memory.getOrCreateDialogueSession(42L).getState());
        verifyNoInteractions(actionDependencyEvaluator);
    }

    @Test
    @DisplayName("2. Thu thập slot đa lượt cho đăng ký ca làm -> gộp đủ slot và chuyển DRAFT_PROPOSED")
    void shouldCollectShiftSlotsAcrossTurnsAndProposeDraft() {
        when(chatClient.isAvailable()).thenReturn(false);

        // Lượt 1: chưa có ngày và ca
        Optional<ChatResponse> turn1 = orchestrator.orchestrate("tôi muốn tạo đơn đăng ký ca làm", testUser, null);
        assertTrue(turn1.isPresent());
        assertNull(turn1.get().getActionDraft());
        assertEquals(DialogueState.COLLECTING_SLOTS, memory.getOrCreateDialogueSession(42L).getState());

        // Lượt 2: bổ sung ngày, ca và lý do -> tự động gộp và sinh ActionDraft kèm displayFields
        Optional<ChatResponse> turn2 = orchestrator.orchestrateStructured(
                "CREATE_SHIFT_CHANGE_REQUEST",
                null,
                Map.of("targetDate", "2026-11-18", "requestedShift", "Ca sáng", "reason", "Bận việc gia đình buổi chiều"),
                "ngày 18/11 ca sáng vì bận việc gia đình",
                testUser,
                null);
        assertTrue(turn2.isPresent());
        assertNotNull(turn2.get().getActionDraft());
        assertEquals("CREATE_SHIFT_CHANGE_REQUEST", turn2.get().getActionDraft().getActionType());
        assertFalse(turn2.get().getActionDraft().getDisplayFields().isEmpty());
        assertEquals(DialogueState.DRAFT_PROPOSED, memory.getOrCreateDialogueSession(42L).getState());
    }

    @Test
    @DisplayName("3. Đủ ngày nhưng rơi vào ngày nghỉ theo lịch (allHoles) -> Reset IDLE và giải thích trung thực")
    void shouldReturnAdvisoryWithoutDraftWhenAllHoles() {
        when(chatClient.isAvailable()).thenReturn(false);
        LocalDate d = LocalDate.of(LocalDate.now().getYear(), 11, 20);
        when(actionDependencyEvaluator.evaluateMultiRangeLeaveDependencies(
                        eq(testUser), anyList(), anySet(), anyString(), anyBoolean()))
                .thenReturn(ActionDependencyEvaluator.DependencyCheckReport.builder()
                        .isAllHoles(true)
                        .hasShiftAssigned(false)
                        .formattedAdvisoryText("Ngày 20/11 bạn không có ca làm việc nào được phân bổ.")
                        .build());

        Optional<ChatResponse> res = orchestrator.orchestrateStructured(
                "CREATE_LEAVE_REQUEST",
                null,
                Map.of("startDate", d.toString(), "endDate", d.toString(), "reason", "Việc gia đình"),
                "tôi muốn xin nghỉ ngày 20/11 vì việc gia đình",
                testUser,
                null);

        assertTrue(res.isPresent());
        assertNull(res.get().getActionDraft());
        assertTrue(res.get().getReply().contains("không có ca làm việc"));
        assertEquals(DialogueState.IDLE, memory.getOrCreateDialogueSession(42L).getState());
    }

    @Test
    @DisplayName("4. Người dùng hủy giữa chừng -> Reset phiên về IDLE")
    void shouldResetSessionOnCancel() {
        when(chatClient.isAvailable()).thenReturn(false);
        orchestrator.orchestrate("tôi muốn tạo đơn xin nghỉ phép", testUser, null);
        assertEquals(DialogueState.COLLECTING_SLOTS, memory.getOrCreateDialogueSession(42L).getState());

        Optional<ChatResponse> cancelRes = orchestrator.orchestrate("thôi hủy", testUser, null);
        assertTrue(cancelRes.isPresent());
        assertEquals(DialogueState.IDLE, memory.getOrCreateDialogueSession(42L).getState());
    }

    @Test
    @DisplayName("5. Tính tổng quát: Contract mới bất kỳ hoạt động qua LLM NLU mà không cần sửa code Orchestrator")
    void shouldHandleArbitraryNewContractViaSchemaWithoutCodeChanges() {
        when(chatClient.isAvailable()).thenReturn(true);
        when(chatClient.generateResponse(contains("Structured NLU"), contains("tạm ứng")))
                .thenReturn("{\"turnIntent\":\"START_OR_CONTINUE_ACTION\",\"actionType\":\"CREATE_SALARY_ADVANCE_REQUEST\",\"extractedSlots\":{}}");

        Optional<ChatResponse> turn1 = orchestrator.orchestrate("tôi muốn tạm ứng", testUser, null);
        assertTrue(turn1.isPresent());
        assertNull(turn1.get().getActionDraft());
        assertEquals(DialogueState.COLLECTING_SLOTS, memory.getOrCreateDialogueSession(42L).getState());

        // Lượt 2: LLM trích xuất slot policyCode -> Orchestrator tự động chuyển DRAFT_PROPOSED
        when(chatClient.generateResponse(contains("Structured NLU"), contains("QC-2026-01")))
                .thenReturn("{\"turnIntent\":\"START_OR_CONTINUE_ACTION\",\"actionType\":\"CREATE_SALARY_ADVANCE_REQUEST\",\"extractedSlots\":{\"policyCode\":\"QC-2026-01\"}}");

        Optional<ChatResponse> turn2 = orchestrator.orchestrate("mã QC-2026-01", testUser, null);
        assertTrue(turn2.isPresent());
        assertNotNull(turn2.get().getActionDraft());
        assertEquals("CREATE_SALARY_ADVANCE_REQUEST", turn2.get().getActionDraft().getActionType());
        assertEquals("QC-2026-01", turn2.get().getActionDraft().getPayload().get("policyCode"));
        assertEquals(DialogueState.DRAFT_PROPOSED, memory.getOrCreateDialogueSession(42L).getState());
    }

    @Test
    @DisplayName("6. Khi ở IDLE có suggestedActionType và người dùng đồng ý ('có') -> Vào thẳng COLLECTING_SLOTS")
    void shouldTransitionFromSuggestedActionOnUserConsent() {
        memory.getOrCreateDialogueSession(42L).suggestAction(ActionType.CREATE_LEAVE_REQUEST, java.time.Instant.now());

        Optional<ChatResponse> res = orchestrator.orchestrate("có", testUser, null);

        assertTrue(res.isPresent());
        assertEquals(DialogueState.COLLECTING_SLOTS, memory.getOrCreateDialogueSession(42L).getState());
        assertEquals(ActionType.CREATE_LEAVE_REQUEST, memory.getOrCreateDialogueSession(42L).getActiveActionType());
        assertNull(memory.getOrCreateDialogueSession(42L).getSuggestedActionType());
    }
}
