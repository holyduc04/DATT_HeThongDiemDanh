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
    private com.attendance.module.leave.service.EffectiveDayRuleService effectiveDayRuleService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator workdayResolutionCoordinator;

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
        if (end.isAfter(start.plusDays(61))) {
            end = start.plusDays(61);
        }

        java.time.format.DateTimeFormatter hmFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        List<com.attendance.module.leave.service.workday.ResolvedWorkday> resolvedDays =
                workdayResolutionCoordinator.resolveRange(currentUser, start, end);
        List<java.util.Map<String, Object>> days = new java.util.ArrayList<>(resolvedDays.size());
        for (var resolved : resolvedDays) {
            java.time.LocalDate cur = resolved.date();
            List<java.util.Map<String, Object>> shifts = new java.util.ArrayList<>();
            for (var eff : resolved.effectiveShifts()) {
                java.util.Map<String, Object> sh = new java.util.LinkedHashMap<>();
                sh.put("id", eff.isOvertime() ? eff.id() : eff.scheduleId());
                sh.put("shiftId", eff.shiftId());
                sh.put("shiftCode", eff.shiftCode());
                sh.put("shiftName", eff.shiftName());
                sh.put("startTime", eff.startTime());
                sh.put("endTime", eff.endTime());
                if (eff.effectiveStartTime() != null && eff.effectiveEndTime() != null) {
                    sh.put("effectiveStartTime", eff.effectiveStartTime());
                    sh.put("effectiveEndTime", eff.effectiveEndTime());
                }
                if (eff.isOvertime()) {
                    sh.put("isOvertime", true);
                    sh.put("otRequestId", eff.otRequestId());
                } else {
                    sh.put("isOvertime", false);
                    sh.put("overridesDayOff", eff.overridesDayOff());
                    sh.put("allowRemoteWithoutGps", eff.allowRemoteWithoutGps());
                    sh.put("waiveLate", eff.waiveLate());
                    sh.put("waiveEarlyLeave", eff.waiveEarlyLeave());
                }
                sh.put("note", eff.note());
                shifts.add(sh);
            }

            var rule = resolved.rule();
            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("date", cur.toString());
            row.put("dayStatus", resolved.apiStatus());
            row.put("dayState", resolved.dayState().name());
            row.put("workScheduleMode", resolved.workScheduleMode().name());
            row.put("isDayOff", resolved.isDayOff());
            row.put("isPublicHoliday", resolved.isPublicHoliday());
            row.put("hasExceptionOverride", resolved.hasExceptionOverride());
            row.put("label", resolved.displayLabel());
            row.put("ruleTitle", resolved.ruleTitle());
            row.put("note", resolved.note());
            if (rule != null && rule.effectiveStart() != null) {
                row.put("effectiveStartTime", rule.effectiveStart().format(hmFmt));
            }
            if (rule != null && rule.effectiveEnd() != null) {
                row.put("effectiveEndTime", rule.effectiveEnd().format(hmFmt));
            }
            if (rule != null) {
                row.put("excusePayRate", rule.excusePayRate());
                row.put("countsInNominalWorkdays", rule.countsInNominalWorkdays());
                row.put("allowRemoteWithoutGps", rule.allowRemoteWithoutGps());
                row.put("waiveLate", rule.waiveLate());
                row.put("waiveEarlyLeave", rule.waiveEarlyLeave());
            }
            row.put("shifts", shifts);
            days.add(row);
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
        List<UserShiftSchedule> rawSchedules = scheduleRepository.findByUserIdInAndScheduleDateBetween(
                visibleUserIds, Date.valueOf(startDate), Date.valueOf(endDate));
        List<UserShiftSchedule> schedules = workdayResolutionCoordinator != null
                ? workdayResolutionCoordinator.filterEffectiveSchedules(rawSchedules)
                : rawSchedules;
        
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
