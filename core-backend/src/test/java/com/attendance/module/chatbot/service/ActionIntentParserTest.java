package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.action.AtomicDaySlice;
import com.attendance.module.chatbot.engine.action.AtomicScheduleSegmenter;
import com.attendance.module.chatbot.engine.action.SlicingResult;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.guard.ActionGuardOrchestrator;
import com.attendance.module.leave.service.AnnualLeaveService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActionIntentParserTest {

    @Mock
    private AnnualLeaveService annualLeaveService;

    @Mock
    private AtomicScheduleSegmenter atomicScheduleSegmenter;

    @Mock
    private ActionGuardOrchestrator actionGuardOrchestrator;

    @Mock
    private ConversationEntityMemory conversationEntityMemory;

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
    @DisplayName("hasActionIntent returns true for leave, explanation, shift change, ot, appointment and anaphora queries")
    void testHasActionIntent() {
        assertTrue(actionIntentParser.hasActionIntent("Tôi muốn xin nghỉ phép vào ngày mai"));
        assertTrue(actionIntentParser.hasActionIntent("Hôm qua tôi quên chấm công về, cần nộp giải trình"));
        assertTrue(actionIntentParser.hasActionIntent("Tôi muốn đổi ca từ sáng sang chiều"));
        assertTrue(actionIntentParser.hasActionIntent("Đăng ký làm thêm giờ tối nay"));
        assertTrue(actionIntentParser.hasActionIntent("Đặt lịch hẹn với anh Tuấn lúc 14:00"));
        assertTrue(actionIntentParser.hasActionIntent("Hãy tạo cho tôi đơn để giải quyết vấn đề này"));
        assertFalse(actionIntentParser.hasActionIntent("Quy định đi muộn phạt bao nhiêu tiền?"));
        assertFalse(actionIntentParser.hasActionIntent("Quy định nghỉ phép năm thế nào?"));
        assertFalse(actionIntentParser.hasActionIntent("Nghỉ phép ốm được hưởng bao nhiêu % lương?"));
        assertFalse(actionIntentParser.hasActionIntent("Quên chấm công thì phải làm sao?"));
    }

    @Test
    @DisplayName("parseActionDraft returns null when leave dates are missing (avoids rendering empty form)")
    void testParseLeaveDraft_MissingDates_ReturnsNull() {
        String message = "Tôi muốn xin nghỉ phép";
        ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft(message, testUser);
        assertNull(draft);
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

    @Test
    @DisplayName("Đục lỗ: Phát hiện ngày nghỉ ca không tính phép và thông báo minh bạch trên thẻ Action")
    void testParseLeaveDraft_WithHolePunching() {
        AnnualLeaveService.Balance balance = new AnnualLeaveService.Balance(2026, 12, 0, 0, 0, 0, 10L);
        when(annualLeaveService.balance(eq(10L), anyInt())).thenReturn(balance);

        SlicingResult mockSlicing = SlicingResult.builder()
                .totalCalendarDays(3)
                .actualDeductibleDays(2)
                .exemptDates(List.of(LocalDate.of(2026, 11, 17)))
                .exemptExplanation("17/11/2026: Nghỉ ca xoay vòng (không có lịch làm)")
                .build();
        when(atomicScheduleSegmenter.slice(eq(10L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(mockSlicing);

        String message = "Tôi muốn xin nghỉ phép từ ngày 16/11/2026 đến ngày 18/11/2026 vì việc gia đình";
        ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft(message, testUser);

        assertNotNull(draft);
        assertEquals("CREATE_LEAVE_REQUEST", draft.getActionType());
        assertEquals("READY_TO_SUBMIT", draft.getStatus());
        assertEquals(2, draft.getPayload().get("actualDeductibleDays"));
        assertTrue(draft.getNote().contains("Đục lỗ miễn trừ: 17/11/2026: Nghỉ ca xoay vòng"));
    }

    @Test
    @DisplayName("Đục lỗ toàn phần: Nếu toàn bộ khoảng xin nghỉ là ngày nghỉ ca -> NO_ACTION_NEEDED")
    void testParseLeaveDraft_AllHoles() {
        SlicingResult allHolesResult = SlicingResult.builder()
                .totalCalendarDays(1)
                .actualDeductibleDays(0)
                .exemptDates(List.of(LocalDate.of(2026, 11, 15)))
                .exemptExplanation("15/11/2026: Nghỉ cuối tuần")
                .build();
        when(atomicScheduleSegmenter.slice(eq(10L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(allHolesResult);

        String message = "Tôi muốn xin nghỉ phép ngày 15/11/2026";
        ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft(message, testUser);

        assertNotNull(draft);
        assertEquals("NO_ACTION_NEEDED", draft.getStatus());
        assertTrue(draft.getNote().contains("không cần nộp đơn"));
    }

    @Test
    @DisplayName("Đặt lịch hẹn: Bóc tách đúng thông tin người hẹn, giờ hẹn, ngày hẹn và trạng thái AWAITING_PEER_CONFIRMATION")
    void testParseAppointmentDraft() {
        String message = "Đặt lịch hẹn với anh Tuấn vào ngày 20/11/2026 lúc 14h để trao đổi về KPI";
        ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft(message, testUser);

        assertNotNull(draft);
        assertEquals("BOOK_APPOINTMENT_REQUEST", draft.getActionType());
        assertEquals("Đặt lịch hẹn làm việc", draft.getTitle());
        assertEquals("AWAITING_PEER_CONFIRMATION", draft.getStatus());
        assertEquals("Tuấn", draft.getPayload().get("targetPersonName"));
        assertEquals("2026-11-20", draft.getPayload().get("appointmentDate"));
        assertEquals("14:00", draft.getPayload().get("startTime"));
        assertTrue(draft.getPayload().get("purpose").toString().contains("KPI"));
    }

    @Test
    @DisplayName("Phân giải đại từ chỉ xuất: Tự động kế thừa ngữ cảnh lệch phiếu lương để điền đơn điều chỉnh")
    void testParseAnaphoraDraft_PayrollDiscrepancy() {
        ChatTurnItem turn1 = new ChatTurnItem(
                "Tôi thấy phiếu lương tháng này bị lệch tiền phụ cấp",
                "Hệ thống ghi nhận bạn được hưởng 500k phụ cấp thâm niên. Bạn có muốn điều chỉnh không?",
                java.time.Instant.now()
        );

        when(conversationEntityMemory.getRecentTurns(eq(10L))).thenReturn(List.of(turn1));

        String message = "Hãy tạo cho tôi đơn để giải quyết vấn đề này";
        ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft(message, testUser);

        assertNotNull(draft);
        assertEquals("CREATE_PAYROLL_ADJUSTMENT_REQUEST", draft.getActionType());
        assertEquals("READY_TO_SUBMIT", draft.getStatus());
        assertEquals("LỆCH_PHIẾU_LƯƠNG", draft.getPayload().get("discrepancyType"));
        assertTrue(draft.getNote().contains("Tự động điền đơn đề nghị điều chỉnh lương"));
    }

    @Test
    @DisplayName("isReasonInput and extractReason accurately detect slot-filling reason messages")
    void testIsReasonInputAndExtractReason() {
        assertTrue(ActionIntentParser.isReasonInput("lý do là đi khám bệnh"));
        assertTrue(ActionIntentParser.isReasonInput("vì tôi bị sốt cao"));
        assertTrue(ActionIntentParser.isReasonInput("đi khám bệnh"));
        assertTrue(ActionIntentParser.isReasonInput("việc gia đình"));
        assertTrue(ActionIntentParser.isReasonInput("sửa lý do thành khám răng"));
        assertFalse(ActionIntentParser.isReasonInput("Quy định đi muộn phạt bao nhiêu tiền?"));

        assertEquals("Đi khám bệnh", ActionIntentParser.extractReason("lý do là đi khám bệnh"));
        assertEquals("Đi khám bệnh", ActionIntentParser.extractReason("đi khám bệnh, tôi có thể liên hệ ai"));
        assertEquals("Tôi bị sốt cao", ActionIntentParser.extractReason("vì tôi bị sốt cao"));
        assertEquals("Khám răng", ActionIntentParser.extractReason("sửa lý do thành khám răng"));
        assertEquals("Đi khám bệnh", ActionIntentParser.extractReason("đi khám bệnh"));
    }

    @Test
    @DisplayName("hasActionIntent recognizes shift registration intent and parseActionDraft returns null when dates are missing")
    void testShiftRegistrationIntent() {
        assertTrue(actionIntentParser.hasActionIntent("tôi muốn tạo đơn đăng ký ca làm"));
        assertTrue(actionIntentParser.hasActionIntent("tôi muốn đăng ký ca"));
        assertTrue(actionIntentParser.hasActionIntent("tạo đơn đổi ca"));

        // Khi người dùng chỉ nói chung chung chưa có ngày ca cụ thể -> parseActionDraft trả về null để luồng tư vấn slot-filling tiếp quản
        ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft("tôi muốn tạo đơn đăng ký ca làm", testUser);
        assertNull(draft);
    }
}
