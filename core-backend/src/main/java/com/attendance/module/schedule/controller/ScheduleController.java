package com.attendance.module.schedule.controller;

import com.attendance.module.schedule.service.DepartmentScheduleService;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.schedule.dto.ScheduleRequestDTO;
import com.attendance.module.schedule.dto.ScheduleResponseDTO;
import com.attendance.module.schedule.dto.CapacityUpdateRequest;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.system.service.IdempotencyService;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.format.annotation.DateTimeFormat;
import jakarta.validation.Valid;

import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/schedules")
@RequiredArgsConstructor
public class ScheduleController {

    private final UserShiftScheduleRepository scheduleRepository;
    private final UserRepository userRepository;
    private final ShiftRepository shiftRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;
    private final IdempotencyService idempotencyService;
    private final com.attendance.module.schedule.service.DepartmentScheduleService departmentScheduleService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.WorkingDayService workingDayService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.EffectiveDayRuleService effectiveDayRuleService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.repository.LeaveRequestDayRepository leaveRequestDayRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.repository.EmployeeRequestRepository employeeRequestRepository;

    @GetMapping("/my-calendar")
    public ApiResponse<List<java.util.Map<String, Object>>> getMyCalendar(
            @RequestParam java.time.LocalDate startDate,
            @RequestParam java.time.LocalDate endDate) {
        User currentUser = authenticatedUserService.getCurrentUser();
        Long userId = currentUser.getId();
        java.time.LocalDate start = startDate;
        java.time.LocalDate end = endDate.isBefore(start) ? start : endDate;

        List<UserShiftSchedule> assigned = scheduleRepository.findByUserIdAndScheduleDateBetween(
                userId, Date.valueOf(start), Date.valueOf(end));
        java.util.Map<java.time.LocalDate, List<UserShiftSchedule>> byDate = new java.util.HashMap<>();
        if (assigned != null) {
            for (UserShiftSchedule s : assigned) {
                if (s.getScheduleDate() != null) {
                    byDate.computeIfAbsent(s.getScheduleDate().toLocalDate(), k -> new java.util.ArrayList<>()).add(s);
                }
            }
        }
        boolean hasRosterInPeriod = !byDate.isEmpty();
        Set<java.time.LocalDate> approvedLeaves = new java.util.HashSet<>();
        if (leaveRequestDayRepository != null) {
            List<java.time.LocalDate> dates = leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(userId, start, end);
            if (dates != null) approvedLeaves.addAll(dates);
        }
        java.util.Map<java.time.LocalDate, List<com.attendance.module.leave.model.EmployeeRequest>> otByDate = new java.util.HashMap<>();
        if (employeeRequestRepository != null) {
            List<com.attendance.module.leave.model.EmployeeRequest> approvedOts = employeeRequestRepository
                    .findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                            com.attendance.enums.EmployeeRequestType.OVERTIME,
                            userId,
                            List.of(com.attendance.enums.ApprovalStatus.APPROVED),
                            Date.valueOf(end),
                            Date.valueOf(start));
            if (approvedOts != null) {
                for (var ot : approvedOts) {
                    if (ot.getStartDate() != null) {
                        otByDate.computeIfAbsent(ot.getStartDate().toLocalDate(), k -> new java.util.ArrayList<>()).add(ot);
                    }
                }
            }
        }

        List<java.util.Map<String, Object>> days = new java.util.ArrayList<>();
        java.time.LocalDate cur = start;
        int guard = 0;
        java.time.format.DateTimeFormatter hmFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        while (!cur.isAfter(end) && guard++ < 62) {
            List<UserShiftSchedule> dayList = byDate.getOrDefault(cur, List.of());
            List<java.util.Map<String, Object>> shifts = new java.util.ArrayList<>();
            java.util.Set<Long> includedShiftIds = new java.util.HashSet<>();
            for (UserShiftSchedule s : dayList) {
                if (s.getShift() != null) {
                    includedShiftIds.add(s.getShift().getId());
                    java.util.Map<String, Object> sh = new java.util.LinkedHashMap<>();
                    sh.put("id", s.getId());
                    sh.put("shiftId", s.getShift().getId());
                    sh.put("shiftName", s.getShift().getShiftName());
                    sh.put("startTime", s.getShift().getStartTime() != null ? s.getShift().getStartTime().toString().substring(0, 5) : "");
                    sh.put("endTime", s.getShift().getEndTime() != null ? s.getShift().getEndTime().toString().substring(0, 5) : "");
                    if (effectiveDayRuleService != null) {
                        var shiftRule = effectiveDayRuleService.resolve(currentUser, cur, s.getShift());
                        if (shiftRule.isWorkingDay() && shiftRule.effectiveStart() != null && shiftRule.effectiveEnd() != null) {
                            sh.put("effectiveStartTime", shiftRule.effectiveStart().format(hmFmt));
                            sh.put("effectiveEndTime", shiftRule.effectiveEnd().format(hmFmt));
                        }
                        sh.put("allowRemoteWithoutGps", shiftRule.allowRemoteWithoutGps());
                        sh.put("waiveLate", shiftRule.waiveLate());
                        sh.put("waiveEarlyLeave", shiftRule.waiveEarlyLeave());
                    }
                    sh.put("isOvertime", false);
                    sh.put("note", s.getNote());
                    shifts.add(sh);
                }
            }
            for (var ot : otByDate.getOrDefault(cur, List.of())) {
                var otPayload = com.attendance.module.leave.model.EmployeeRequestPayload.parseLeave(ot.getPayloadJson());
                Long otShiftId = otPayload.otShiftId();
                if (otShiftId == null || includedShiftIds.contains(otShiftId)) continue;
                Shift otShift = shiftRepository.findById(otShiftId).orElse(null);
                if (otShift == null) continue;
                includedShiftIds.add(otShiftId);
                java.util.Map<String, Object> sh = new java.util.LinkedHashMap<>();
                sh.put("id", "ot-" + ot.getId());
                sh.put("shiftId", otShift.getId());
                sh.put("shiftName", otShift.getShiftName());
                String st = otPayload.otStartLocalDateTime() != null
                        ? otPayload.otStartLocalDateTime().format(hmFmt)
                        : (otShift.getStartTime() != null ? otShift.getStartTime().format(hmFmt) : "");
                String et = otPayload.otEndLocalDateTime() != null
                        ? otPayload.otEndLocalDateTime().format(hmFmt)
                        : (otShift.getEndTime() != null ? otShift.getEndTime().format(hmFmt) : "");
                sh.put("startTime", st);
                sh.put("endTime", et);
                sh.put("isOvertime", true);
                sh.put("otRequestId", ot.getId());
                sh.put("note", "Tăng ca đã duyệt");
                shifts.add(sh);
            }

            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("date", cur.toString());
            if (workingDayService != null) {
                var cls = workingDayService.classifyUserDay(cur, !dayList.isEmpty(), hasRosterInPeriod, approvedLeaves.contains(cur));
                row.put("dayStatus", cls.status().name());
                row.put("isDayOff", cls.isDayOff());
                row.put("isPublicHoliday", cls.isPublicHoliday());
                row.put("isMakeupWorkday", cls.isMakeupWorkday());
                row.put("label", cls.label());
                row.put("note", cls.note());
            } else {
                row.put("dayStatus", shifts.isEmpty() ? "WEEKLY_REST" : "ASSIGNED_WORKDAY");
                row.put("isDayOff", shifts.isEmpty());
                row.put("label", shifts.isEmpty() ? "Ngày nghỉ" : "Ngày làm việc");
            }
            if (effectiveDayRuleService != null) {
                Shift primaryShift = !dayList.isEmpty() ? dayList.get(0).getShift() : null;
                var rule = effectiveDayRuleService.resolve(currentUser, cur, primaryShift);
                boolean hasTimeOverride = primaryShift != null
                        && rule.isWorkingDay()
                        && rule.effectiveStart() != null
                        && rule.effectiveEnd() != null
                        && (!rule.effectiveStart().equals(primaryShift.getStartTime())
                        || !rule.effectiveEnd().equals(primaryShift.getEndTime()));
                if (rule.effectiveStart() != null) {
                    row.put("effectiveStartTime", rule.effectiveStart().format(hmFmt));
                }
                if (rule.effectiveEnd() != null) {
                    row.put("effectiveEndTime", rule.effectiveEnd().format(hmFmt));
                }
                row.put("allowRemoteWithoutGps", rule.allowRemoteWithoutGps());
                row.put("waiveLate", rule.waiveLate());
                row.put("waiveEarlyLeave", rule.waiveEarlyLeave());

                List<String> extraNotes = new java.util.ArrayList<>();
                String existingNote = row.get("note") != null ? row.get("note").toString() : "";
                if (rule.title() != null && !rule.title().isBlank() && !existingNote.contains(rule.title())) {
                    extraNotes.add(rule.title());
                }
                if (hasTimeOverride) {
                    extraNotes.add("Giờ hiệu lực: " + rule.effectiveStart().format(hmFmt) + " - " + rule.effectiveEnd().format(hmFmt));
                }
                if (rule.allowRemoteWithoutGps()) {
                    extraNotes.add("Cho phép chấm công không cần GPS");
                }
                if (rule.waiveLate()) {
                    extraNotes.add("Miễn phạt đi muộn");
                }
                if (rule.waiveEarlyLeave()) {
                    extraNotes.add("Miễn phạt về sớm");
                }
                if (!extraNotes.isEmpty()) {
                    String appended = String.join("; ", extraNotes);
                    row.put("note", existingNote.isBlank() ? appended : existingNote + " | " + appended);
                }
            }
            row.put("shifts", shifts);
            days.add(row);
            cur = cur.plusDays(1);
        }
        return ApiResponse.success(days);
    }

    @GetMapping("/assignable-users")
    public ApiResponse<List<com.attendance.module.schedule.service.DepartmentScheduleService.AssignableUser>> assignableUsers() {
        return ApiResponse.success(departmentScheduleService.assignableUsers());
    }

    @GetMapping("/assignable-departments")
    public ApiResponse<List<com.attendance.module.schedule.service.DepartmentScheduleService.AssignableDepartment>> assignableDepartments() {
        return ApiResponse.success(departmentScheduleService.assignableDepartments());
    }

    @GetMapping("/capacities")
    public ApiResponse<List<com.attendance.module.schedule.service.DepartmentScheduleService.CapacityView>> getCapacities(
            @RequestParam Long departmentId) {
        return ApiResponse.success(departmentScheduleService.capacities(departmentId));
    }

    @PutMapping("/capacities/{departmentId}/{shiftId}")
    public ApiResponse<com.attendance.module.schedule.service.DepartmentScheduleService.CapacityView> setCapacity(
            @PathVariable Long departmentId, @PathVariable Long shiftId,
            @Valid @RequestBody CapacityUpdateRequest request) {
        return ApiResponse.success(departmentScheduleService.setCapacity(departmentId, shiftId, request.maxSlots()));
    }

    @GetMapping
    public ApiResponse<List<ScheduleResponseDTO>> getSchedules(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        User currentUser = authenticatedUserService.getCurrentUser();
        Long currentUserId = currentUser.getId();
        // Lịch ca của phòng chỉ mở qua grant schedule:read (Trưởng phòng trở lên) hoặc schedule:assign (người phân ca).
        // Nhân viên/Chuyên viên chỉ có schedule:read_own nên chỉ nhận lịch của chính mình. Không authorize theo Job Title.
        Set<Long> visibleUserIds = new LinkedHashSet<>(dataScopeService.visibleUserIds("schedule:read"));
        visibleUserIds.addAll(dataScopeService.visibleUserIds("schedule:assign"));

        if (dataScopeService.canAccessUser(currentUserId, "schedule:read_own")) {
            visibleUserIds.add(currentUserId);
        }
        List<UserShiftSchedule> schedules = scheduleRepository.findByUserIdInAndScheduleDateBetween(
                visibleUserIds, Date.valueOf(startDate), Date.valueOf(endDate));
        
        List<ScheduleResponseDTO> response = schedules.stream().map(s -> ScheduleResponseDTO.builder()
                .id(s.getId())
                .userId(s.getUser().getId())
                .employeeCode(s.getUser().getEmployeeCode())
                .fullName(s.getUser().getFullName())
                .shiftId(s.getShift().getId())
                .shiftName(s.getShift().getShiftName())
                .scheduleDate(s.getScheduleDate())
                .note(s.getNote())
                .build()
        ).collect(Collectors.toList());
        
        return ApiResponse.success(response);
    }

    @PostMapping
    public ApiResponse<ScheduleResponseDTO> createOrUpdateSchedule(
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody ScheduleRequestDTO dto) {

        User operator = authenticatedUserService.getCurrentUser();
        Long tenantId = 1L;
        if (!dataScopeService.canAccessUser(dto.getUserId(), "schedule:assign")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền phân ca cho nhân viên này");
        }

        // 1. Xác định effectiveKey cho Idempotency Key (chống click đúp và spam)
        String effectiveKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? "IDEMP_SCHED_" + tenantId + "_" + idempotencyKey.trim()
                : idempotencyService.generateFingerprint("SPAM_SCHED", tenantId, dto.getUserId(), "SAVE",
                        dto.getScheduleDate() + "_" + dto.getShiftId());

        Duration ttl = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? Duration.ofMinutes(15)
                : Duration.ofSeconds(5);

        IdempotencyService.AcquireResult acquireResult = idempotencyService.tryAcquire(effectiveKey, ttl);
        if (acquireResult.isInProgress()) {
            throw new AppException(ErrorCode.IDEMPOTENCY_KEY_IN_PROGRESS,
                    "Yêu cầu tạo/cập nhật lịch ca này đang được xử lý, vui lòng không bấm liên tục.");
        }
        if (acquireResult.getCachedResponse() != null) {
            @SuppressWarnings("unchecked")
            ApiResponse<ScheduleResponseDTO> cached = (ApiResponse<ScheduleResponseDTO>) acquireResult.getCachedResponse();
            return cached;
        }

        try {
            UserShiftSchedule saved = departmentScheduleService.assign(dto.getUserId(), dto.getShiftId(),
                    dto.getScheduleDate(), dto.getNote(), operator);

            ScheduleResponseDTO res = ScheduleResponseDTO.builder()
                    .id(saved.getId())
                    .userId(dto.getUserId())
                    .shiftId(saved.getShift().getId())
                    .shiftName(saved.getShift().getShiftName())
                    .scheduleDate(dto.getScheduleDate())
                    .note(dto.getNote())
                    .build();

            ApiResponse<ScheduleResponseDTO> response = ApiResponse.success("Lưu lịch xếp ca thành công", res);
            idempotencyService.complete(effectiveKey, response, ttl);
            return response;
        } catch (Exception e) {
            idempotencyService.release(effectiveKey);
            throw e;
        }
    }

    @DeleteMapping
    @org.springframework.transaction.annotation.Transactional
    public ApiResponse<Void> deleteSchedule(@RequestParam Long userId,
                                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate scheduleDate,
                                            @RequestParam Long shiftId) {
        if (!dataScopeService.canAccessUser(userId, "schedule:assign")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xóa lịch của nhân viên này");
        }
        Optional<UserShiftSchedule> existing = scheduleRepository.findByUserIdAndScheduleDateAndShiftId(userId, Date.valueOf(scheduleDate), shiftId);
        if (existing.isPresent()) {
            UserShiftSchedule sched = existing.get();
            scheduleRepository.delete(sched);
            return ApiResponse.success("Xóa lịch xếp ca thành công", null);
        }
        throw new AppException(ErrorCode.SHIFT_NOT_FOUND, "Không tìm thấy lịch xếp ca đặc biệt trong ngày này.");
    }
}
