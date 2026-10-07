package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.ScheduleRequestDTO;
import com.attendance.dto.ScheduleResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.exception.ErrorCode;
import com.attendance.model.Shift;
import com.attendance.model.User;
import com.attendance.model.UserShiftSchedule;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.service.IdempotencyService;
import com.attendance.repository.ShiftRepository;
import com.attendance.repository.UserRepository;
import com.attendance.repository.UserShiftScheduleRepository;
import org.springframework.web.bind.annotation.*;

import java.sql.Date;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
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

    @GetMapping
    public ApiResponse<List<ScheduleResponseDTO>> getSchedules(@RequestParam Date startDate, @RequestParam Date endDate) {
        List<UserShiftSchedule> schedules = scheduleRepository.findByTenantIdAndUserIdInAndScheduleDateBetween(
                dataScopeService.currentTenantId(), dataScopeService.visibleUserIds(), startDate, endDate);
        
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

        Long tenantId = dataScopeService.currentTenantId();

        // Xác định effectiveKey: ưu tiên X-Idempotency-Key từ client, hoặc fallback fingerprint chống spam tức thời (5s)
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
            if (!dataScopeService.canAccessUser(dto.getUserId())) {
                throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền thao tác lịch của nhân viên này");
            }
            User user = userRepository.findByTenantIdAndIdIn(tenantId, List.of(dto.getUserId())).stream().findFirst()
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
            Shift shift = shiftRepository.findByTenantIdAndId(tenantId, dto.getShiftId())
                    .orElseThrow(() -> new AppException(ErrorCode.SHIFT_NOT_FOUND));

            Optional<UserShiftSchedule> existing = scheduleRepository.findByTenantIdAndUserIdAndScheduleDate(
                    tenantId, user.getId(), dto.getScheduleDate());
            
            UserShiftSchedule schedule = existing.orElseGet(() -> UserShiftSchedule.builder().build());
            schedule.setTenantId(tenantId);
            schedule.setUser(user);
            schedule.setShift(shift);
            schedule.setScheduleDate(dto.getScheduleDate());
            schedule.setNote(dto.getNote());
            
            UserShiftSchedule saved = scheduleRepository.save(schedule);

            ScheduleResponseDTO res = ScheduleResponseDTO.builder()
                    .id(saved.getId())
                    .userId(user.getId())
                    .employeeCode(user.getEmployeeCode())
                    .fullName(user.getFullName())
                    .shiftId(shift.getId())
                    .shiftName(shift.getShiftName())
                    .scheduleDate(saved.getScheduleDate())
                    .note(saved.getNote())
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
    public ApiResponse<Void> deleteSchedule(@RequestParam Long userId, @RequestParam Date scheduleDate) {
        if (!dataScopeService.canAccessUser(userId)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xóa lịch của nhân viên này");
        }
        Optional<UserShiftSchedule> existing = scheduleRepository.findByTenantIdAndUserIdAndScheduleDate(
                dataScopeService.currentTenantId(), userId, scheduleDate);
        if (existing.isPresent()) {
            scheduleRepository.delete(existing.get());
            return ApiResponse.success("Xóa lịch xếp ca thành công (Nhân viên sẽ quay về ca mặc định)", null);
        }
        throw new AppException(ErrorCode.SHIFT_NOT_FOUND, "Không tìm thấy lịch xếp ca đặc biệt trong ngày này.");
    }
}
