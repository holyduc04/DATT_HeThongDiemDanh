package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.leave.service.AnnualLeaveService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser nhận diện ý định tác vụ (Action Intent) và bóc tách các trường tham số (Slot Filling).
 * Tổng quát hóa cho MỌI CASE tác vụ: Đơn nghỉ phép, Đổi ca, Giải trình chấm công, Đăng ký làm thêm giờ.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActionIntentParser {

    @Autowired(required = false)
    private final AnnualLeaveService annualLeaveService;

    private static final Pattern LEAVE_INTENT = Pattern.compile(
            "(?iu).*(?:xin nghỉ|tạo đơn xin nghỉ|đăng ký nghỉ|lập đơn nghỉ|nghỉ phép|nghỉ việc riêng|nghỉ ốm).*"
    );

    private static final Pattern OT_INTENT = Pattern.compile(
            "(?iu).*(?:đăng ký làm thêm|đăng ký tăng ca|làm thêm giờ|đăng ký ot|làm ot).*"
    );

    private static final Pattern EXPLANATION_INTENT = Pattern.compile(
            "(?iu).*(?:giải trình|quên chấm công|quên điểm danh|bổ sung công|điều chỉnh công).*"
    );

    private static final Pattern SHIFT_CHANGE_INTENT = Pattern.compile(
            "(?iu).*(?:đổi ca|chuyển ca|xin đổi ca|đăng ký đổi ca).*"
    );

    public boolean hasActionIntent(String message) {
        if (message == null || message.isBlank()) return false;
        return LEAVE_INTENT.matcher(message).matches()
                || OT_INTENT.matcher(message).matches()
                || EXPLANATION_INTENT.matcher(message).matches()
                || SHIFT_CHANGE_INTENT.matcher(message).matches();
    }

    public ChatResponse.ActionDraft parseActionDraft(String message, User user) {
        if (message == null || message.isBlank()) return null;

        if (LEAVE_INTENT.matcher(message).matches()) {
            return parseLeaveDraft(message, user);
        } else if (EXPLANATION_INTENT.matcher(message).matches()) {
            return parseExplanationDraft(message, user);
        } else if (SHIFT_CHANGE_INTENT.matcher(message).matches()) {
            return parseShiftChangeDraft(message, user);
        } else if (OT_INTENT.matcher(message).matches()) {
            return parseOvertimeDraft(message, user);
        }

        return null;
    }

    private ChatResponse.ActionDraft parseLeaveDraft(String message, User user) {
        LocalDate today = LocalDate.now();
        int currentYear = today.getYear();

        LocalDate startDate = null;
        LocalDate endDate = null;

        // Trích xuất khoảng ngày "từ ngày X đến ngày Y" hoặc "từ X đến Y"
        Pattern rangePattern = Pattern.compile("(?iu)(?:từ\\s*(?:ngày)?\\s*)?(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?\\s*(?:đến|tới|-)\\s*(?:ngày\\s*)?(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?");
        Matcher rangeMatcher = rangePattern.matcher(message);

        if (rangeMatcher.find()) {
            int startDay = Integer.parseInt(rangeMatcher.group(1));
            int startMonth = Integer.parseInt(rangeMatcher.group(2));
            int startYear = rangeMatcher.group(3) != null ? Integer.parseInt(rangeMatcher.group(3)) : currentYear;

            int endDay = Integer.parseInt(rangeMatcher.group(4));
            int endMonth = Integer.parseInt(rangeMatcher.group(5));
            int endYear = rangeMatcher.group(6) != null ? Integer.parseInt(rangeMatcher.group(6)) : currentYear;

            startDate = LocalDate.of(startYear, startMonth, startDay);
            endDate = LocalDate.of(endYear, endMonth, endDay);
        } else {
            // Trích xuất ngày đơn lẻ
            Pattern singleDatePattern = Pattern.compile("(?iu)(?:ngày|hôm)\\s*(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?");
            Matcher singleMatcher = singleDatePattern.matcher(message);
            if (singleMatcher.find()) {
                int day = Integer.parseInt(singleMatcher.group(1));
                int month = Integer.parseInt(singleMatcher.group(2));
                int year = singleMatcher.group(3) != null ? Integer.parseInt(singleMatcher.group(3)) : currentYear;
                startDate = LocalDate.of(year, month, day);
                endDate = startDate;
            } else if (message.toLowerCase().contains("ngày mai")) {
                startDate = today.plusDays(1);
                endDate = startDate;
            } else if (message.toLowerCase().contains("hôm nay")) {
                startDate = today;
                endDate = startDate;
            }
        }

        // Trích xuất lý do
        String reason = "Việc cá nhân";
        Pattern reasonPattern = Pattern.compile("(?iu)(?:vì|lý do|do)\\s*([^.?!;]+)");
        Matcher reasonMatcher = reasonPattern.matcher(message);
        if (reasonMatcher.find()) {
            reason = reasonMatcher.group(1).trim();
        }

        // Xác định loại nghỉ
        String leaveTypeName = "Nghỉ phép năm";
        if (message.toLowerCase().contains("ốm") || message.toLowerCase().contains("bệnh")) {
            leaveTypeName = "Nghỉ ốm";
        } else if (message.toLowerCase().contains("việc riêng") || message.toLowerCase().contains("kết hôn") || message.toLowerCase().contains("tang")) {
            leaveTypeName = "Nghỉ việc riêng";
        } else if (message.toLowerCase().contains("không lương")) {
            leaveTypeName = "Nghỉ không hưởng lương";
        }

        // Kiểm tra số ngày làm việc thực tế
        int workingDays = 0;
        if (startDate != null && endDate != null) {
            LocalDate cur = startDate;
            while (!cur.isAfter(endDate)) {
                if (cur.getDayOfWeek() != DayOfWeek.SATURDAY && cur.getDayOfWeek() != DayOfWeek.SUNDAY) {
                    workingDays++;
                }
                cur = cur.plusDays(1);
            }
        }

        // Kiểm tra số ngày phép còn lại của nhân viên
        long availableDays = 12;
        if (user != null && user.getId() != null && annualLeaveService != null) {
            try {
                var balance = annualLeaveService.balance(user.getId(), currentYear);
                if (balance != null) {
                    availableDays = balance.availableDays();
                }
            } catch (Exception e) {
                log.warn("Không thể tra cứu số dư ngày phép cho user {}: {}", user.getId(), e.getMessage());
            }
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("leaveTypeName", leaveTypeName);
        payload.put("startDate", startDate != null ? startDate.toString() : null);
        payload.put("endDate", endDate != null ? endDate.toString() : null);
        payload.put("totalDays", workingDays > 0 ? workingDays : 1);
        payload.put("availableLeaveDays", availableDays);
        payload.put("reason", reason);

        boolean ready = (startDate != null && endDate != null);
        String status = ready ? "READY_TO_SUBMIT" : "NEED_MORE_INFO";

        String note;
        if (ready) {
            if ("Nghỉ phép năm".equalsIgnoreCase(leaveTypeName) && workingDays > availableDays) {
                status = "WARNING_EXCEED_BALANCE";
                note = String.format("Cảnh báo: Dự kiến nghỉ %d ngày làm việc nhưng số phép năm còn lại chỉ có %d ngày (vượt quá số ngày phép khả dụng).",
                        workingDays, availableDays);
            } else {
                note = String.format("Dự kiến nghỉ: %s đến %s (tổng cộng %d ngày làm việc). Số phép năm hiện có: %d ngày.",
                        startDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                        endDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                        workingDays, availableDays);
            }
        } else {
            note = "Chưa xác định đủ ngày bắt đầu và kết thúc nghỉ.";
        }

        return ChatResponse.ActionDraft.builder()
                .actionType("CREATE_LEAVE_REQUEST")
                .title("Đơn xin nghỉ phép")
                .status(status)
                .payload(payload)
                .actionUrl(startDate != null ? String.format("/leave?action=create&start=%s&end=%s", startDate, endDate) : "/leave?action=create")
                .confirmButtonText("Xác nhận gửi duyệt ngay")
                .cancelButtonText("Hủy bỏ")
                .note(note)
                .build();
    }

    private ChatResponse.ActionDraft parseExplanationDraft(String message, User user) {
        LocalDate date = LocalDate.now();
        Pattern datePattern = Pattern.compile("(?iu)(?:ngày|hôm)\\s*(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?");
        Matcher m = datePattern.matcher(message);
        if (m.find()) {
            int d = Integer.parseInt(m.group(1));
            int mo = Integer.parseInt(m.group(2));
            int y = m.group(3) != null ? Integer.parseInt(m.group(3)) : date.getYear();
            date = LocalDate.of(y, mo, d);
        } else if (message.toLowerCase().contains("hôm qua")) {
            date = date.minusDays(1);
        }

        String reason = "Quên điểm danh / Sự cố kỹ thuật";
        Pattern reasonPattern = Pattern.compile("(?iu)(?:vì|lý do|do)\\s*([^.?!;]+)");
        Matcher rm = reasonPattern.matcher(message);
        if (rm.find()) {
            reason = rm.group(1).trim();
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetDate", date.toString());
        payload.put("attendanceDate", date.toString());
        payload.put("explanationType", "QUÊN_CHẤM_CÔNG");
        payload.put("reason", reason);

        return ChatResponse.ActionDraft.builder()
                .actionType("CREATE_ATTENDANCE_EXPLANATION")
                .title("Đơn giải trình chấm công")
                .status("READY_TO_SUBMIT")
                .payload(payload)
                .actionUrl("/attendance/explanation?date=" + date)
                .confirmButtonText("Gửi giải trình")
                .cancelButtonText("Hủy bỏ")
                .note("Giải trình chấm công ngày " + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .build();
    }

    private ChatResponse.ActionDraft parseShiftChangeDraft(String message, User user) {
        LocalDate date = LocalDate.now().plusDays(1);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetDate", date.toString());
        payload.put("reason", "Đổi ca theo nhu cầu cá nhân");

        return ChatResponse.ActionDraft.builder()
                .actionType("CREATE_SHIFT_CHANGE")
                .title("Đơn xin đổi ca làm việc")
                .status("READY_TO_SUBMIT")
                .payload(payload)
                .actionUrl("/schedule/shift-change?date=" + date)
                .confirmButtonText("Xác nhận đổi ca")
                .cancelButtonText("Hủy bỏ")
                .note("Đổi ca làm việc dự kiến ngày " + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .build();
    }

    private ChatResponse.ActionDraft parseOvertimeDraft(String message, User user) {
        LocalDate date = LocalDate.now();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetDate", date.toString());
        payload.put("reason", "Tăng ca xử lý tiến độ dự án");

        return ChatResponse.ActionDraft.builder()
                .actionType("CREATE_OVERTIME_REGISTRATION")
                .title("Đơn đăng ký làm thêm giờ (OT)")
                .status("READY_TO_SUBMIT")
                .payload(payload)
                .actionUrl("/attendance/overtime?date=" + date)
                .confirmButtonText("Đăng ký làm thêm")
                .cancelButtonText("Hủy bỏ")
                .note("Đăng ký OT ngày " + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .build();
    }
}
