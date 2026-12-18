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

    private ConversationEntityMemory memory;
    private ActionRegistry registry;
    private GenericActionOrchestrator orchestrator;
    private User testUser;

    @BeforeEach
    void setUp() {
        memory = new ConversationEntityMemory();
        LeaveRequestContract leaveContract = new LeaveRequestContract(actionDependencyEvaluator);
        ShiftChangeRequestContract shiftContract = new ShiftChangeRequestContract();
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
        orchestrator = new GenericActionOrchestrator(registry);
        ReflectionTestUtils.setField(orchestrator, "conversationEntityMemory", memory);

        testUser = new User();
        testUser.setId(42L);
        testUser.setFullName("Nguyễn Văn A");
        testUser.setEmail("a.nv@demo.local");
    }

    @Test
    @DisplayName("1. Thiếu slot bắt buộc (chưa có ngày) -> giữ ở COLLECTING_SLOTS, không gọi evaluator, không sinh draft")
    void shouldStayInCollectingSlotsWhenMissingDates() {
        Optional<ChatResponse> res = orchestrator.orchestrateStructured(
                "CREATE_LEAVE_REQUEST",
                "START_OR_CONTINUE_ACTION",
                Map.of(),
                "tôi muốn tạo 1 đơn xin nghỉ phép",
                testUser,
                null);

        assertTrue(res.isPresent());
        assertNull(res.get().getActionDraft());
        assertTrue(res.get().getReply().contains("Ngày bắt đầu nghỉ"));
        assertEquals(DialogueState.COLLECTING_SLOTS, memory.getOrCreateDialogueSession(42L).getState());
        verifyNoInteractions(actionDependencyEvaluator);
    }

    @Test
    @DisplayName("2. Thu thập slot đa lượt cho đổi ca -> gộp đủ slot và chuyển DRAFT_PROPOSED")
    void shouldCollectShiftSlotsAcrossTurnsAndProposeDraft() {
        Optional<ChatResponse> turn1 = orchestrator.orchestrateStructured(
                "CREATE_SHIFT_CHANGE_REQUEST",
                "START_OR_CONTINUE_ACTION",
                Map.of(),
                "tôi muốn tạo đơn đổi ca",
                testUser,
                null);
        assertTrue(turn1.isPresent());
        assertNull(turn1.get().getActionDraft());
        assertEquals(DialogueState.COLLECTING_SLOTS, memory.getOrCreateDialogueSession(42L).getState());

        Optional<ChatResponse> turn2 = orchestrator.orchestrateStructured(
                "CREATE_SHIFT_CHANGE_REQUEST",
                "START_OR_CONTINUE_ACTION",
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
        orchestrator.orchestrateStructured("CREATE_LEAVE_REQUEST", "START_OR_CONTINUE_ACTION", Map.of(), "xin nghỉ", testUser, null);
        assertEquals(DialogueState.COLLECTING_SLOTS, memory.getOrCreateDialogueSession(42L).getState());

        Optional<ChatResponse> cancelRes = orchestrator.orchestrateStructured(
                "CREATE_LEAVE_REQUEST", "CANCEL_ACTION", Map.of(), "thôi hủy", testUser, null);
        assertTrue(cancelRes.isPresent());
        assertEquals(DialogueState.IDLE, memory.getOrCreateDialogueSession(42L).getState());
    }

    @Test
    @DisplayName("5. Chế độ PLAN (hỏi thăm dò) -> giải thích điều kiện và hỏi đồng ý, KHÔNG sinh actionDraft; user đồng ý mới sinh")
    void shouldHoldDraftInPlanModeUntilUserConfirms() {
        LocalDate d = LocalDate.of(LocalDate.now().getYear(), 12, 22);
        var seg = new ActionDependencyEvaluator.DateSegment(d, d, 1, 0, List.of(), false);
        when(actionDependencyEvaluator.evaluateMultiRangeLeaveDependencies(
                eq(testUser), anyList(), anySet(), anyString(), anyBoolean()))
                .thenReturn(ActionDependencyEvaluator.DependencyCheckReport.builder()
                        .isAllHoles(false)
                        .hasShiftAssigned(true)
                        .availableLeaveDays(5)
                        .deductibleWorkingDays(1)
                        .effectiveSegments(List.of(seg))
                        .build());

        var planEnv = orchestrator.orchestrateStructuredEnvelope(
                "CREATE_LEAVE_REQUEST",
                "START_OR_CONTINUE_ACTION",
                "PLAN",
                Map.of("startDate", d.toString(), "endDate", d.toString(), "reason", "Đi khám sức khỏe"),
                "ngày 22/12 mình nghỉ đi khám sức khỏe có được không?",
                testUser,
                null);
        assertTrue(planEnv.isPresent());
        assertNull(planEnv.get().draft(), "PLAN mode không được sinh ActionDraft ngay");
        assertTrue(planEnv.get().offlineFallbackText().contains("đồng ý"));
        assertEquals(DialogueState.DRAFT_PROPOSED, memory.getOrCreateDialogueSession(42L).getState());

        var execEnv = orchestrator.orchestrateStructuredEnvelope(
                "CREATE_LEAVE_REQUEST",
                "CONFIRM_ACTION",
                "EXECUTE",
                Map.of(),
                "đồng ý tạo giúp mình",
                testUser,
                null);
        assertTrue(execEnv.isPresent());
        assertNotNull(execEnv.get().draft(), "Sau khi user đồng ý phải sinh ActionDraft");
        assertEquals("READY_TO_SUBMIT", execEnv.get().draft().getStatus());
    }

    @Test
    @DisplayName("6. Thiếu lý do thật nhưng đủ ngày -> vẫn tư vấn điều kiện DB sớm và hỏi lý do, KHÔNG tự bịa 'Việc cá nhân'")
    void shouldProvideDbAdvisoryAndAskForRealReasonWhenMissingReason() {
        LocalDate d = LocalDate.of(LocalDate.now().getYear(), 12, 23);
        var seg = new ActionDependencyEvaluator.DateSegment(d, d, 1, 0, List.of(), false);
        when(actionDependencyEvaluator.evaluateMultiRangeLeaveDependencies(
                eq(testUser), anyList(), anySet(), anyString(), anyBoolean()))
                .thenReturn(ActionDependencyEvaluator.DependencyCheckReport.builder()
                        .isAllHoles(false)
                        .hasShiftAssigned(true)
                        .availableLeaveDays(4)
                        .deductibleWorkingDays(1)
                        .effectiveSegments(List.of(seg))
                        .build());

        var env = orchestrator.orchestrateStructuredEnvelope(
                "CREATE_LEAVE_REQUEST",
                "START_OR_CONTINUE_ACTION",
                "PLAN",
                Map.of("startDate", d.toString(), "endDate", d.toString()),
                "cho mình xin nghỉ ngày 23/12",
                testUser,
                null);

        assertTrue(env.isPresent());
        assertNull(env.get().draft());
        assertEquals(DialogueState.COLLECTING_SLOTS, memory.getOrCreateDialogueSession(42L).getState());
        assertNull(memory.getOrCreateDialogueSession(42L).getCollectedSlots().get("reason"));
        assertTrue(env.get().offlineFallbackText().contains("quỹ phép năm khả dụng"));
        assertTrue(env.get().offlineFallbackText().contains("Lý do xin nghỉ"));
    }

    @Test
    @DisplayName("7. Nghỉ phép vượt quỹ tính không lương -> dù đủ lý do vẫn dừng ở PLAN hỏi đồng ý trước khi sinh ActionDraft")
    void shouldRequirePlanApprovalWhenUnpaidExcessExists() {
        LocalDate d1 = LocalDate.of(LocalDate.now().getYear(), 12, 24);
        LocalDate d2 = LocalDate.of(LocalDate.now().getYear(), 12, 26);
        var seg = new ActionDependencyEvaluator.DateSegment(d1, d2, 3, 0, List.of(), false);
        when(actionDependencyEvaluator.evaluateMultiRangeLeaveDependencies(
                eq(testUser), anyList(), anySet(), anyString(), anyBoolean()))
                .thenReturn(ActionDependencyEvaluator.DependencyCheckReport.builder()
                        .isAllHoles(false)
                        .hasShiftAssigned(true)
                        .availableLeaveDays(1)
                        .deductibleWorkingDays(3)
                        .effectiveSegments(List.of(seg))
                        .build());

        var planEnv = orchestrator.orchestrateStructuredEnvelope(
                "CREATE_LEAVE_REQUEST",
                null,
                null,
                Map.of("startDate", d1.toString(), "endDate", d2.toString(), "reason", "Về quê có việc gia đình"),
                "xin nghỉ từ 24/12 đến 26/12 vì về quê có việc gia đình",
                testUser,
                null);

        assertTrue(planEnv.isPresent());
        assertNull(planEnv.get().draft(), "Có vượt quỹ không lương phải hỏi đồng ý trước khi sinh thẻ");
        assertTrue(planEnv.get().offlineFallbackText().contains("không hưởng lương"));
        assertTrue(planEnv.get().offlineFallbackText().contains("đồng ý"));
    }
}
