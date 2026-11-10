package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.AtomicScheduleSegmenter;
import com.attendance.module.chatbot.engine.action.SlicingResult;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.guard.ActionGuardOrchestrator;
import com.attendance.module.chatbot.engine.guard.GuardResult;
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
 * Tổng quát hóa cho MỌI CASE tác vụ: Đơn nghỉ phép, Đổi ca, Giải trình chấm công, Đăng ký làm thêm giờ,
 * Đặt lịch hẹn làm việc, Khiếu nại/điều chỉnh phiếu lương.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActionIntentParser {

    @Autowired(required = false)
    private final AnnualLeaveService annualLeaveService;

    @Autowired(required = false)
    private final AtomicScheduleSegmenter atomicScheduleSegmenter;

    @Autowired(required = false)
    private final ActionGuardOrchestrator actionGuardOrchestrator;

    @Autowired(required = false)
    private final ConversationEntityMemory conversationEntityMemory;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private static final Pattern POLICY_INQUIRY_PATTERN = Pattern.compile(
            "(?iu).*(?:quy định|quy chế|chính sách|nội quy|thế nào|như thế nào|bao nhiêu|có được|được không|thủ tục|hỏi về|tìm hiểu|hướng dẫn|mức phạt|tiền phạt|cách tính|sao lại|là gì).*"
    );

    private static final Pattern LEAVE_ACTION_INTENT = Pattern.compile(
            "(?iu).*(?:tạo đơn|lập đơn|làm đơn|nộp đơn|gửi đơn|đăng ký)\\s+(?:xin\\s+)?(?:nghỉ|nghỉ phép|nghỉ ốm|nghỉ việc riêng|nghỉ không lương).*"
            + "|(?iu).*(?:tôi\\s+)?(?:muốn|cần)?\\s*(?:xin\\s+)?(?:nghỉ|nghỉ phép|nghỉ ốm|nghỉ việc riêng|nghỉ không lương).*"
    );

    private static final Pattern OT_ACTION_INTENT = Pattern.compile(
            "(?iu).*(?:tạo đơn|lập đơn|đăng ký)\\s+(?:làm thêm|tăng ca|ot|làm ot).*"
            + "|(?iu).*(?:đăng ký làm thêm|đăng ký tăng ca|đăng ký ot).*"
    );

    private static final Pattern EXPLANATION_ACTION_INTENT = Pattern.compile(
            "(?iu).*(?:tạo đơn|lập đơn|nộp|gửi)\\s+giải trình.*"
            + "|(?iu).*(?:quên chấm công|quên điểm danh)\\s+(?:về|vào|hôm|ngày|lúc).*"
    );

    private static final Pattern SHIFT_CHANGE_ACTION_INTENT = Pattern.compile(
            "(?iu).*(?:tạo đơn|lập đơn|xin|đăng ký|muốn|cần)\\s+đổi ca.*"
            + "|(?iu).*đổi ca\\s+(?:từ|sang|ngày|cho).*"
    );

    private static final Pattern APPOINTMENT_INTENT = Pattern.compile(
            "(?iu).*(?:đặt lịch hẹn|hẹn gặp|lên lịch hẹn|tạo cuộc hẹn|book lịch|hẹn làm việc).*"
    );

    private static final Pattern ANAPHORA_INTENT = Pattern.compile(
            "(?iu).*(?:tạo(?:\\s+cho\\s+tôi)?\\s+đơn\\s+(?:để\\s+)?(?:giải quyết|xử lý)\\s+vấn đề\\s+này|tạo\\s+đơn\\s+này|lập\\s+đơn\\s+này|tạo\\s+đơn\\s+khiếu\\s+nại).*"
    );

    public boolean hasActionIntent(String message) {
        if (message == null || message.isBlank()) return false;

        // Nếu là câu hỏi tìm hiểu quy chế thuần túy mà không có động từ hành động tạo đơn -> Trả về false để chuyển sang RAG
        boolean hasDirectActionVerb = Pattern.compile("(?iu).*(?:tạo đơn|lập đơn|làm đơn|nộp đơn|gửi đơn|đăng ký|đặt lịch|hẹn gặp|book lịch|giải quyết vấn đề này).*").matcher(message).matches();
        if (POLICY_INQUIRY_PATTERN.matcher(message).matches() && !hasDirectActionVerb) {
            return false;
        }

        return LEAVE_ACTION_INTENT.matcher(message).matches()
                || OT_ACTION_INTENT.matcher(message).matches()
                || EXPLANATION_ACTION_INTENT.matcher(message).matches()
                || SHIFT_CHANGE_ACTION_INTENT.matcher(message).matches()
                || APPOINTMENT_INTENT.matcher(message).matches()
                || ANAPHORA_INTENT.matcher(message).matches();
    }

    public boolean isDirectActionCommand(String message) {
        if (message == null || message.isBlank()) return false;
        return Pattern.compile("(?iu).*(?:tạo đơn|lập đơn|làm đơn|nộp đơn|gửi đơn|hãy tạo|tạo form|lập form|đặt lịch|hẹn gặp|book lịch|đồng ý|ừ tạo|có, tạo|tạo giúp|xác nhận tạo|giúp tôi tạo|làm giúp|tạo đi).*").matcher(message).matches();
    }

    public boolean isUserConsent(String message) {
        if (message == null || message.isBlank()) return false;
        String trimmed = message.trim().toLowerCase();
        return trimmed.equals("có") || trimmed.equals("ừ") || trimmed.equals("ok") || trimmed.equals("đồng ý")
                || trimmed.equals("đúng") || trimmed.equals("tạo đi")
                || trimmed.contains("tạo giúp") || trimmed.contains("nhờ bạn tạo")
                || trimmed.contains("tạo cho tôi") || trimmed.contains("tạo đơn đi")
                || trimmed.contains("giúp tôi") || trimmed.startsWith("có,") || trimmed.startsWith("ừ,");
    }

    public static boolean isReasonInput(String message) {
        if (message == null || message.isBlank()) return false;
        String lower = message.trim().toLowerCase();
        if (lower.matches("(?iu).*(?:quy định|quy chế|chính sách|bao nhiêu|ai là|danh sách|hướng dẫn|thế nào|tiền phạt|mức phạt).*")) {
            return false;
        }
        return lower.matches("(?iu).*(?:lý do|nghỉ vì|vì|do|khám bệnh|đi khám|khám răng|ốm|sốt|đau|bệnh|việc gia đình|việc cá nhân|việc riêng|bận việc|nhà có việc|đám cưới|đám tang).*")
                || lower.startsWith("lý do")
                || lower.startsWith("vì ")
                || lower.startsWith("do ");
    }

    public static String extractReason(String message) {
        if (message == null || message.isBlank()) return "Việc cá nhân";
        String trimmed = message.trim();
        Pattern prefix = Pattern.compile("(?iu)^(?:sửa lý do(?:\\s+thành|:)?|đổi lý do(?:\\s+thành|:)?|lý do(?:\\s+là|:)?|nghỉ vì|vì|do|để|nghỉ để|tôi bị|mình bị|em bị)\\s*");
        String cleaned = prefix.matcher(trimmed).replaceFirst("").trim();

        // Tách mệnh đề câu hỏi hoặc vế sau nếu có dấu phẩy / chấm hỏi / liên từ hỏi
        // Ví dụ: "đi khám bệnh, tôi có thể liên hệ ai" -> lý do là "Đi khám bệnh"
        String[] parts = cleaned.split("(?iu)(?:[?!;]|,\\s*(?:tôi có thể|mình có thể|ai|cho mình hỏi|liên hệ|quản lý|sếp|thì liên hệ|gặp ai)|\\s+(?:nhưng|mà|tiện thể|cho hỏi|ai là|ai duyệt|liên hệ ai)).*");
        if (parts.length > 0 && !parts[0].trim().isEmpty()) {
            cleaned = parts[0].trim();
        }

        cleaned = cleaned.replaceAll("[,.;]+$", "").trim();
        if (cleaned.isEmpty()) {
            cleaned = "Việc cá nhân";
        }
        return Character.toUpperCase(cleaned.charAt(0)) + cleaned.substring(1);
    }

    public ChatResponse.ActionDraft parseActionDraft(String message, User user) {
        if (message == null || message.isBlank()) return null;

        if (ANAPHORA_INTENT.matcher(message).matches()) {
            return parseAnaphoraDraft(message, user);
        } else if (APPOINTMENT_INTENT.matcher(message).matches()) {
            return parseAppointmentDraft(message, user);
        } else if (LEAVE_ACTION_INTENT.matcher(message).matches()) {
            return parseLeaveDraft(message, user);
        } else if (EXPLANATION_ACTION_INTENT.matcher(message).matches()) {
            return parseExplanationDraft(message, user);
        } else if (SHIFT_CHANGE_ACTION_INTENT.matcher(message).matches()) {
            return parseShiftChangeDraft(message, user);
        } else if (OT_ACTION_INTENT.matcher(message).matches()) {
            return parseOvertimeDraft(message, user);
        }

        return null;
    }

    /**
     * Phân giải đại từ chỉ xuất đa lượt ("tạo đơn giải quyết vấn đề này") từ ConversationEntityMemory.
     */
    private ChatResponse.ActionDraft parseAnaphoraDraft(String message, User user) {
        if (user == null || user.getId() == null) {
            return null;
        }

        List<ChatTurnItem> recentTurns = (conversationEntityMemory != null)
                ? conversationEntityMemory.getRecentTurns(user.getId())
                : Collections.emptyList();

        String combinedHistory = recentTurns.stream()
                .map(t -> (t.userMessage() != null ? t.userMessage() : "") + " " + (t.botReply() != null ? t.botReply() : ""))
                .reduce("", (a, b) -> a + " " + b)
                .toLowerCase();

        // 1. Nếu ngữ cảnh gần đề cập đến phiếu lương / thu nhập / khấu trừ
        if (combinedHistory.contains("lương") || combinedHistory.contains("phiếu lương")
                || combinedHistory.contains("lệch") || combinedHistory.contains("khấu trừ")
                || combinedHistory.contains("thu nhập")) {
            LocalDate now = LocalDate.now();
            String currentPayPeriod = String.format("%02d/%d", now.getMonthValue(), now.getYear());

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("payPeriod", currentPayPeriod);
            payload.put("discrepancyType", "LỆCH_PHIẾU_LƯƠNG");
            payload.put("reason", "Đề nghị rà soát và điều chỉnh phiếu lương theo nội dung trao đổi với Chatbot AI");

            return ChatResponse.ActionDraft.builder()
                    .actionType(ActionType.CREATE_PAYROLL_ADJUSTMENT_REQUEST.name())
                    .title(ActionType.CREATE_PAYROLL_ADJUSTMENT_REQUEST.getTitle())
                    .status("READY_TO_SUBMIT")
                    .payload(payload)
                    .actionUrl("/payroll/adjustment?period=" + currentPayPeriod)
                    .confirmButtonText("Xác nhận gửi đơn giải quyết")
                    .cancelButtonText("Hủy bỏ")
                    .note("Tự động điền đơn đề nghị điều chỉnh lương kỳ " + currentPayPeriod + " dựa trên ngữ cảnh hội thoại trước đó.")
                    .build();
        }

        // 2. Nếu ngữ cảnh gần đề cập đến chấm công / quên điểm danh
        if (combinedHistory.contains("chấm công") || combinedHistory.contains("điểm danh")
                || combinedHistory.contains("quên")) {
            return parseExplanationDraft("Giải trình quên chấm công hôm qua", user);
        }

        // Mặc định nếu không rõ thực thể
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("requestedPrompt", message);
        return ChatResponse.ActionDraft.builder()
                .actionType("UNKNOWN_DISAMBIGUATION_NEEDED")
                .title("Cần thêm thông tin")
                .status("NEED_MORE_INFO")
                .payload(payload)
                .note("Hệ thống chưa xác định rõ bạn muốn tạo đơn gì. Vui lòng nêu rõ loại đơn (Nghỉ phép, Điều chỉnh lương, Đổi ca, hay Giải trình chấm công).")
                .build();
    }

    /**
     * Bóc tách và lập hồ sơ tác vụ Đặt lịch hẹn làm việc (BOOK_APPOINTMENT_REQUEST).
     */
    private ChatResponse.ActionDraft parseAppointmentDraft(String message, User user) {
        LocalDate today = LocalDate.now();
        LocalDate apptDate = today.plusDays(1);

        // Trích xuất ngày
        Pattern datePattern = Pattern.compile("(?iu)(?:ngày|vào ngày)?\\s*(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?");
        Matcher dm = datePattern.matcher(message);
        if (dm.find()) {
            int d = Integer.parseInt(dm.group(1));
            int mo = Integer.parseInt(dm.group(2));
            int y = dm.group(3) != null ? Integer.parseInt(dm.group(3)) : today.getYear();
            apptDate = LocalDate.of(y, mo, d);
        } else if (message.toLowerCase().contains("hôm nay")) {
            apptDate = today;
        } else if (message.toLowerCase().contains("ngày mai")) {
            apptDate = today.plusDays(1);
        }

        // Trích xuất giờ hẹn
        String startTime = "09:00";
        String endTime = "10:00";
        Pattern timePattern = Pattern.compile("(?iu)(?:lúc|vào lúc|từ)?\\s*(\\d{1,2})(?:h|:(\\d{2}))");
        Matcher tm = timePattern.matcher(message);
        if (tm.find()) {
            int hour = Integer.parseInt(tm.group(1));
            int min = tm.group(2) != null ? Integer.parseInt(tm.group(2)) : 0;
            startTime = String.format("%02d:%02d", hour, min);
            endTime = String.format("%02d:%02d", (hour + 1) % 24, min);
        }

        // Trích xuất người được hẹn (Target Person)
        String targetPersonName = "Người phụ trách";
        Pattern personPattern = Pattern.compile("(?iu)(?:với|gặp|cùng)\\s*(?:anh|chị|em|bạn|ông|bà)?\\s*([\\p{L}\\s]+?)(?:\\s+(?:vào|lúc|ngày|để|về)|$)");
        Matcher pm = personPattern.matcher(message);
        if (pm.find()) {
            String extracted = pm.group(1).trim();
            if (!extracted.isEmpty() && !extracted.equalsIgnoreCase("ngày")) {
                targetPersonName = extracted;
            }
        }

        // Trích xuất chủ đề / lý do cuộc hẹn
        String purpose = "Trao đổi công việc nội bộ";
        Pattern purposePattern = Pattern.compile("(?iu)(?:để|về|nội dung|chủ đề)\\s*([^.?!;]+)");
        Matcher ppm = purposePattern.matcher(message);
        if (ppm.find()) {
            purpose = ppm.group(1).trim();
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetPersonName", targetPersonName);
        payload.put("appointmentDate", apptDate.toString());
        payload.put("startTime", startTime);
        payload.put("endTime", endTime);
        payload.put("purpose", purpose);
        payload.put("isOnline", message.toLowerCase().contains("online") || message.toLowerCase().contains("google meet"));

        // Thẩm định bằng Guard Pipeline
        String status = "AWAITING_PEER_CONFIRMATION";
        String note = String.format("Dự kiến đặt lịch hẹn với [%s] vào %s (từ %s đến %s). Lịch hẹn sẽ ở trạng thái Chờ xác nhận từ đối phương.",
                targetPersonName, apptDate.format(DATE_FMT), startTime, endTime);

        if (actionGuardOrchestrator != null) {
            List<GuardResult> guardResults = actionGuardOrchestrator.evaluateGuards(
                    ActionType.BOOK_APPOINTMENT_REQUEST, user, payload);
            for (GuardResult gr : guardResults) {
                if (gr.isFatal()) {
                    status = "FATAL_GUARD_REJECTED";
                    note = "Không thể đặt lịch hẹn: " + gr.getMessage();
                    break;
                }
            }
        }

        return ChatResponse.ActionDraft.builder()
                .actionType(ActionType.BOOK_APPOINTMENT_REQUEST.name())
                .title(ActionType.BOOK_APPOINTMENT_REQUEST.getTitle())
                .status(status)
                .payload(payload)
                .actionUrl(String.format("/calendar/appointments?action=book&date=%s", apptDate))
                .confirmButtonText("Gửi yêu cầu hẹn")
                .cancelButtonText("Hủy bỏ")
                .note(note)
                .build();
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
        String reason = null;
        Pattern reasonPattern = Pattern.compile("(?iu)(?:vì|lý do(?:\\s+là|:)?|do|để|nghỉ để|tôi bị|mình bị|em bị)\\s*([^.?!;]+)");
        Matcher reasonMatcher = reasonPattern.matcher(message);
        if (reasonMatcher.find()) {
            String raw = reasonMatcher.group(1).trim();
            String[] parts = raw.split("(?iu)(?:[?!;]|,\\s*(?:tôi có thể|mình có thể|ai|cho mình hỏi|liên hệ|quản lý|sếp|thì liên hệ|gặp ai)|\\s+(?:nhưng|mà|tiện thể|cho hỏi|ai là|ai duyệt|liên hệ ai)).*");
            reason = (parts.length > 0 && !parts[0].trim().isEmpty()) ? parts[0].trim() : raw;
        }
        boolean hasExplicitReason = (reason != null && !reason.isBlank() && !reason.equalsIgnoreCase("Việc cá nhân"));
        if (!hasExplicitReason) {
            reason = "Việc cá nhân";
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

        // Phân đoạn nguyên tử và phát hiện đục lỗ ("Hole-Punching")
        int workingDays = 0;
        int totalCalendarDays = 0;
        List<LocalDate> exemptDates = new ArrayList<>();
        String exemptExplanation = null;
        boolean hasHoles = false;
        boolean allHoles = false;

        if (startDate != null && endDate != null) {
            SlicingResult slicing = null;
            if (atomicScheduleSegmenter != null && user != null && user.getId() != null) {
                try {
                    slicing = atomicScheduleSegmenter.slice(user.getId(), startDate, endDate);
                } catch (Exception e) {
                    log.warn("Lỗi phân đoạn ca: {}", e.getMessage());
                }
            }
            if (slicing != null) {
                totalCalendarDays = slicing.getTotalCalendarDays();
                workingDays = slicing.getActualDeductibleDays();
                exemptDates = slicing.getExemptDates();
                exemptExplanation = slicing.getExemptExplanation();
                hasHoles = slicing.hasHoles();
                allHoles = slicing.isAllHoles();
            } else {
                // Fallback khi chưa cấu hình phân ca chi tiết
                LocalDate cur = startDate;
                while (!cur.isAfter(endDate)) {
                    totalCalendarDays++;
                    if (cur.getDayOfWeek() != DayOfWeek.SATURDAY && cur.getDayOfWeek() != DayOfWeek.SUNDAY) {
                        workingDays++;
                    } else {
                        exemptDates.add(cur);
                    }
                    cur = cur.plusDays(1);
                }
                hasHoles = !exemptDates.isEmpty();
                allHoles = (workingDays == 0 && totalCalendarDays > 0);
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
        payload.put("totalDays", workingDays > 0 ? workingDays : (allHoles ? 0 : 1));
        payload.put("actualDeductibleDays", workingDays);
        payload.put("totalCalendarDays", totalCalendarDays);
        payload.put("exemptDates", exemptDates);
        payload.put("exemptExplanation", exemptExplanation);
        payload.put("availableLeaveDays", availableDays);
        payload.put("reason", reason);
        payload.put("hasExplicitReason", hasExplicitReason);

        boolean ready = (startDate != null && endDate != null);
        if (!ready) {
            // Không tạo ActionDraft khi chưa xác định được mốc ngày (để tránh hiện form rỗng vô lý)
            return null;
        }

        String status = "READY_TO_SUBMIT";
        String note;
        if (allHoles) {
            status = "NO_ACTION_NEEDED";
            note = String.format("Toàn bộ khoảng thời gian bạn yêu cầu (%s đến %s) đều là ngày nghỉ ca / ngày lễ (%s). Bạn được nghỉ tự nhiên mà không bị trừ ngày phép nào, không cần nộp đơn!",
                    startDate.format(DATE_FMT), endDate.format(DATE_FMT),
                    exemptExplanation != null ? exemptExplanation : "Lịch nghỉ theo ca");
        } else if ("Nghỉ phép năm".equalsIgnoreCase(leaveTypeName) && workingDays > availableDays) {
            status = "WARNING_EXCEED_BALANCE";
            note = String.format("Cảnh báo: Dự kiến nghỉ %d ngày làm việc nhưng số phép năm còn lại chỉ có %d ngày (vượt quá số ngày phép khả dụng).",
                    workingDays, availableDays);
        } else {
            StringBuilder noteBuilder = new StringBuilder();
            noteBuilder.append(String.format("Dự kiến nghỉ: %s đến %s (tổng cộng %d ngày làm việc thực tế, số phép hiện có: %d ngày).",
                    startDate.format(DATE_FMT),
                    endDate.format(DATE_FMT),
                    workingDays, availableDays));
            if (hasHoles && exemptExplanation != null) {
                noteBuilder.append(" [Đục lỗ miễn trừ: ").append(exemptExplanation).append("].");
            }
            note = noteBuilder.toString();
        }

        // Chạy chuỗi Guard thẩm định nếu có
        if (actionGuardOrchestrator != null && !"NO_ACTION_NEEDED".equals(status)) {
            List<GuardResult> guards = actionGuardOrchestrator.evaluateGuards(ActionType.CREATE_LEAVE_REQUEST, user, payload);
            for (GuardResult gr : guards) {
                if (gr.isFatal()) {
                    status = "FATAL_GUARD_REJECTED";
                    note = "Từ chối tạo đơn: " + gr.getMessage();
                    break;
                }
            }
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
        LocalDate date = null;
        Pattern datePattern = Pattern.compile("(?iu)(?:ngày|hôm)\\s*(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?");
        Matcher m = datePattern.matcher(message);
        if (m.find()) {
            int d = Integer.parseInt(m.group(1));
            int mo = Integer.parseInt(m.group(2));
            int y = m.group(3) != null ? Integer.parseInt(m.group(3)) : LocalDate.now().getYear();
            date = LocalDate.of(y, mo, d);
        } else if (message.toLowerCase().contains("hôm qua")) {
            date = LocalDate.now().minusDays(1);
        } else if (message.toLowerCase().contains("hôm nay")) {
            date = LocalDate.now();
        } else if (isDirectActionCommand(message)) {
            date = LocalDate.now().minusDays(1);
        } else {
            return null;
        }

        String reason = "Quên điểm danh / Sự cố kỹ thuật";
        Pattern reasonPattern = Pattern.compile("(?iu)(?:vì|lý do|do)\\s*([^.?!;]+)");
        Matcher rm = reasonPattern.matcher(message);
        if (rm.find()) {
            String raw = rm.group(1).trim();
            String[] parts = raw.split("(?iu)(?:[?!;]|,\\s*(?:tôi có thể|mình có thể|ai|cho mình hỏi|liên hệ|quản lý|sếp|thì liên hệ|gặp ai)|\\s+(?:nhưng|mà|tiện thể|cho hỏi|ai là|ai duyệt|liên hệ ai)).*");
            reason = (parts.length > 0 && !parts[0].trim().isEmpty()) ? parts[0].trim() : raw;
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
        LocalDate date = null;
        Pattern datePattern = Pattern.compile("(?iu)(?:ngày|hôm)\\s*(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?");
        Matcher m = datePattern.matcher(message);
        if (m.find()) {
            int d = Integer.parseInt(m.group(1));
            int mo = Integer.parseInt(m.group(2));
            int y = m.group(3) != null ? Integer.parseInt(m.group(3)) : LocalDate.now().getYear();
            date = LocalDate.of(y, mo, d);
        } else if (message.toLowerCase().contains("ngày mai")) {
            date = LocalDate.now().plusDays(1);
        } else if (message.toLowerCase().contains("hôm nay")) {
            date = LocalDate.now();
        } else if (isDirectActionCommand(message)) {
            date = LocalDate.now().plusDays(1);
        } else {
            return null;
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sourceDate", date.toString());
        payload.put("targetDate", date.toString());
        payload.put("reason", "Đổi ca theo nhu cầu cá nhân");

        return ChatResponse.ActionDraft.builder()
                .actionType("CREATE_SHIFT_CHANGE_REQUEST")
                .title("Đơn xin đổi ca làm việc")
                .status("AWAITING_PEER_CONFIRMATION")
                .payload(payload)
                .actionUrl("/schedule/shift-change?date=" + date)
                .confirmButtonText("Xác nhận đổi ca")
                .cancelButtonText("Hủy bỏ")
                .note("Đổi ca làm việc dự kiến ngày " + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .build();
    }

    private ChatResponse.ActionDraft parseOvertimeDraft(String message, User user) {
        LocalDate date = null;
        Pattern datePattern = Pattern.compile("(?iu)(?:ngày|hôm)\\s*(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?");
        Matcher m = datePattern.matcher(message);
        if (m.find()) {
            int d = Integer.parseInt(m.group(1));
            int mo = Integer.parseInt(m.group(2));
            int y = m.group(3) != null ? Integer.parseInt(m.group(3)) : LocalDate.now().getYear();
            date = LocalDate.of(y, mo, d);
        } else if (message.toLowerCase().contains("hôm nay") || message.toLowerCase().contains("tối nay")) {
            date = LocalDate.now();
        } else if (message.toLowerCase().contains("ngày mai")) {
            date = LocalDate.now().plusDays(1);
        } else if (isDirectActionCommand(message)) {
            date = LocalDate.now();
        } else {
            return null;
        }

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
