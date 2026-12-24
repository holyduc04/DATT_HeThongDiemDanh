package com.attendance.module.chatbot.engine.tool;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.common.PeriodInfo;
import com.attendance.module.chatbot.engine.common.PeriodLookup;
import com.attendance.module.chatbot.engine.common.ToolResponse;
import com.attendance.module.chatbot.service.client.ToolSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/**
 * Tool tra cứu chấm công theo khoảng ngày chuẩn ISO ({@code startDate}..{@code endDate}) với RBAC cứng.
 * Truy vấn trực tiếp {@link AttendanceRepository}, trả về cả tổng hợp ({@code summary}) lẫn chi tiết từng ngày ({@code records}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceQueryTool implements ChatbotTool, DomainContextContributor {

    public static final String TOOL_NAME = "query_attendance";
    public static final String DOMAIN = "ATTENDANCE";

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private AttendanceRepository attendanceRepository;

    @Autowired(required = false)
    private PeriodLookup periodLookup;

    @Autowired(required = false)
    private DomainContextCoordinator domainContextCoordinator;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public boolean exposeToChatAgent() {
        return false;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("self", Map.of(
                "type", "boolean",
                "description", "Đặt true khi hỏi chấm công của chính người đang chat ('của tôi', 'tôi')."
        ));
        props.put("userId", Map.of(
                "type", "integer",
                "description", "ID nhân sự cần xem (dùng khi hỏi theo đại từ/ngữ cảnh đã có đúng userId)."
        ));
        props.put("userName", Map.of(
                "type", "string",
                "description", "Họ tên nhân sự cần xem (ưu tiên truyền userName khi câu hỏi nêu rõ tên người thay vì tự nhớ userId)."
        ));
        props.put("departmentId", Map.of(
                "type", "integer",
                "description", "ID phòng ban (dùng khi hỏi thống kê chấm công của cả một phòng ban)."
        ));
        props.put("branchId", Map.of(
                "type", "integer",
                "description", "ID chi nhánh (dùng khi hỏi thống kê chấm công của cả một chi nhánh)."
        ));
        props.put("scope", Map.of(
                "type", "string",
                "enum", List.of("DEPARTMENT", "BRANCH", "COMPANY"),
                "description", "Phạm vi thống kê tập thể: DEPARTMENT (kèm departmentId), BRANCH (kèm branchId), hoặc COMPANY (toàn công ty)."
        ));
        props.put("startDate", Map.of(
                "type", "string",
                "description", "Ngày bắt đầu định dạng YYYY-MM-DD (vd: hỏi tháng 11/2026 -> '2026-11-01'; bỏ trống mặc định hôm nay)."
        ));
        props.put("endDate", Map.of(
                "type", "string",
                "description", "Ngày kết thúc định dạng YYYY-MM-DD (vd: '2026-11-26'; bỏ trống mặc định bằng startDate)."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Tra cứu dữ liệu chấm công (số ngày công, số lần đi muộn, về sớm, vắng mặt và chi tiết giờ vào/ra từng ngày) của 1 nhân sự trong khoảng ngày [startDate, endDate]. Có kiểm quyền RBAC cứng.",
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("startDate", "endDate")
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (attendanceRepository == null) {
            return support.toJson(Map.of("status", "UNAVAILABLE"));
        }
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        User currentUser = context.getCurrentUser();
        if (support.hasInvalidDate(args.get("startDate")) || support.hasInvalidDate(args.get("endDate"))) {
            return support.toJson(Map.of("status", "EMPTY", "message", "Định dạng ngày không hợp lệ, cần định dạng YYYY-MM-DD."));
        }
        LocalDate today = context.getToday() != null ? context.getToday() : LocalDate.now();
        LocalDate start = support.parseDate(args.get("startDate"), today);
        LocalDate end = support.parseDate(args.get("endDate"), start);
        if (end.isBefore(start)) {
            LocalDate tmp = start;
            start = end;
            end = tmp;
        }
        // Chấm công thực tế chỉ tính tối đa đến ngày hiện tại (không lấy các ngày tương lai)
        if (end.isAfter(today)) {
            end = today;
        }
        if (start.isAfter(end)) {
            start = end;
        }

        ChatbotQuerySupport.TargetResolution resolved = support.resolveTarget(args, currentUser, "attendance:read");
        if (!resolved.isOk()) {
            if (resolved.isPermissionDenied()) {
                context.markPermissionDenied(resolved.message());
            }
            return support.toJson(Map.of("status", resolved.status(), "message", resolved.message()));
        }
        if (resolved.isUnit()) {
            return executeUnitAttendanceStats(context, resolved, start, end);
        }
        User target = resolved.singleUser();

        log.info("[TOOL:query_attendance] targetUserId={} range={}..{}", target.getId(), start, end);

        List<Attendance> rows = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(start), Date.valueOf(end), List.of(target.getId()));
        if (rows == null) rows = List.of();

        List<Attendance> sorted = rows.stream()
                .filter(a -> a.getDate() != null)
                .sorted(Comparator.comparing(Attendance::getDate))
                .toList();

        Set<LocalDate> workingDates = new HashSet<>();
        int onTimeDays = 0;
        int lateCount = 0;
        int earlyLeaveCount = 0;
        int absentCount = 0;
        List<Map<String, Object>> records = new ArrayList<>(sorted.size());

        for (Attendance a : sorted) {
            LocalDate d = a.getDate().toLocalDate();
            AttendanceStatus st = a.getStatus();
            if (a.getCheckInTime() != null
                    || st == AttendanceStatus.ON_TIME
                    || st == AttendanceStatus.LATE
                    || st == AttendanceStatus.EARLY_LEAVE
                    || st == AttendanceStatus.LATE_AND_EARLY_LEAVE
                    || st == AttendanceStatus.HALF_DAY
                    || st == AttendanceStatus.REMOTE) {
                workingDates.add(d);
            }
            if (st == AttendanceStatus.ON_TIME) {
                onTimeDays++;
            }
            if (st == AttendanceStatus.LATE || st == AttendanceStatus.LATE_AND_EARLY_LEAVE) {
                lateCount++;
            }
            if (st == AttendanceStatus.EARLY_LEAVE || st == AttendanceStatus.LATE_AND_EARLY_LEAVE) {
                earlyLeaveCount++;
            }
            if (st == AttendanceStatus.ABSENT) {
                absentCount++;
            }

            Map<String, Object> rec = new LinkedHashMap<>();
            rec.put("date", d.toString());
            rec.put("dayOfWeek", support.formatDayOfWeek(d.getDayOfWeek()));
            rec.put("status", formatStatus(st));
            if (a.getCheckInTime() != null) {
                rec.put("checkIn", a.getCheckInTime().toLocalDateTime().toLocalTime().format(ChatbotQuerySupport.TIME_FMT));
            }
            if (a.getCheckOutTime() != null) {
                rec.put("checkOut", a.getCheckOutTime().toLocalDateTime().toLocalTime().format(ChatbotQuerySupport.TIME_FMT));
            }
            records.add(rec);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("workingDays", workingDates.size());
        summary.put("onTimeDays", onTimeDays);
        summary.put("lateCount", lateCount);
        summary.put("earlyLeaveCount", earlyLeaveCount);
        summary.put("absentCount", absentCount);

        Map<String, Object> linked = Map.of();
        if (domainContextCoordinator != null && (workingDates.isEmpty() || records.isEmpty() || absentCount > 0)) {
            linked = domainContextCoordinator.resolveCausalPreconditions(
                    context,
                    DOMAIN,
                    Map.of(
                            DomainContextRequest.KEY_USER_ID, target.getId(),
                            DomainContextRequest.KEY_START_DATE, start,
                            DomainContextRequest.KEY_END_DATE, end));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("user", support.buildUserBrief(target));
        out.put("period", Map.of("startDate", start.toString(), "endDate", end.toString()));
        if (!linked.isEmpty()) {
            out.put("linkedDomainContext", linked);
            String causal = buildCausalSummary(start, end, workingDates.size(), lateCount, linked);
            if (causal != null) {
                out.put("causalSummary", causal);
            }
        }
        out.put("summary", summary);
        out.put("records", records);

        PeriodInfo periodInfo = periodLookup != null
                ? periodLookup.timesheetPeriod(start.getMonthValue(), start.getYear())
                : PeriodInfo.open(null);
        if (periodInfo.dbStatus() != null) {
            out.put("timesheetPeriodStatus", periodInfo.dbStatus());
        }
        ToolResponse response = (!periodInfo.exists() && !records.isEmpty())
                ? ToolResponse.ready(out)
                : ToolResponse.from(periodInfo, out);

        String json = support.toJson(response.toMap());
        context.addDatabaseFact(json);
        return json;
    }

    private String executeUnitAttendanceStats(
            ToolExecutionContext context,
            ChatbotQuerySupport.TargetResolution resolved,
            LocalDate start,
            LocalDate end) {
        List<User> unitUsers = resolved.unitUsers();
        if (unitUsers == null || unitUsers.isEmpty()) {
            return support.toJson(Map.of("status", "EMPTY", "totalEmployees", 0,
                    "message", "Không có nhân sự nào trong phạm vi được yêu cầu."));
        }
        Long departmentId = resolved.departmentId();
        Long branchId = resolved.branchId();
        List<Long> userIds = unitUsers.stream().map(User::getId).toList();
        List<Attendance> rows = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(start), Date.valueOf(end), userIds);
        if (rows == null) rows = List.of();

        int totalWorkingRecords = 0;
        int totalLate = 0;
        int totalEarlyLeave = 0;
        int totalAbsent = 0;
        Map<Long, int[]> perUserCounts = new HashMap<>();
        for (Attendance a : rows) {
            if (a.getDate() == null || a.getUser() == null || a.getUser().getId() == null) continue;
            Long uid = a.getUser().getId();
            int[] c = perUserCounts.computeIfAbsent(uid, k -> new int[4]);
            AttendanceStatus st = a.getStatus();
            if (a.getCheckInTime() != null
                    || st == AttendanceStatus.ON_TIME
                    || st == AttendanceStatus.LATE
                    || st == AttendanceStatus.EARLY_LEAVE
                    || st == AttendanceStatus.LATE_AND_EARLY_LEAVE
                    || st == AttendanceStatus.HALF_DAY
                    || st == AttendanceStatus.REMOTE) {
                c[0]++;
                totalWorkingRecords++;
            }
            if (st == AttendanceStatus.LATE || st == AttendanceStatus.LATE_AND_EARLY_LEAVE) {
                c[1]++;
                totalLate++;
            }
            if (st == AttendanceStatus.EARLY_LEAVE || st == AttendanceStatus.LATE_AND_EARLY_LEAVE) {
                c[2]++;
                totalEarlyLeave++;
            }
            if (st == AttendanceStatus.ABSENT) {
                c[3]++;
                totalAbsent++;
            }
        }

        List<Map<String, Object>> breakdown = new ArrayList<>(unitUsers.size());
        for (User u : unitUsers) {
            int[] c = perUserCounts.getOrDefault(u.getId(), new int[4]);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("userId", u.getId());
            item.put("fullName", u.getFullName());
            item.put("workingDays", c[0]);
            item.put("lateCount", c[1]);
            item.put("earlyLeaveCount", c[2]);
            item.put("absentCount", c[3]);
            breakdown.add(item);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        if (departmentId != null) out.put("departmentId", departmentId);
        if (branchId != null) out.put("branchId", branchId);
        out.put("period", Map.of("startDate", start.toString(), "endDate", end.toString()));
        out.put("unitSummary", Map.of(
                "totalEmployees", unitUsers.size(),
                "totalWorkingDays", totalWorkingRecords,
                "totalLateCount", totalLate,
                "totalEarlyLeaveCount", totalEarlyLeave,
                "totalAbsentCount", totalAbsent
        ));
        out.put("employees", breakdown);
        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    @SuppressWarnings("unchecked")
    private String buildCausalSummary(LocalDate start, LocalDate end, int workingDays, int lateCount, Map<String, Object> linked) {
        if (workingDays > 0) return null;
        Object schedObj = linked.get("SCHEDULE");
        if (schedObj instanceof Map<?, ?> schedMap) {
            boolean isDayOff = Boolean.TRUE.equals(schedMap.get("isDayOff"));
            Object shiftDays = schedMap.get("scheduledShiftDays");
            int shiftCount = shiftDays instanceof Number n ? n.intValue() : 0;

            if (isDayOff && start.equals(end)) {
                String dayLabel = schedMap.get("dayTypeLabel") != null
                        ? String.valueOf(schedMap.get("dayTypeLabel"))
                        : "ngày nghỉ";
                return String.format("Ngày %s là %s nên bạn không cần điểm danh.",
                        start.format(ChatbotQuerySupport.DATE_FMT), dayLabel);
            }
            if (shiftCount > 0) {
                String shiftDesc = schedMap.get("effectiveShift") != null
                        ? String.valueOf(schedMap.get("effectiveShift"))
                        : (schedMap.get("shiftNames") instanceof List<?> names && !names.isEmpty()
                                ? String.join(", ", names.stream().map(String::valueOf).toList())
                                : "Ca hành chính");
                if (start.equals(end)) {
                    return String.format(
                            "Ngày %s bạn CÓ lịch làm việc (%s), nhưng hiện tại hệ thống CHƯA ghi nhận lượt điểm danh (check-in) nào của bạn.",
                            start.format(ChatbotQuerySupport.DATE_FMT), shiftDesc);
                }
                return String.format(
                        "Từ %s đến %s bạn có %d ngày làm việc theo lịch (%s), nhưng hệ thống chưa ghi nhận lượt điểm danh nào.",
                        start.format(ChatbotQuerySupport.DATE_FMT), end.format(ChatbotQuerySupport.DATE_FMT), shiftCount, shiftDesc);
            }
            if (shiftCount == 0) {
                return String.format(
                        "Tính từ %s đến %s, bạn không có ca làm việc nào theo lịch nên chưa phát sinh ngày công hay lần đi muộn nào (%d lần đi muộn).",
                        start.format(ChatbotQuerySupport.DATE_FMT), end.format(ChatbotQuerySupport.DATE_FMT), lateCount);
            }
        }
        return null;
    }

    @Override
    public String domain() {
        return DOMAIN;
    }

    @Override
    public String requiredPermission() {
        return "attendance:read";
    }

    @Override
    public Set<String> enrichesDomains() {
        return Set.of("PAYROLL");
    }

    @Override
    public int causalOrder() {
        return 30;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Map<String, Object>> contribute(DomainContextRequest request) {
        if (attendanceRepository == null || request == null || request.executionContext() == null) {
            return Optional.empty();
        }
        Long targetUserId = request.getLong(DomainContextRequest.KEY_USER_ID);
        LocalDate start = request.getDate(DomainContextRequest.KEY_START_DATE);
        LocalDate end = request.getDate(DomainContextRequest.KEY_END_DATE);
        if (targetUserId == null || start == null) {
            return Optional.empty();
        }
        if (end == null || end.isBefore(start)) end = start;
        User currentUser = request.executionContext().getCurrentUser();
        if (!support.canAccessPrivateUser(targetUserId, currentUser, "attendance:read")) {
            return Optional.empty();
        }
        List<Attendance> rows = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(start), Date.valueOf(end), List.of(targetUserId));
        Set<LocalDate> workingDates = new HashSet<>();
        int lateCount = 0;
        int earlyLeaveCount = 0;
        int forgotCheckoutCount = 0;
        int absentCount = 0;
        int onTimeCompleteCount = 0;
        List<String> statusLabels = new ArrayList<>();
        if (rows != null) {
            for (Attendance a : rows) {
                if (a.getDate() == null) continue;
                AttendanceStatus st = a.getStatus();
                statusLabels.add(formatStatus(st));
                if (a.getCheckInTime() != null
                        || st == AttendanceStatus.ON_TIME
                        || st == AttendanceStatus.LATE
                        || st == AttendanceStatus.EARLY_LEAVE
                        || st == AttendanceStatus.LATE_AND_EARLY_LEAVE
                        || st == AttendanceStatus.HALF_DAY
                        || st == AttendanceStatus.REMOTE) {
                    workingDates.add(a.getDate().toLocalDate());
                }
                if (st == AttendanceStatus.LATE || st == AttendanceStatus.LATE_AND_EARLY_LEAVE) {
                    lateCount++;
                }
                if (st == AttendanceStatus.EARLY_LEAVE || st == AttendanceStatus.LATE_AND_EARLY_LEAVE) {
                    earlyLeaveCount++;
                }
                if (st == AttendanceStatus.FORGOT_CHECKOUT
                        || (a.getCheckInTime() != null && a.getCheckOutTime() == null && st != AttendanceStatus.ON_TIME)) {
                    forgotCheckoutCount++;
                }
                if (st == AttendanceStatus.ABSENT) {
                    absentCount++;
                }
                if (st == AttendanceStatus.ON_TIME && a.getCheckInTime() != null && a.getCheckOutTime() != null) {
                    onTimeCompleteCount++;
                }
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("period", start + ".." + end);
        summary.put("workingDays", workingDates.size());
        summary.put("lateCount", lateCount);
        summary.put("earlyLeaveCount", earlyLeaveCount);
        summary.put("forgotCheckoutCount", forgotCheckoutCount);
        summary.put("absentCount", absentCount);
        summary.put("onTimeCompleteCount", onTimeCompleteCount);
        summary.put("statusSummary", statusLabels.isEmpty() ? "Chưa chấm công" : String.join(", ", statusLabels));
        return Optional.of(summary);
    }

    private String formatStatus(AttendanceStatus status) {
        if (status == null) return "Chưa chấm công";
        return switch (status) {
            case ON_TIME -> "Đúng giờ";
            case LATE -> "Đi muộn";
            case EARLY_LEAVE -> "Về sớm";
            case LATE_AND_EARLY_LEAVE -> "Đi muộn và về sớm";
            case HALF_DAY -> "Nửa ngày";
            case FORGOT_CHECKOUT -> "Quên check-out";
            case ABSENT -> "Vắng mặt";
            case APPROVED_LEAVE -> "Nghỉ có phép";
            case REMOTE -> "Làm từ xa";
            case PENDING_REMOTE -> "Chờ duyệt từ xa";
            case OUT_TIME -> "Ngoài giờ";
            case REJECTED -> "Từ chối";
            default -> status.getDescription() != null ? status.getDescription() : status.name();
        };
    }
}
