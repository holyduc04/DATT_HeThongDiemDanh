package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.leave.service.AnnualLeaveService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActionIntentParserTest {

    @Mock
    private AnnualLeaveService annualLeaveService;

    @InjectMocks
    private ActionIntentParser actionIntentParser;

    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = new User();
        testUser.setId(10L);
        testUser.setFullName("Nguyễn Văn A");
    }

    @Test
    @DisplayName("hasActionIntent returns true for leave, explanation, shift change and ot queries")
    void testHasActionIntent() {
        assertTrue(actionIntentParser.hasActionIntent("Tôi muốn xin nghỉ phép vào ngày mai"));
        assertTrue(actionIntentParser.hasActionIntent("Hôm qua tôi quên chấm công về, cần nộp giải trình"));
        assertTrue(actionIntentParser.hasActionIntent("Tôi muốn đổi ca từ sáng sang chiều"));
        assertTrue(actionIntentParser.hasActionIntent("Đăng ký làm thêm giờ tối nay"));
        assertFalse(actionIntentParser.hasActionIntent("Quy định đi muộn phạt bao nhiêu tiền?"));
    }

    @Test
    @DisplayName("parseActionDraft extracts leave request draft with date, reason and balance check")
    void testParseLeaveDraft_WithBalanceCheck() {
        AnnualLeaveService.Balance balance = new AnnualLeaveService.Balance(2026, 12, 0, 0, 0, 0, 5L);
        when(annualLeaveService.balance(eq(10L), anyInt())).thenReturn(balance);

        String message = "Tôi muốn xin nghỉ phép từ ngày 15/11/2026 đến ngày 16/11/2026 vì bị cảm cúm";
        ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft(message, testUser);

        assertNotNull(draft);
        assertEquals("CREATE_LEAVE_REQUEST", draft.getActionType());
        assertEquals("Đơn xin nghỉ phép", draft.getTitle());
        assertEquals("READY_TO_SUBMIT", draft.getStatus());
        assertEquals("2026-11-15", draft.getPayload().get("startDate"));
        assertEquals("2026-11-16", draft.getPayload().get("endDate"));
        assertTrue(draft.getPayload().get("reason").toString().contains("bị cảm cúm"));
        assertEquals(5L, draft.getPayload().get("availableLeaveDays"));
    }

    @Test
    @DisplayName("parseActionDraft warns if leave balance is insufficient")
    void testParseLeaveDraft_InsufficientBalance() {
        AnnualLeaveService.Balance balance = new AnnualLeaveService.Balance(2026, 0, 0, 0, 0, 0, 0L);
        when(annualLeaveService.balance(eq(10L), anyInt())).thenReturn(balance);

        String message = "Tôi muốn xin nghỉ phép từ ngày 15/11/2026 đến ngày 18/11/2026 do việc gia đình";
        ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft(message, testUser);

        assertNotNull(draft);
        assertEquals("CREATE_LEAVE_REQUEST", draft.getActionType());
        assertEquals("WARNING_EXCEED_BALANCE", draft.getStatus());
        assertTrue(draft.getNote().contains("vượt quá số ngày phép khả dụng"));
    }

    @Test
    @DisplayName("parseActionDraft extracts explanation draft for forgotten check-in")
    void testParseExplanationDraft() {
        String message = "Tôi muốn gửi giải trình quên điểm danh ngày 10/11/2026 vì mất thẻ";
        ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft(message, testUser);

        assertNotNull(draft);
        assertEquals("CREATE_ATTENDANCE_EXPLANATION", draft.getActionType());
        assertEquals("2026-11-10", draft.getPayload().get("attendanceDate"));
        assertTrue(draft.getPayload().get("reason").toString().contains("mất thẻ"));
    }
}
