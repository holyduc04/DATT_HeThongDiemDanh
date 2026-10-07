package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.ShiftChangeRequestDTO;
import com.attendance.exception.AppException;
import com.attendance.exception.ErrorCode;
import com.attendance.model.Shift;
import com.attendance.model.ShiftChangeRequest;
import com.attendance.model.User;
import com.attendance.model.ApprovalStatus;
import com.attendance.model.UserShiftSchedule;
import com.attendance.repository.ShiftChangeRequestRepository;
import com.attendance.repository.ShiftRepository;
import com.attendance.repository.UserRepository;
import com.attendance.repository.UserShiftScheduleRepository;
import com.attendance.service.AuditLogService;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.service.IdempotencyService;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.sql.Date;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/shift-requests")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class ShiftChangeRequestController {

    private final ShiftChangeRequestRepository shiftChangeRequestRepository;
    private final UserRepository userRepository;
    private final ShiftRepository shiftRepository;
    private final UserShiftScheduleRepository scheduleRepository;
    private final AuditLogService auditLogService;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;
    private final IdempotencyService idempotencyService;

    // 1. Nộp đơn xin đổi ca (Áp dụng Idempotency Key chống spam và race condition)
    @PostMapping("/submit")
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> submitShiftRequest(
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody Map<String, Object> payload) {

        if (!payload.containsKey("userId") || !payload.containsKey("targetDate") || !payload.containsKey("requestedShiftId")) {
            throw new AppException(ErrorCode.MISSING_REQUIRED_FIELD, "Thiếu thông tin bắt buộc: userId, targetDate, requestedShiftId");
        }

        Long userId = Long.valueOf(payload.get("userId").toString());
        Long tenantId = dataScopeService.currentTenantId();

        String effectiveKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? "IDEMP_REQ_" + tenantId + "_" + idempotencyKey.trim()
                : idempotencyService.generateFingerprint("SPAM_REQ", tenantId, userId, "SUBMIT",
                        payload.get("targetDate") + "_" + payload.get("requestedShiftId"));

        Duration ttl = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? Duration.ofMinutes(15)
                : Duration.ofSeconds(5);

        IdempotencyService.AcquireResult acquireResult = idempotencyService.tryAcquire(effectiveKey, ttl);
        if (acquireResult.isInProgress()) {
            throw new AppException(ErrorCode.IDEMPOTENCY_KEY_IN_PROGRESS,
                    "Yêu cầu nộp đơn đổi/đăng ký ca này đang được xử lý, vui lòng không bấm liên tục.");
        }
        if (acquireResult.getCachedResponse() != null) {
            @SuppressWarnings("unchecked")
            ApiResponse<ShiftChangeRequestDTO> cached = (ApiResponse<ShiftChangeRequestDTO>) acquireResult.getCachedResponse();
            return ResponseEntity.ok(cached);
        }

        try {
            Date targetDate;
            try {
                targetDate = Date.valueOf(payload.get("targetDate").toString());
            } catch (IllegalArgumentException e) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Định dạng targetDate không hợp lệ (YYYY-MM-DD)!");
            }

            Long requestedShiftId = Long.valueOf(payload.get("requestedShiftId").toString());
            String reason = payload.getOrDefault("reason", "").toString();

            if (!dataScopeService.canAccessUser(userId)) {
                throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền gửi đơn cho nhân viên này");
            }
            User user = userRepository.findByTenantIdAndIdIn(tenantId, List.of(userId)).stream().findFirst()
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

            Shift requestedShift = shiftRepository.findByTenantIdAndId(tenantId, requestedShiftId)
                    .orElseThrow(() -> new AppException(ErrorCode.SHIFT_NOT_FOUND));

            // Xác định ca hiện tại (xếp ca riêng hoặc ca mặc định của nhân viên)
            Shift currentShift = user.getShift();
            Optional<UserShiftSchedule> existingSchedule = scheduleRepository.findByTenantIdAndUserIdAndScheduleDate(
                    tenantId, userId, targetDate);
            if (existingSchedule.isPresent()) {
                currentShift = existingSchedule.get().getShift();
            }

            ShiftChangeRequest request = ShiftChangeRequest.builder()
                    .tenantId(user.getTenantId())
                    .user(user)
                    .targetDate(targetDate)
                    .currentShift(currentShift)
                    .requestedShift(requestedShift)
                    .reason(reason)
                    .status(ApprovalStatus.PENDING.value())
                    .build();

            ShiftChangeRequest saved = shiftChangeRequestRepository.save(request);
            ApiResponse<ShiftChangeRequestDTO> response = ApiResponse.success("Nộp đơn đổi ca thành công!", ShiftChangeRequestDTO.fromEntity(saved));
            idempotencyService.complete(effectiveKey, response, ttl);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            idempotencyService.release(effectiveKey);
            throw e;
        }
    }

    // 2. Nhân viên lấy lịch sử đơn xin đổi ca của mình
    @GetMapping("/my-requests")
    public ResponseEntity<ApiResponse<List<ShiftChangeRequestDTO>>> getMyShiftRequests(@RequestParam(required = false) Long userId) {
        User current = authenticatedUserService.getCurrentUser();
        List<ShiftChangeRequest> list = shiftChangeRequestRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(
                dataScopeService.currentTenantId(), current.getId());
        List<ShiftChangeRequestDTO> dtos = list.stream()
                .map(ShiftChangeRequestDTO::fromEntity)
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(dtos));
    }

    // 3. Admin / Manager lấy danh sách các đơn chờ duyệt
    @GetMapping("/pending")
    public ResponseEntity<ApiResponse<List<ShiftChangeRequestDTO>>> getPendingShiftRequests() {
        List<ShiftChangeRequest> list = shiftChangeRequestRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(
                dataScopeService.currentTenantId(), ApprovalStatus.PENDING.value())
                .stream()
                .filter(request -> dataScopeService.canAccessUser(request.getUser().getId()))
                .toList();
        List<ShiftChangeRequestDTO> dtos = list.stream()
                .map(ShiftChangeRequestDTO::fromEntity)
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(dtos));
    }

    // 4. Admin / Manager phê duyệt đơn đổi ca
    @PostMapping("/{id}/approve")
    @Transactional
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> approveShiftRequest(@PathVariable Long id, @RequestParam(required = false) Long approverId) {
        ShiftChangeRequest request = shiftChangeRequestRepository.findByTenantIdAndId(dataScopeService.currentTenantId(), id)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND));

        if (ApprovalStatus.fromValue(request.getStatus()) != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }

        if (!dataScopeService.canAccessUser(request.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xử lý đơn ngoài phạm vi quản lý.");
        }

        User approver = authenticatedUserService.getCurrentUser();
        if (approver == null && approverId != null) {
            approver = userRepository.findById(approverId).orElse(null);
        }

        request.setStatus(ApprovalStatus.APPROVED.value());
        request.setApprover(approver);
        shiftChangeRequestRepository.save(request);

        // TỰ ĐỘNG CẬP NHẬT LỊCH XẾP CA (UserShiftSchedule)
        Optional<UserShiftSchedule> existingSchedule = scheduleRepository.findByTenantIdAndUserIdAndScheduleDate(
                request.getTenantId(), request.getUser().getId(), request.getTargetDate());

        UserShiftSchedule schedule = existingSchedule.orElseGet(() -> UserShiftSchedule.builder().build());
        schedule.setTenantId(request.getTenantId());
        schedule.setUser(request.getUser());
        schedule.setShift(request.getRequestedShift());
        schedule.setScheduleDate(request.getTargetDate());
        schedule.setNote("Đổi ca theo đơn được duyệt #" + request.getId());
        scheduleRepository.save(schedule);

        auditLogService.record(
                "APPROVE_SHIFT_CHANGE_REQUEST",
                "ShiftChangeRequest",
                request.getId(),
                approver,
                ApprovalStatus.PENDING.value(),
                ApprovalStatus.APPROVED.value() + " -> Assigned shift: " + request.getRequestedShift().getShiftName() + " on " + request.getTargetDate());

        return ResponseEntity.ok(ApiResponse.success("Đã phê duyệt đơn xin đổi ca và cập nhật lịch xếp ca thành công!", ShiftChangeRequestDTO.fromEntity(request)));
    }

    // 5. Admin / Manager từ chối đơn đổi ca
    @PostMapping("/{id}/reject")
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> rejectShiftRequest(
            @PathVariable Long id,
            @RequestParam(required = false) Long approverId,
            @RequestBody(required = false) Map<String, Object> body) {
        ShiftChangeRequest request = shiftChangeRequestRepository.findByTenantIdAndId(dataScopeService.currentTenantId(), id)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND));

        if (ApprovalStatus.fromValue(request.getStatus()) != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }

        if (!dataScopeService.canAccessUser(request.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xử lý đơn ngoài phạm vi quản lý.");
        }

        User approver = authenticatedUserService.getCurrentUser();
        if (approver == null && approverId != null) {
            approver = userRepository.findById(approverId).orElse(null);
        }

        String rejectionReason = (body != null && body.containsKey("reason")) ? body.get("reason").toString() : null;

        request.setStatus(ApprovalStatus.REJECTED.value());
        request.setApprover(approver);
        request.setRejectionReason(rejectionReason);
        shiftChangeRequestRepository.save(request);

        auditLogService.record(
                "REJECT_SHIFT_CHANGE_REQUEST",
                "ShiftChangeRequest",
                request.getId(),
                approver,
                ApprovalStatus.PENDING.value(),
                ApprovalStatus.REJECTED.value() + ": " + rejectionReason);

        return ResponseEntity.ok(ApiResponse.success("Đã từ chối đơn xin đổi ca!", ShiftChangeRequestDTO.fromEntity(request)));
    }
}
