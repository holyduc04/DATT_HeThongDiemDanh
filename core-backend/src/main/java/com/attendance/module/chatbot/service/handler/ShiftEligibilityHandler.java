package com.attendance.module.chatbot.service.handler;

import com.attendance.module.chatbot.context.CheckInEligibility;
import com.attendance.module.chatbot.context.ShiftScheduleContext;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.schedule.model.Shift;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;

@Slf4j
@Component
@Order(20)
public class ShiftEligibilityHandler implements InquiryDomainHandler {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public boolean canHandle(UserInquiryContext context) {
        if (!context.subject().isSelf()) {
            return false;
        }
        return context.activeDomains().contains(com.attendance.module.chatbot.context.BusinessDomain.SCHEDULE);
    }

    @Override
    public ChatResponse handle(UserInquiryContext context) {
        String lower = context.rawMessage().toLowerCase();
        ShiftScheduleContext shiftCtx = context.shift();

        if (!shiftCtx.hasShift()) {
            return ChatResponse.builder()
                    .reply("Hôm nay bạn chưa được phân ca làm việc nào trên hệ thống (hoặc là ngày nghỉ). "
                            + "Nếu điểm danh lúc này sẽ bị tính Ngoài ca làm việc (OUT_TIME). "
                            + "Bạn vui lòng liên hệ Trưởng phòng nếu cần xếp ca bổ sung nhé!")
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .build();
        }

        Shift shift = shiftCtx.shift();
        LocalTime shiftStart = shift.getStartTime();
        LocalTime shiftEnd = shift.getEndTime();
        LocalTime systemTime = context.temporal().systemNow().toLocalTime();

        // 1. NẾU LÀ CÂU HỎI VỀ GIỜ KẾT THÚC / TAN CA
        if (lower.contains("kết thúc") || lower.contains("tan ca") || lower.contains("mấy giờ về")) {
            return handleShiftEndQuestion(context, shift, shiftStart, shiftEnd);
        }

        // 2. NẾU LÀ CÂU HỎI VỀ GIỜ VÀO CA / BẮT ĐẦU
        if (lower.contains("bắt đầu") || lower.contains("vào ca")) {
            return handleShiftStartQuestion(context, shift, shiftStart, shiftEnd);
        }

        // 3. NẾU LÀ CÂU HỎI TÍNH HỢP LỆ KHI ĐIỂM DANH LÚC NÀY
        return handleCheckInEligibility(context, shiftCtx, shift, shiftStart, shiftEnd, systemTime);
    }

    private ChatResponse handleShiftEndQuestion(UserInquiryContext context, Shift shift, LocalTime shiftStart, LocalTime shiftEnd) {
        String reply;
        if (context.temporal().claimedTime().isPresent()) {
            LocalTime claimedTime = context.temporal().claimedTime().get();

            if (claimedTime.getHour() == shiftEnd.getHour() && claimedTime.getMinute() == shiftEnd.getMinute()) {
                reply = String.format(
                        "**Chính xác bạn nhé!** Hôm nay bạn được phân công làm **%s (%s - %s)**. Ca của bạn sẽ kết thúc lúc **%s**.",
                        shift.getShiftName(), shiftStart.format(TIME_FMT), shiftEnd.format(TIME_FMT), shiftEnd.format(TIME_FMT)
                );
            } else if (shift.getBreakStartTime() != null
                    && claimedTime.getHour() == shift.getBreakStartTime().getHour()
                    && claimedTime.getMinute() == shift.getBreakStartTime().getMinute()) {
                String breakEndStr = shift.getBreakEndTime() != null ? shift.getBreakEndTime().format(TIME_FMT) : "kết thúc nghỉ";
                reply = String.format(
                        "Thông tin chưa chính xác bạn nhé! Hôm nay bạn làm **%s (%s - %s)**:\n"
                                + "- Mốc **%s** chỉ là 12:00 là thời điểm bắt đầu giờ nghỉ trưa (nghỉ trưa từ %s đến %s).\n"
                                + "- Ca làm việc thực tế của bạn sẽ kết thúc lúc **%s** bạn nhé!",
                        shift.getShiftName(), shiftStart.format(TIME_FMT), shiftEnd.format(TIME_FMT),
                        claimedTime.format(TIME_FMT), claimedTime.format(TIME_FMT), breakEndStr,
                        shiftEnd.format(TIME_FMT)
                );
            } else {
                reply = String.format(
                        "Thông tin chưa chính xác bạn nhé! Hôm nay bạn làm **%s (%s - %s)**. Ca làm việc của bạn kết thúc lúc **%s**.",
                        shift.getShiftName(), shiftStart.format(TIME_FMT), shiftEnd.format(TIME_FMT), shiftEnd.format(TIME_FMT)
                );
            }
        } else {
            reply = String.format(
                    "Hôm nay bạn làm **%s (%s - %s)**. Ca làm việc của bạn sẽ kết thúc lúc **%s**.",
                    shift.getShiftName(), shiftStart.format(TIME_FMT), shiftEnd.format(TIME_FMT), shiftEnd.format(TIME_FMT)
            );
        }

        return ChatResponse.builder().reply(reply).fallback(false).sources(Collections.emptyList()).build();
    }

    private ChatResponse handleShiftStartQuestion(UserInquiryContext context, Shift shift, LocalTime shiftStart, LocalTime shiftEnd) {
        String reply = String.format(
                "Hôm nay bạn được phân công làm **%s (%s - %s)**. Ca của bạn bắt đầu lúc **%s** (thời gian ân hạn linh hoạt đến **%s**).",
                shift.getShiftName(), shiftStart.format(TIME_FMT), shiftEnd.format(TIME_FMT),
                shiftStart.format(TIME_FMT), shiftStart.plusMinutes(15).format(TIME_FMT)
        );
        return ChatResponse.builder().reply(reply).fallback(false).sources(Collections.emptyList()).build();
    }

    private ChatResponse handleCheckInEligibility(UserInquiryContext context, ShiftScheduleContext shiftCtx, Shift shift, LocalTime shiftStart, LocalTime shiftEnd, LocalTime systemTime) {
        StringBuilder sb = new StringBuilder();

        // Kiểm tra tiền đề sai về thời gian (Premise Fact-check)
        if (context.temporal().hasTimeDiscrepancy()) {
            LocalTime claimed = context.temporal().claimedTime().get();
            sb.append(String.format("Ủa bạn ơi, hiện tại **đồng hồ hệ thống công ty đã là %s** rồi chứ không phải %s đâu nhé! 😄\n\n",
                    systemTime.format(TIME_FMT), claimed.format(TIME_FMT)));
            sb.append(String.format("Với thời gian thực tế **%s** này:\n", systemTime.format(TIME_FMT)));
        }

        CheckInEligibility eligibility = shiftCtx.evaluate(systemTime);
        LocalTime graceDeadline = shiftStart.plusMinutes(shiftCtx.gracePeriodMinutes());

        switch (eligibility) {
            case EARLY_VALID -> {
                long earlyMinutes = Duration.between(systemTime, shiftStart).toMinutes();
                sb.append(String.format(
                        "Hoàn toàn được bạn nhé! Ca của bạn là **%s (%s - %s)**. "
                                + "Bây giờ là **%s** (đến sớm %d phút), bạn điểm danh lúc này hoàn toàn hợp lệ và hệ thống sẽ ghi nhận là **Đúng giờ (ON_TIME)**!",
                        shift.getShiftName(), shiftStart.format(TIME_FMT), shiftEnd.format(TIME_FMT), systemTime.format(TIME_FMT), earlyMinutes
                ));
            }
            case ON_TIME_WITHIN_GRACE -> sb.append(String.format(
                    "Được bạn nhé! Ca của bạn là **%s (%s - %s)**. "
                            + "Bây giờ là **%s** (đang trong thời gian linh hoạt đầu giờ cho phép đến **%s**), bạn điểm danh lúc này vẫn được ghi nhận là **Đúng giờ (ON_TIME)**!",
                    shift.getShiftName(), shiftStart.format(TIME_FMT), shiftEnd.format(TIME_FMT),
                    systemTime.format(TIME_FMT), graceDeadline.format(TIME_FMT)
            ));
            case LATE -> {
                long lateMinutes = Duration.between(shiftStart, systemTime).toMinutes();
                sb.append(String.format(
                        "Bạn vẫn có thể quét mặt check-in được (vì chưa hết ca %s), **TUY NHIÊN**:\n"
                                + "- Ca hôm nay của bạn là **%s (%s - %s)**, đã bắt đầu từ lúc **%s** (hạn ân hạn đến **%s**).\n"
                                + "- Bây giờ là **%s**, bạn đã vào muộn **%d phút** nên hệ thống sẽ ghi nhận trạng thái là **Đi muộn (LATE)** bạn nhé!",
                        shiftEnd.format(TIME_FMT), shift.getShiftName(), shiftStart.format(TIME_FMT), shiftEnd.format(TIME_FMT),
                        shiftStart.format(TIME_FMT), graceDeadline.format(TIME_FMT),
                        systemTime.format(TIME_FMT), lateMinutes
                ));
            }
            case OUT_OF_SHIFT -> sb.append(String.format(
                    "Hiện tại đồng hồ là **%s**, đã quá giờ tan ca (%s) của ca **%s (%s - %s)**. "
                            + "Nếu điểm danh lúc này, hệ thống sẽ ghi nhận trạng thái Ngoài ca làm việc (OUT_TIME).",
                    systemTime.format(TIME_FMT), shiftEnd.format(TIME_FMT),
                    shift.getShiftName(), shiftStart.format(TIME_FMT), shiftEnd.format(TIME_FMT)
            ));
            case NO_SHIFT -> sb.append("Hôm nay bạn không có lịch phân ca làm việc nào trên hệ thống.");
        }

        return ChatResponse.builder().reply(sb.toString().trim()).fallback(false).sources(Collections.emptyList()).build();
    }

    @Override
    public int getOrder() {
        return 20;
    }
}
