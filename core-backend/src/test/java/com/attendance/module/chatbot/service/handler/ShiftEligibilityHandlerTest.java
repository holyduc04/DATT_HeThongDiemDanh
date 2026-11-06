package com.attendance.module.chatbot.service.handler;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.*;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.schedule.model.Shift;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ShiftEligibilityHandlerTest {

    private ShiftEligibilityHandler handler;
    private User testUser;
    private Shift standardShift;
    private Shift earlyMorningShift;

    @BeforeEach
    void setUp() {
        handler = new ShiftEligibilityHandler();

        testUser = User.builder()
                .id(100L)
                .fullName("Trần Thị Thảo")
                .email("thao.tt@congty.com")
                .build();

        standardShift = Shift.builder()
                .id(1L)
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0))
                .breakEndTime(LocalTime.of(13, 30))
                .build();

        earlyMorningShift = Shift.builder()
                .id(2L)
                .shiftName("Ca sáng sớm")
                .startTime(LocalTime.of(4, 0))
                .endTime(LocalTime.of(12, 0))
                .build();
    }

    private UserInquiryContext createContext(
            String msg,
            Set<BusinessDomain> domains,
            TemporalContext temporal,
            ShiftScheduleContext shiftCtx) {
        TemporalFactCheckContext temporalFactCheck = (temporal != null)
                ? TemporalFactCheckContext.of(temporal.systemNow(), temporal.claimedTime(), temporal.claimedDate())
                : TemporalFactCheckContext.of(LocalDateTime.now(), Optional.empty(), Optional.empty());

        return new UserInquiryContext(
                msg,
                testUser,
                domains != null ? domains : EnumSet.of(BusinessDomain.SCHEDULE),
                SubjectContext.forSelf(testUser),
                temporalFactCheck,
                shiftCtx,
                AttendanceSummaryContext.empty(),
                LeaveSummaryContext.empty(),
                DirectoryDomainContext.empty(),
                PayrollSummaryContext.empty(),
                AdjustmentSummaryContext.empty(),
                DepartmentManagementContext.notManager(),
                Collections.emptyList(),
                "",
                false,
                "",
                Collections.emptyMap()
        );
    }

    @Test
    @DisplayName("Scenario 1: False premise (claimed 07:49 vs real 08:49) -> Flag premise + LATE status")
    void testPremiseDiscrepancyAndLateCheckIn() {
        LocalDateTime systemNow = LocalDateTime.of(2026, 11, 6, 8, 49, 0);
        LocalTime claimedTime = LocalTime.of(7, 49);

        TemporalContext temporal = new TemporalContext(systemNow, Optional.of(claimedTime), Optional.of(LocalDate.of(2026, 11, 6)));
        ShiftScheduleContext shiftCtx = new ShiftScheduleContext(standardShift, 15);

        UserInquiryContext context = createContext(
                "bây h là 7h49, t điểm danh lúc này có được không",
                EnumSet.of(BusinessDomain.SCHEDULE),
                temporal,
                shiftCtx
        );

        assertTrue(handler.canHandle(context));
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("08:49") && reply.contains("07:49"), "Phải chỉ ra chênh lệch giữa 08:49 và 07:49");
        assertTrue(reply.contains("Đi muộn (LATE)"), "Phải chỉ ra trạng thái Đi muộn");
        assertTrue(reply.contains("49 phút"), "Phải tính số phút đi muộn chính xác");
    }

    @Test
    @DisplayName("Scenario 2A: Early morning shift (04:00 - 12:00), user asks if shift ends at 12:00 -> Correct")
    void testShiftEndsAt12WithEarlyMorningShift() {
        LocalDateTime systemNow = LocalDateTime.of(2026, 11, 6, 6, 0, 0);
        LocalTime claimedTime = LocalTime.of(12, 0);

        TemporalContext temporal = new TemporalContext(systemNow, Optional.of(claimedTime), Optional.of(LocalDate.of(2026, 11, 6)));
        ShiftScheduleContext shiftCtx = new ShiftScheduleContext(earlyMorningShift, 15);

        UserInquiryContext context = createContext(
                "ca làm việc hôm nay của t kết thúc lúc 12h đúng không",
                EnumSet.of(BusinessDomain.SCHEDULE),
                temporal,
                shiftCtx
        );

        assertTrue(handler.canHandle(context));
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("Chính xác bạn nhé!"), "Phải xác nhận chính xác");
        assertTrue(reply.contains("Ca sáng sớm (04:00 - 12:00)"), "Phải nêu tên ca và khung giờ");
        assertTrue(reply.contains("kết thúc lúc **12:00**"), "Phải xác nhận giờ kết thúc 12:00");
    }

    @Test
    @DisplayName("Scenario 2B: Standard shift (08:00 - 17:00, break 12:00 - 13:30), user asks if shift ends at 12:00 -> Lunch break correction")
    void testShiftEndsAt12WithStandardAdminShift() {
        LocalDateTime systemNow = LocalDateTime.of(2026, 11, 6, 9, 30, 0);
        LocalTime claimedTime = LocalTime.of(12, 0);

        TemporalContext temporal = new TemporalContext(systemNow, Optional.of(claimedTime), Optional.of(LocalDate.of(2026, 11, 6)));
        ShiftScheduleContext shiftCtx = new ShiftScheduleContext(standardShift, 15);

        UserInquiryContext context = createContext(
                "ca làm việc hôm nay của t kết thúc lúc 12h đúng không",
                EnumSet.of(BusinessDomain.SCHEDULE),
                temporal,
                shiftCtx
        );

        assertTrue(handler.canHandle(context));
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("chưa chính xác bạn nhé!"), "Phải chỉ ra thông tin chưa chính xác");
        assertTrue(reply.contains("12:00 là thời điểm bắt đầu giờ nghỉ trưa"), "Phải giải thích 12:00 là giờ nghỉ trưa");
        assertTrue(reply.contains("17:00"), "Phải chỉ ra giờ tan ca chính thức là 17:00");
    }

    @Test
    @DisplayName("Scenario 2C: Shift without lunch break, user asks if shift ends at 12:00 -> Direct correction")
    void testShiftEndsAt12WithShiftWithoutBreak() {
        Shift shiftNoBreak = Shift.builder()
                .id(3L)
                .shiftName("Ca chiều")
                .startTime(LocalTime.of(13, 0))
                .endTime(LocalTime.of(21, 0))
                .build();

        LocalDateTime systemNow = LocalDateTime.of(2026, 11, 6, 10, 0, 0);
        LocalTime claimedTime = LocalTime.of(12, 0);

        TemporalContext temporal = new TemporalContext(systemNow, Optional.of(claimedTime), Optional.of(LocalDate.of(2026, 11, 6)));
        ShiftScheduleContext shiftCtx = new ShiftScheduleContext(shiftNoBreak, 15);

        UserInquiryContext context = createContext(
                "ca làm việc hôm nay của t kết thúc lúc 12h đúng không",
                EnumSet.of(BusinessDomain.SCHEDULE),
                temporal,
                shiftCtx
        );

        assertTrue(handler.canHandle(context));
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("chưa chính xác bạn nhé!"), "Phải chỉ ra sai");
        assertTrue(reply.contains("21:00"), "Phải chỉ ra kết thúc lúc 21:00");
    }

    @Test
    @DisplayName("Scenario 3: Check-in in grace period (08:10 vs shift 08:00, grace 15m) -> ON_TIME")
    void testCheckInDuringGracePeriod() {
        LocalDateTime systemNow = LocalDateTime.of(2026, 11, 6, 8, 10, 0);

        TemporalContext temporal = new TemporalContext(systemNow, Optional.empty(), Optional.of(LocalDate.of(2026, 11, 6)));
        ShiftScheduleContext shiftCtx = new ShiftScheduleContext(standardShift, 15);

        UserInquiryContext context = createContext(
                "bây giờ tôi điểm danh có được không",
                EnumSet.of(BusinessDomain.SCHEDULE),
                temporal,
                shiftCtx
        );

        assertTrue(handler.canHandle(context));
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("Đúng giờ (ON_TIME)"), "Phải tính Đúng giờ trong thời gian linh hoạt");
        assertTrue(reply.contains("thời gian linh hoạt đầu giờ"), "Phải dùng thuật ngữ thời gian linh hoạt đầu giờ");
        assertFalse(reply.contains("thời gian ân hạn"), "Tuyệt đối không dùng từ thời gian ân hạn");
    }

    @Test
    @DisplayName("Scenario 4: Check-in before shift start (07:45 vs shift 08:00) -> ON_TIME")
    void testCheckInBeforeShift() {
        LocalDateTime systemNow = LocalDateTime.of(2026, 11, 6, 7, 45, 0);

        TemporalContext temporal = new TemporalContext(systemNow, Optional.empty(), Optional.of(LocalDate.of(2026, 11, 6)));
        ShiftScheduleContext shiftCtx = new ShiftScheduleContext(standardShift, 15);

        UserInquiryContext context = createContext(
                "bây giờ tôi điểm danh có được không",
                EnumSet.of(BusinessDomain.SCHEDULE),
                temporal,
                shiftCtx
        );

        assertTrue(handler.canHandle(context));
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("Đúng giờ (ON_TIME)"), "Điểm danh trước giờ phải là Đúng giờ");
        assertTrue(reply.contains("sớm 15 phút"), "Phải nêu rõ đến sớm 15 phút");
    }

    @Test
    @DisplayName("Scenario 5: No shift scheduled for today -> OUT_TIME warning")
    void testNoShiftScheduledToday() {
        LocalDateTime systemNow = LocalDateTime.of(2026, 11, 6, 8, 30, 0);

        TemporalContext temporal = new TemporalContext(systemNow, Optional.empty(), Optional.of(LocalDate.of(2026, 11, 6)));
        ShiftScheduleContext shiftCtx = ShiftScheduleContext.empty();

        UserInquiryContext context = createContext(
                "bây giờ tôi điểm danh có được không",
                EnumSet.of(BusinessDomain.SCHEDULE),
                temporal,
                shiftCtx
        );

        assertTrue(handler.canHandle(context));
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("chưa được phân ca làm việc"), "Phải thông báo chưa phân ca");
        assertTrue(reply.contains("Ngoài ca làm việc (OUT_TIME)"), "Phải cảnh báo ngoài ca");
    }
}
