package com.attendance.module.chatbot.service.handler;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.context.AttendanceSummaryContext;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.dto.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.Collections;

@Slf4j
@Component
@Order(40)
public class PersonalAttendanceHandler implements InquiryDomainHandler {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Override
    public boolean canHandle(UserInquiryContext context) {
        if (!context.subject().isSelf()) {
            return false;
        }
        return context.activeDomains().contains(BusinessDomain.ATTENDANCE);
    }

    @Override
    public ChatResponse handle(UserInquiryContext context) {
        String lower = context.rawMessage().toLowerCase();
        AttendanceSummaryContext att = context.attendance();
        String todayStr = context.temporal().systemNow().format(DATE_FMT);
        String fullName = context.currentUser().getFullName();

        // 1. Nếu hỏi về Thống kê đi muộn / ngày làm tháng này
        if (lower.contains("đi muộn") || lower.contains("ngày làm") || lower.contains("ngày công")) {
            int month = context.temporal().systemNow().getMonthValue();
            int year = context.temporal().systemNow().getYear();
            String reply = String.format(
                    "Chào %s,\n\nThống kê chấm công của bạn trong tháng %d/%d (tính đến ngày %s):\n"
                            + "- Số ngày đã đi làm: **%d ngày**\n"
                            + "- Số lần đi muộn: **%d lần**\n\n"
                            + "Hãy tiếp tục duy trì lịch trình làm việc chuẩn mực nhé!",
                    fullName, month, year, todayStr, att.monthWorkingDays(), att.monthLateCount()
            );
            return ChatResponse.builder().reply(reply).fallback(false).sources(Collections.emptyList()).build();
        }

        // 2. Mặc định: Hỏi về Chấm công / Check-in / Check-out hôm nay
        String reply;
        if ("Chưa chấm công".equals(att.todayStatus()) || "Chưa check-in".equals(att.todayCheckIn())) {
            reply = String.format(
                    "Chào %s,\n\nHôm nay (%s), hệ thống ghi nhận bạn **chưa chấm công** (chưa check-in). Hãy nhớ điểm danh đúng quy định nhé!",
                    fullName, todayStr
            );
        } else {
            String checkOutInfo = !"Chưa check-out".equals(att.todayCheckOut())
                    ? String.format(" và check-out lúc **%s**", att.todayCheckOut())
                    : " (hiện tại bạn **chưa check-out**)";
            reply = String.format(
                    "Chào %s,\n\nHôm nay (%s), bạn đã check-in lúc **%s** (Trạng thái: **%s**)%s.",
                    fullName, todayStr, att.todayCheckIn(), att.todayStatus(), checkOutInfo
            );
        }

        return ChatResponse.builder().reply(reply).fallback(false).sources(Collections.emptyList()).build();
    }

    @Override
    public int getOrder() {
        return 40;
    }
}
