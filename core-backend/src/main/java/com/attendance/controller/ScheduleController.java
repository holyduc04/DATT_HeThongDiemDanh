package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.ScheduleRequestDTO;
import com.attendance.dto.ScheduleResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.model.Shift;
import com.attendance.model.User;
import com.attendance.model.UserShiftSchedule;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.service.IdempotencyService;
import com.attendance.service.ShiftQuotaService;
import com.attendance.service.AsyncScheduleBatchWriter;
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
    private final ShiftQuotaService shiftQuotaService;
    private final AsyncScheduleBatchWriter asyncBatchWriter;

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

        User operator = authenticatedUserService.getCurrentUser();
        Long tenantId = operator.getTenantId();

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

        // 2. Kiểm tra định biên ca trong RAM (In-Memory Atomic Quota Counter, < 1ms)
        ShiftQuotaService.QuotaReservationResult quotaResult = shiftQuotaService.tryReserveSlot(
                tenantId, dto.getShiftId(), dto.getScheduleDate(), dto.getUserId());
        if (!quotaResult.isSuccess()) {
            idempotencyService.release(effectiveKey);
            throw new AppException(ErrorCode.SHIFT_SLOT_FULL, quotaResult.getMessage());
        }

        try {
            if (!dataScopeService.canAccessUser(dto.getUserId())) {
                throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền thao tác lịch của nhân viên này");
            }

            // Lấy Shift từ Cache RAM
            Shift shift = asyncBatchWriter.getCachedShift(tenantId, dto.getShiftId());
            if (shift == null) {
                shift = shiftRepository.findByTenantIdAndId(tenantId, dto.getShiftId())
                        .orElseThrow(() -> new AppException(ErrorCode.SHIFT_NOT_FOUND));
            }

            Long branchId = (operator.getBranch() != null) ? operator.getBranch().getId() : 1L;

            // 3. Đẩy tác vụ ghi vào hàng đợi In-Memory Queue (Async Decoupling - Phản hồi trong < 15ms)
            AsyncScheduleBatchWriter.ScheduleTask task = AsyncScheduleBatchWriter.ScheduleTask.builder()
                    .tenantId(tenantId)
                    .userId(dto.getUserId())
                    .shiftId(shift.getId())
                    .shiftName(shift.getShiftName())
                    .scheduleDate(dto.getScheduleDate())
                    .note(dto.getNote())
                    .branchId(branchId)
                    .assignedByUserId(operator.getId())
                    .build();

            boolean queued = asyncBatchWriter.enqueue(task);
            if (!queued) {
                // Fallback nếu hàng đợi RAM quá tải
                shiftQuotaService.releaseSlot(tenantId, dto.getShiftId(), dto.getScheduleDate());
                idempotencyService.release(effectiveKey);
                throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Hệ thống đang tiếp nhận lượng truy cập lớn, vui lòng thử lại sau giây lát.");
            }

            ScheduleResponseDTO res = ScheduleResponseDTO.builder()
                    .userId(dto.getUserId())
                    .shiftId(shift.getId())
                    .shiftName(shift.getShiftName())
                    .scheduleDate(dto.getScheduleDate())
                    .note(dto.getNote())
                    .build();

            ApiResponse<ScheduleResponseDTO> response = ApiResponse.success("Lưu lịch xếp ca thành công (Đang đồng bộ)", res);
            idempotencyService.complete(effectiveKey, response, ttl);
            return response;
        } catch (Exception e) {
            shiftQuotaService.releaseSlot(tenantId, dto.getShiftId(), dto.getScheduleDate());
            idempotencyService.release(effectiveKey);
            throw e;
        }
    }

    @DeleteMapping
    public ApiResponse<Void> deleteSchedule(@RequestParam Long userId, @RequestParam Date scheduleDate) {
        if (!dataScopeService.canAccessUser(userId)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xóa lịch của nhân viên này");
        }
        Long tenantId = dataScopeService.currentTenantId();
        Optional<UserShiftSchedule> existing = scheduleRepository.findByTenantIdAndUserIdAndScheduleDate(
                tenantId, userId, scheduleDate);
        if (existing.isPresent()) {
            UserShiftSchedule sched = existing.get();
            Long shiftId = sched.getShift().getId();
            scheduleRepository.delete(sched);
            // Giải phóng slot và xóa cache RAM
            shiftQuotaService.invalidateQuota(tenantId, shiftId, scheduleDate);
            return ApiResponse.success("Xóa lịch xếp ca thành công (Nhân viên sẽ quay về ca mặc định)", null);
        }
        throw new AppException(ErrorCode.SHIFT_NOT_FOUND, "Không tìm thấy lịch xếp ca đặc biệt trong ngày này.");
    }
}
