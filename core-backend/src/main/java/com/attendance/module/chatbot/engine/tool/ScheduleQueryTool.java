package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.service.client.ToolSpec;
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
    private com.attendance.module.leave.service.EffectiveDayRuleService effectiveDayRuleService;

    @Autowired(required = false)
    private com.attendance.module.leave.service.WorkingDayService workingDayService;

    @Autowired(required = false)
    private com.attendance.module.leave.repository.LeaveRequestDayRepository leaveRequestDayRepository;

    @Override
    public String getName() {
        return TOOL_NAME;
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
        if (userShiftScheduleRepository == null) {
            return support.toJson(Map.of("status", "UNAVAILABLE"));
        }

        User currentUser = context.getCurrentUser();
        boolean self = support.asBoolean(args.get("self"));
        Long userId = support.parsePositiveLong(args.get("userId"));
        String userName = support.asString(args.get("userName"));
        LocalDate today = context.getToday() != null ? context.getToday() : LocalDate.now();
        LocalDate start = support.parseDate(args.get("startDate"), today);
        LocalDate end = support.parseDate(args.get("endDate"), start);
        if (end.isBefore(start)) {
            LocalDate tmp = start;
            start = end;
            end = tmp;
        }

        Optional<User> targetOpt = support.resolveTargetUser(userId, self, userName, currentUser);
        if (targetOpt.isEmpty()) {
            return support.toJson(Map.of("status", "EMPTY", "message", "Không tìm thấy nhân sự phù hợp."));
        }
        User target = targetOpt.get();

        log.info("[TOOL:query_schedule] targetUserId={} range={}..{}", target.getId(), start, end);

        if (!support.canAccessPrivateUser(target.getId(), currentUser, "schedule:read")) {
            String deniedMsg = "Bạn không có quyền xem lịch làm việc của nhân sự được yêu cầu.";
            context.markPermissionDenied(deniedMsg);
            return support.toJson(Map.of("status", "PERMISSION_DENIED", "message", deniedMsg));
        }

        if (workdayResolutionCoordinator != null) {
            LocalDate cappedEnd = end.isAfter(start.plusDays(61)) ? start.plusDays(61) : end;
            var resolvedDays = workdayResolutionCoordinator.resolveRange(target, start, cappedEnd);
            List<Map<String, Object>> days = new ArrayList<>(resolvedDays.size());
            for (var resolved : resolvedDays) {
                List<Map<String, Object>> shifts = new ArrayList<>();
                for (UserShiftSchedule s : resolved.assignedSchedules()) {
                    if (s.getShift() != null) {
                        Map<String, Object> sh = new LinkedHashMap<>();
                        sh.put("name", s.getShift().getShiftName());
                        if (s.getShift().getStartTime() != null) sh.put("startTime", s.getShift().getStartTime().format(ChatbotQuerySupport.TIME_FMT));
                        if (s.getShift().getEndTime() != null) sh.put("endTime", s.getShift().getEndTime().format(ChatbotQuerySupport.TIME_FMT));
                        shifts.add(sh);
                    }
                }
                var rule = resolved.rule();
                Map<String, Object> dayRow = new LinkedHashMap<>();
                dayRow.put("date", resolved.date().toString());
                dayRow.put("dayOfWeek", support.formatDayOfWeek(resolved.date().getDayOfWeek()));
                dayRow.put("dayStatus", resolved.apiStatus());
                dayRow.put("dayState", resolved.dayState().name());
                dayRow.put("isDayOff", resolved.isDayOff());
                dayRow.put("hasShiftAssigned", resolved.hasAssignedShift());
                dayRow.put("dayType", resolved.displayLabel());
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

        List<UserShiftSchedule> schedules = userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                target.getId(), Date.valueOf(start), Date.valueOf(end));
        Map<LocalDate, List<UserShiftSchedule>> byDate = new HashMap<>();
        if (schedules != null) {
            for (UserShiftSchedule s : schedules) {
                if (s.getScheduleDate() != null) {
                    byDate.computeIfAbsent(s.getScheduleDate().toLocalDate(), k -> new ArrayList<>()).add(s);
                }
            }
        }

        boolean hasRosterInPeriod = !byDate.isEmpty();
        Set<LocalDate> approvedLeaveDates = new HashSet<>();
        if (leaveRequestDayRepository != null && target.getId() != null) {
            try {
                List<LocalDate> leaveDates = leaveRequestDayRepository
                        .findApprovedLeaveDatesForUserBetween(target.getId(), start, end);
                if (leaveDates != null) {
                    approvedLeaveDates.addAll(leaveDates);
                }
            } catch (Exception ignored) {
            }
        }

        List<Map<String, Object>> days = new ArrayList<>();
        LocalDate cur = start;
        int guard = 0;
        while (!cur.isAfter(end) && guard++ < 62) {
            List<UserShiftSchedule> dayList = byDate.getOrDefault(cur, List.of());
            dayList = dayList.stream()
                    .sorted(Comparator.comparing(s -> s.getShift() != null && s.getShift().getStartTime() != null
                            ? s.getShift().getStartTime() : LocalTime.MIN))
                    .toList();

            List<Map<String, Object>> shifts = new ArrayList<>();
            for (UserShiftSchedule s : dayList) {
                if (s.getShift() != null) {
                    Map<String, Object> sh = new LinkedHashMap<>();
                    sh.put("name", s.getShift().getShiftName());
                    if (s.getShift().getStartTime() != null) sh.put("startTime", s.getShift().getStartTime().format(ChatbotQuerySupport.TIME_FMT));
                    if (s.getShift().getEndTime() != null) sh.put("endTime", s.getShift().getEndTime().format(ChatbotQuerySupport.TIME_FMT));
                    shifts.add(sh);
                }
            }

            String baseShiftSummary = null;
            if (!shifts.isEmpty()) {
                Map<String, Object> first = shifts.get(0);
                baseShiftSummary = first.get("name")
                        + (first.get("startTime") != null && first.get("endTime") != null
                        ? " (" + first.get("startTime") + " - " + first.get("endTime") + ")" : "");
            }

            Map<String, Object> dayRow = new LinkedHashMap<>();
            dayRow.put("date", cur.toString());
            dayRow.put("dayOfWeek", support.formatDayOfWeek(cur.getDayOfWeek()));
            if (effectiveDayRuleService != null) {
                Shift primaryShift = !dayList.isEmpty() ? dayList.get(0).getShift() : null;
                var view = effectiveDayRuleService.describeUserDay(
                        target, cur, primaryShift, !shifts.isEmpty(), hasRosterInPeriod, approvedLeaveDates.contains(cur));
                var rule = view.rule();
                dayRow.put("dayStatus", view.dayStatus());
                dayRow.put("isDayOff", view.isDayOff());
                dayRow.put("hasShiftAssigned", !shifts.isEmpty());
                dayRow.put("dayType", view.label());
                if (view.isPublicHoliday()) {
                    dayRow.put("isPublicHoliday", true);
                    if (view.ruleTitle() != null) dayRow.put("holidayName", view.ruleTitle());
                }
                if (view.hasExceptionOverride()) {
                    dayRow.put("hasExceptionOverride", true);
                    if (view.ruleTitle() != null) dayRow.put("ruleTitle", view.ruleTitle());
                }
                if (view.note() != null) {
                    dayRow.put("note", view.note());
                }
                if (rule.effectiveStart() != null) {
                    dayRow.put("effectiveStartTime", rule.effectiveStart().format(ChatbotQuerySupport.TIME_FMT));
                }
                if (rule.effectiveEnd() != null) {
                    dayRow.put("effectiveEndTime", rule.effectiveEnd().format(ChatbotQuerySupport.TIME_FMT));
                }
                if (rule.allowRemoteWithoutGps()) dayRow.put("allowRemoteWithoutGps", true);
                if (rule.waiveLate()) dayRow.put("waiveLate", true);
                if (rule.waiveEarlyLeave()) dayRow.put("waiveEarlyLeave", true);
                if (!rule.isWorkingDay() && rule.countsInNominalWorkdays() && rule.excusePayRate() != null) {
                    dayRow.put("excusePayRate", rule.excusePayRate());
                }
            } else if (workingDayService != null) {
                var cls = workingDayService.classifyUserDay(
                        cur, !shifts.isEmpty(), hasRosterInPeriod, approvedLeaveDates.contains(cur), baseShiftSummary);
                dayRow.put("dayStatus", cls.status().name());
                dayRow.put("isDayOff", cls.isDayOff());
                dayRow.put("hasShiftAssigned", !shifts.isEmpty());
                dayRow.put("dayType", cls.label());
                if (cls.isPublicHoliday()) {
                    dayRow.put("isPublicHoliday", true);
                    if (cls.note() != null) dayRow.put("holidayName", cls.note());
                } else if (cls.note() != null) {
                    dayRow.put("note", cls.note());
                }
            } else {
                dayRow.put("isDayOff", shifts.isEmpty());
                dayRow.put("hasShiftAssigned", !shifts.isEmpty());
            }
            dayRow.put("shifts", shifts);
            days.add(dayRow);
            cur = cur.plusDays(1);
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
        boolean hasRosterInPeriod = !explicitShiftDates.isEmpty();
        Set<LocalDate> approvedLeaves = new HashSet<>();
        if (leaveRequestDayRepository != null) {
            try {
                List<LocalDate> dates = leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(targetUserId, start, end);
                if (dates != null) approvedLeaves.addAll(dates);
            } catch (Exception ignored) {
            }
        }
        int effectiveWorkdays = 0;
        int holidayDays = 0;
        int restDays = 0;
        Map<String, Object> summary = new LinkedHashMap<>();

        Map<LocalDate, Shift> primaryShiftByDate = new HashMap<>();
        if (schedules != null) {
            for (UserShiftSchedule s : schedules) {
                if (s.getScheduleDate() != null && s.getShift() != null) {
                    primaryShiftByDate.putIfAbsent(s.getScheduleDate().toLocalDate(), s.getShift());
                }
            }
        }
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
            summary.put("scheduledShiftDays", effectiveWorkdays);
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
                summary.put("note", String.format("Trong khoảng %s đến %s có %d ngày đã phân ca (%d ngày lễ, %d ngày nghỉ).",
                        start, end, effectiveWorkdays, holidayDays, restDays));
            }
            return Optional.of(summary);
        }

        if (effectiveDayRuleService != null) {
            LocalDate cur = start;
            int guard = 0;
            com.attendance.module.leave.service.EffectiveDayRuleService.UserDayView singleDayView = null;
            while (!cur.isAfter(end) && guard++ < 62) {
                boolean hasExplicit = explicitShiftDates.contains(cur);
                var view = effectiveDayRuleService.describeUserDay(
                        targetUser, cur, primaryShiftByDate.get(cur), hasExplicit, hasRosterInPeriod, approvedLeaves.contains(cur));
                if (start.equals(end)) {
                    singleDayView = view;
                }
                if (hasExplicit && !view.isDayOff()) {
                    effectiveWorkdays++;
                } else if (view.isPublicHoliday()) {
                    holidayDays++;
                } else if (view.isDayOff()) {
                    restDays++;
                }
                cur = cur.plusDays(1);
            }

            summary.put("scheduledShiftDays", effectiveWorkdays);
            summary.put("shiftNames", shiftNames);
            summary.put("hasShiftAssigned", !explicitShiftDates.isEmpty());
            if (singleDayView != null) {
                summary.put("isWorkingDay", !singleDayView.isDayOff());
                summary.put("isDayOff", singleDayView.isDayOff());
                summary.put("dayTypeLabel", singleDayView.label());
                if (singleDayView.ruleTitle() != null) {
                    summary.put("ruleTitle", singleDayView.ruleTitle());
                }
                if (singleDayView.isDayOff()) {
                    String reason = singleDayView.note() != null && !singleDayView.note().isBlank()
                            ? singleDayView.label() + " (" + singleDayView.note() + ")"
                            : singleDayView.label();
                    summary.put("note", String.format("Ngày %s (%s) là %s — không cần chấm công.",
                            start, support.formatDayOfWeek(start.getDayOfWeek()), reason));
                } else if (shiftNames.isEmpty()) {
                    summary.put("note", String.format("Ngày %s (%s) chưa được phân ca làm việc.",
                            start, support.formatDayOfWeek(start.getDayOfWeek())));
                } else {
                    String shiftText = String.join(", ", shiftNames);
                    summary.put("effectiveShift", shiftText);
                    String extra = singleDayView.note() != null ? " — " + singleDayView.note() : "";
                    summary.put("note", String.format("Ngày %s (%s) là %s (%s)%s.",
                            start, support.formatDayOfWeek(start.getDayOfWeek()), singleDayView.label(), shiftText, extra));
                }
            } else {
                summary.put("note", String.format("Trong khoảng %s đến %s có %d ngày đã phân ca (%d ngày lễ, %d ngày nghỉ).",
                        start, end, effectiveWorkdays, holidayDays, restDays));
            }
        } else if (workingDayService != null) {
            LocalDate cur = start;
            int guard = 0;
            com.attendance.module.leave.service.WorkingDayService.UserDayClassification singleDayCls = null;
            while (!cur.isAfter(end) && guard++ < 62) {
                boolean hasExplicit = explicitShiftDates.contains(cur);
                var cls = workingDayService.classifyUserDay(
                        cur, hasExplicit, hasRosterInPeriod, approvedLeaves.contains(cur));
                if (start.equals(end)) {
                    singleDayCls = cls;
                }
                if (hasExplicit && !cls.isDayOff()) {
                    effectiveWorkdays++;
                } else if (cls.isPublicHoliday()) {
                    holidayDays++;
                } else if (cls.isDayOff()) {
                    restDays++;
                }
                cur = cur.plusDays(1);
            }

            summary.put("scheduledShiftDays", effectiveWorkdays);
            summary.put("shiftNames", shiftNames);
            summary.put("hasShiftAssigned", !explicitShiftDates.isEmpty());
            if (singleDayCls != null) {
                summary.put("isWorkingDay", !singleDayCls.isDayOff());
                summary.put("isDayOff", singleDayCls.isDayOff());
                summary.put("dayTypeLabel", singleDayCls.label());
                if (singleDayCls.isDayOff()) {
                    String reason = singleDayCls.note() != null && !singleDayCls.note().isBlank()
                            ? singleDayCls.label() + " (" + singleDayCls.note() + ")"
                            : singleDayCls.label();
                    summary.put("note", String.format("Ngày %s (%s) là %s — không cần chấm công.",
                            start, support.formatDayOfWeek(start.getDayOfWeek()), reason));
                } else if (shiftNames.isEmpty()) {
                    summary.put("note", String.format("Ngày %s (%s) chưa được phân ca làm việc.",
                            start, support.formatDayOfWeek(start.getDayOfWeek())));
                } else {
                    String shiftText = String.join(", ", shiftNames);
                    summary.put("effectiveShift", shiftText);
                    summary.put("note", String.format("Ngày %s (%s) là Ngày làm việc theo lịch (%s).",
                            start, support.formatDayOfWeek(start.getDayOfWeek()), shiftText));
                }
            } else {
                summary.put("note", String.format("Trong khoảng %s đến %s có %d ngày đã phân ca (%d ngày lễ, %d ngày nghỉ).",
                        start, end, effectiveWorkdays, holidayDays, restDays));
            }
        } else {
            summary.put("scheduledShiftDays", explicitShiftDates.size());
            summary.put("shiftNames", shiftNames);
            summary.put("note", explicitShiftDates.isEmpty()
                    ? "Không có ca làm việc nào được phân công trong khoảng " + start + " đến " + end + "."
                    : "Có " + explicitShiftDates.size() + " ngày được phân công ca làm việc trong khoảng " + start + " đến " + end + ".");
        }
        return Optional.of(summary);
    }
}
