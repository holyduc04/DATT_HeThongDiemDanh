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
