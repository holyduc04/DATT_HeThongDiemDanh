package com.attendance.module.chatbot.engine.tool;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

/**
 * Tool tra cứu lịch phân ca làm việc cá nhân theo khoảng ngày ISO ({@code startDate}..{@code endDate})
 * hoặc danh mục các ca làm việc của công ty ({@code catalogOnly = true}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduleQueryTool implements ChatbotTool, DomainContextContributor {

    public static final String TOOL_NAME = "query_schedule";
    public static final String DOMAIN = "SCHEDULE";

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private UserShiftScheduleRepository userShiftScheduleRepository;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    @Autowired(required = false)
    private com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator workdayResolutionCoordinator;

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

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
        props.put("catalogOnly", Map.of(
                "type", "boolean",
                "description", "Đặt true khi hỏi danh sách các loại ca làm việc chung của công ty (vd: công ty có những ca nào)."
        ));
        props.put("self", Map.of(
                "type", "boolean",
                "description", "Đặt true khi hỏi lịch làm việc của chính người đang chat."
        ));
        props.put("userId", Map.of(
                "type", "integer",
                "description", "ID nhân sự cần xem lịch làm việc (khi hỏi theo đại từ/ngữ cảnh)."
        ));
        props.put("userName", Map.of(
                "type", "string",
                "description", "Họ tên nhân sự cần xem lịch (ưu tiên truyền userName khi câu hỏi nêu rõ tên người)."
        ));
        props.put("startDate", Map.of(
                "type", "string",
                "description", "BẮT BUỘC truyền khi xem lịch cá nhân (YYYY-MM-DD, vd 'tháng này' -> ngày 01 của tháng hiện tại; KHÔNG bỏ trống rồi tự suy luận cho cả tháng)."
        ));
        props.put("endDate", Map.of(
                "type", "string",
                "description", "BẮT BUỘC truyền khi xem lịch cá nhân (YYYY-MM-DD, vd 'tháng này' -> ngày cuối tháng hoặc hôm nay)."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Tra cứu lịch phân ca làm việc theo khoảng ngày [startDate, endDate] (có kiểm quyền RBAC cứng) hoặc danh mục các ca làm việc chung của công ty.",
                Map.of(
                        "type", "object",
                        "properties", props
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        if (support.asBoolean(args.get("catalogOnly"))) {
            return queryShiftCatalog(context);
        }
        if (workdayResolutionCoordinator == null) {
            return support.toJson(Map.of("status", "UNAVAILABLE"));
        }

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

        ChatbotQuerySupport.TargetResolution targetRes = support.resolveTarget(args, currentUser, "schedule:read");
        if (!targetRes.isOk()) {
            if (targetRes.isPermissionDenied()) {
                context.markPermissionDenied(targetRes.message());
            }
            return support.toJson(Map.of("status", targetRes.status(), "message", targetRes.message()));
        }
        User target = targetRes.singleUser();
        if (target == null) {
            return support.toJson(Map.of("status", "EMPTY", "message", "Vui lòng chỉ định rõ nhân sự cần xem lịch làm việc."));
        }

        log.info("[TOOL:query_schedule] targetUserId={} range={}..{}", target.getId(), start, end);
            LocalDate cappedEnd = end.isAfter(start.plusDays(61)) ? start.plusDays(61) : end;
            // Đồng bộ luôn các đơn tăng ca (OVERTIME) đã duyệt trong khoảng ngày giống ScheduleController (/my-calendar)
            Map<LocalDate, List<EmployeeRequest>> approvedOtByDate = new HashMap<>();
            if (employeeRequestRepository != null) {
                List<EmployeeRequest> approvedOts = employeeRequestRepository
                        .findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                                EmployeeRequestType.OVERTIME,
                                target.getId(),
                                List.of(ApprovalStatus.APPROVED),
                                Date.valueOf(cappedEnd),
                                Date.valueOf(start));
                if (approvedOts != null) {
                    for (EmployeeRequest ot : approvedOts) {
                        if (ot != null && ot.getStartDate() != null) {
                            approvedOtByDate.computeIfAbsent(ot.getStartDate().toLocalDate(), k -> new ArrayList<>()).add(ot);
                        }
                    }
                }
            }
            var resolvedDays = workdayResolutionCoordinator.resolveRange(target, start, cappedEnd);
            List<Map<String, Object>> days = new ArrayList<>(resolvedDays.size());
            for (var resolved : resolvedDays) {
                List<Map<String, Object>> shifts = new ArrayList<>();
                Set<Long> includedShiftIds = new HashSet<>();
                for (UserShiftSchedule s : resolved.assignedSchedules()) {
                    if (s.getShift() != null) {
                        includedShiftIds.add(s.getShift().getId());
                        Map<String, Object> sh = new LinkedHashMap<>();
                        sh.put("name", s.getShift().getShiftName());
                        if (s.getShift().getStartTime() != null) sh.put("startTime", s.getShift().getStartTime().format(ChatbotQuerySupport.TIME_FMT));
                        if (s.getShift().getEndTime() != null) sh.put("endTime", s.getShift().getEndTime().format(ChatbotQuerySupport.TIME_FMT));
                        sh.put("isOvertime", false);
                        shifts.add(sh);
                    }
                }
                List<Map<String, Object>> overtimeShifts = new ArrayList<>();
                for (EmployeeRequest ot : approvedOtByDate.getOrDefault(resolved.date(), List.of())) {
                    EmployeeRequestPayload.LeavePayload otPayload = EmployeeRequestPayload.parseLeave(ot.getPayloadJson());
                    Long otShiftId = otPayload.otShiftId();
                    if (otShiftId == null || includedShiftIds.contains(otShiftId)) continue;
                    Shift otShift = shiftRepository != null ? shiftRepository.findById(otShiftId).orElse(null) : null;
                    if (otShift == null) continue;
                    includedShiftIds.add(otShiftId);
                    Map<String, Object> sh = new LinkedHashMap<>();
                    sh.put("name", otShift.getShiftName());
                    sh.put("shiftCode", otShift.getShiftCode());
                    String st = otPayload.otStartLocalDateTime() != null
                            ? otPayload.otStartLocalDateTime().format(ChatbotQuerySupport.TIME_FMT)
                            : (otShift.getStartTime() != null ? otShift.getStartTime().format(ChatbotQuerySupport.TIME_FMT) : "");
                    String et = otPayload.otEndLocalDateTime() != null
                            ? otPayload.otEndLocalDateTime().format(ChatbotQuerySupport.TIME_FMT)
                            : (otShift.getEndTime() != null ? otShift.getEndTime().format(ChatbotQuerySupport.TIME_FMT) : "");
                    sh.put("startTime", st);
                    sh.put("endTime", et);
                    if (otPayload.otStartAt() != null) sh.put("otStartAt", otPayload.otStartAt());
                    if (otPayload.otEndAt() != null) sh.put("otEndAt", otPayload.otEndAt());
                    sh.put("isOvertime", true);
                    sh.put("otRequestId", ot.getId());
                    sh.put("note", "Ca tăng ca (OT) đã được phê duyệt");
                    shifts.add(sh);
                    overtimeShifts.add(sh);
                }
                var rule = resolved.rule();
                Map<String, Object> dayRow = new LinkedHashMap<>();
                dayRow.put("date", resolved.date().toString());
                dayRow.put("dayOfWeek", support.formatDayOfWeek(resolved.date().getDayOfWeek()));
                dayRow.put("dayStatus", resolved.apiStatus());
                dayRow.put("dayState", resolved.dayState().name());
                dayRow.put("isDayOff", resolved.isDayOff());
                dayRow.put("hasShiftAssigned", resolved.hasAssignedShift() || !overtimeShifts.isEmpty());
                dayRow.put("hasApprovedOvertime", !overtimeShifts.isEmpty());
                dayRow.put("dayType", resolved.displayLabel());
                if (!overtimeShifts.isEmpty()) {
                    dayRow.put("overtimeShifts", overtimeShifts);
                }
                if (resolved.isPublicHoliday()) {
                    dayRow.put("isPublicHoliday", true);
                    if (resolved.ruleTitle() != null) dayRow.put("holidayName", resolved.ruleTitle());
                }
                if (resolved.hasExceptionOverride()) {
                    dayRow.put("hasExceptionOverride", true);
                    if (resolved.ruleTitle() != null) dayRow.put("ruleTitle", resolved.ruleTitle());
                }
                if (resolved.overriddenRules() != null && !resolved.overriddenRules().isEmpty()) {
                    dayRow.put("overriddenRules", resolved.overriddenRules());
                }
                if (resolved.note() != null) {
                    dayRow.put("note", resolved.note());
                }
                if (rule != null && rule.effectiveStart() != null) {
                    dayRow.put("effectiveStartTime", rule.effectiveStart().format(ChatbotQuerySupport.TIME_FMT));
                }
                if (rule != null && rule.effectiveEnd() != null) {
                    dayRow.put("effectiveEndTime", rule.effectiveEnd().format(ChatbotQuerySupport.TIME_FMT));
                }
                if (rule != null && rule.allowRemoteWithoutGps()) dayRow.put("allowRemoteWithoutGps", true);
                if (rule != null && rule.waiveLate()) dayRow.put("waiveLate", true);
                if (rule != null && rule.waiveEarlyLeave()) dayRow.put("waiveEarlyLeave", true);
                if (rule != null && !rule.isWorkingDay() && rule.countsInNominalWorkdays() && rule.excusePayRate() != null) {
                    dayRow.put("excusePayRate", rule.excusePayRate());
                }
                dayRow.put("shifts", shifts);
                days.add(dayRow);
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("status", "OK");
            out.put("user", support.buildUserBrief(target));
            out.put("period", Map.of("startDate", start.toString(), "endDate", end.toString()));
            out.put("days", days);
            String json = support.toJson(out);
            context.addDatabaseFact(json);
            return json;
    }

    private String queryShiftCatalog(ToolExecutionContext context) {
        if (shiftRepository == null) {
            return support.toJson(Map.of("status", "UNAVAILABLE"));
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (Shift s : shiftRepository.findAll()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", s.getId());
            row.put("code", s.getShiftCode());
            row.put("name", s.getShiftName());
            if (s.getStartTime() != null) row.put("startTime", s.getStartTime().format(ChatbotQuerySupport.TIME_FMT));
            if (s.getEndTime() != null) row.put("endTime", s.getEndTime().format(ChatbotQuerySupport.TIME_FMT));
            items.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", items.isEmpty() ? "EMPTY" : "OK");
        out.put("totalShifts", items.size());
        out.put("shifts", items);
        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    @Override
    public String domain() {
        return DOMAIN;
    }

    @Override
    public String requiredPermission() {
        return "schedule:read";
    }

    @Override
    public Set<String> enrichesDomains() {
        return Set.of("ATTENDANCE", "LEAVE");
    }

    @Override
    public int causalOrder() {
        return 10;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Map<String, Object>> contribute(DomainContextRequest request) {
        if (userShiftScheduleRepository == null || request == null || request.executionContext() == null) {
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
        if (!support.canAccessPrivateUser(targetUserId, currentUser, "schedule:read")) {
            return Optional.empty();
        }
        List<UserShiftSchedule> schedules = userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                targetUserId, Date.valueOf(start), Date.valueOf(end));
        Set<LocalDate> explicitShiftDates = new HashSet<>();
        List<String> shiftNames = new ArrayList<>();
        if (schedules != null) {
            for (UserShiftSchedule s : schedules) {
                if (s.getScheduleDate() != null && s.getShift() != null) {
                    explicitShiftDates.add(s.getScheduleDate().toLocalDate());
                    String sName = s.getShift().getShiftName();
                    if (sName != null && !sName.isBlank() && !shiftNames.contains(sName)) {
                        shiftNames.add(sName);
                    }
                }
            }
        }
        int effectiveWorkdays = 0;
        int holidayDays = 0;
        int restDays = 0;
        Map<String, Object> summary = new LinkedHashMap<>();
        User targetUser = (schedules != null && !schedules.isEmpty() && schedules.get(0).getUser() != null)
                ? schedules.get(0).getUser()
                : (currentUser != null && targetUserId.equals(currentUser.getId()) ? currentUser : null);

        if (workdayResolutionCoordinator != null && targetUser != null) {
            LocalDate cappedEnd = end.isAfter(start.plusDays(61)) ? start.plusDays(61) : end;
            var resolvedDays = workdayResolutionCoordinator.resolveRange(targetUser, start, cappedEnd);
            com.attendance.module.leave.service.workday.ResolvedWorkday singleDay = null;
            for (var rw : resolvedDays) {
                if (start.equals(end)) {
                    singleDay = rw;
                }
                if (rw.hasAssignedShift() && !rw.isDayOff()) {
                    effectiveWorkdays++;
                } else if (rw.isPublicHoliday()) {
                    holidayDays++;
                } else if (rw.isDayOff()) {
                    restDays++;
                }
            }
            summary.put("totalCalendarDays", resolvedDays.size());
            summary.put("scheduledShiftDays", effectiveWorkdays);
            summary.put("holidayDays", holidayDays);
            summary.put("restDays", restDays);
            summary.put("shiftNames", shiftNames);
            summary.put("hasShiftAssigned", !explicitShiftDates.isEmpty());
            if (singleDay != null) {
                summary.put("isWorkingDay", singleDay.isWorkingDay());
                summary.put("isDayOff", singleDay.isDayOff());
                summary.put("dayState", singleDay.dayState().name());
                summary.put("dayTypeLabel", singleDay.displayLabel());
                if (singleDay.ruleTitle() != null) {
                    summary.put("ruleTitle", singleDay.ruleTitle());
                }
                if (singleDay.isDayOff()) {
                    String reason = singleDay.note() != null && !singleDay.note().isBlank()
                            ? singleDay.displayLabel() + " (" + singleDay.note() + ")"
                            : singleDay.displayLabel();
                    summary.put("note", String.format("Ngày %s (%s) là %s — không cần chấm công.",
                            start, support.formatDayOfWeek(start.getDayOfWeek()), reason));
                } else if (shiftNames.isEmpty()) {
                    summary.put("note", String.format("Ngày %s (%s) là %s.",
                            start, support.formatDayOfWeek(start.getDayOfWeek()), singleDay.displayLabel()));
                } else {
                    String shiftText = String.join(", ", shiftNames);
                    summary.put("effectiveShift", shiftText);
                    String extra = singleDay.note() != null ? " — " + singleDay.note() : "";
                    summary.put("note", String.format("Ngày %s (%s) là %s (%s)%s.",
                            start, support.formatDayOfWeek(start.getDayOfWeek()), singleDay.displayLabel(), shiftText, extra));
                }
            } else {
                summary.put("note", String.format(
                        "Trong khoảng %s đến %s (tổng %d ngày lịch): %d ngày làm việc đã phân ca, %d ngày lễ và %d ngày nghỉ (3 nhóm tách biệt, không nằm trong nhau).",
                        start, end, resolvedDays.size(), effectiveWorkdays, holidayDays, restDays));
            }
            return Optional.of(summary);
        }

        summary.put("scheduledShiftDays", explicitShiftDates.size());
        summary.put("shiftNames", shiftNames);
        summary.put("note", explicitShiftDates.isEmpty()
                ? "Không có ca làm việc nào được phân công trong khoảng " + start + " đến " + end + "."
                : "Có " + explicitShiftDates.size() + " ngày được phân công ca làm việc trong khoảng " + start + " đến " + end + ".");
        return Optional.of(summary);
    }
}
