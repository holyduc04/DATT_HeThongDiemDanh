package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.ShiftChangeRequestDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.model.ApprovalDecision;
import com.attendance.enums.ApprovalStatus;
import com.attendance.model.Shift;
import com.attendance.model.ShiftChangeRequest;
import com.attendance.model.User;
import com.attendance.model.UserShiftSchedule;
import com.attendance.repository.ApprovalDecisionRepository;
import com.attendance.repository.ShiftChangeRequestRepository;
import com.attendance.repository.ShiftRepository;
import com.attendance.repository.UserRepository;
import com.attendance.repository.UserShiftScheduleRepository;
import com.attendance.service.AuditLogService;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.service.IdempotencyService;
import com.attendance.service.ShiftQuotaService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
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
    private final ApprovalDecisionRepository approvalDecisionRepository;
    private final AuditLogService auditLogService;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;
    private final IdempotencyService idempotencyService;
    private final ShiftQuotaService shiftQuotaService;

    // 1. Nộp đơn xin đổi ca (Áp dụng Idempotency Key & In-Memory Quota Check chống quá tải định biên)
    @PostMapping("/submit")
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> submitShiftRequest(
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody Map<String, Object> payload) {

        if (!payload.containsKey("userId") || !payload.containsKey("targetDate") || !payload.containsKey("requestedShiftId")) {
            throw new AppException(ErrorCode.MISSING_REQUIRED_FIELD, "Thiếu thông tin bắt buộc: userId, targetDate, requestedShiftId");
        }

        Long userId = Long.valueOf(payload.get("userId").toString());
        Long tenantId = dataScopeService.currentTenantId();

        // 1. Kiểm tra Idempotency Key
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

        Date targetDate;
        try {
            targetDate = Date.valueOf(payload.get("targetDate").toString());
        } catch (IllegalArgumentException e) {
            idempotencyService.release(effectiveKey);
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Định dạng targetDate không hợp lệ (YYYY-MM-DD)!");
        }

        Long requestedShiftId = Long.valueOf(payload.get("requestedShiftId").toString());
        String reason = payload.getOrDefault("reason", "").toString();
        Long targetUserId = payload.containsKey("targetUserId") && payload.get("targetUserId") != null
                ? Long.valueOf(payload.get("targetUserId").toString())
                : null;

        // 2. Kiểm tra định biên suất ca trong RAM trước khi tạo đơn
        ShiftQuotaService.QuotaReservationResult quotaResult = shiftQuotaService.tryReserveSlot(
                tenantId, requestedShiftId, targetDate, userId);
        if (!quotaResult.isSuccess()) {
            idempotencyService.release(effectiveKey);
            throw new AppException(ErrorCode.SHIFT_SLOT_FULL, quotaResult.getMessage());
        }

        try {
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

            User targetUser = null;
            if (targetUserId != null) {
                if (targetUserId.equals(userId)) {
                    throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Không thể đổi ca với chính mình!");
                }
                targetUser = userRepository.findByTenantIdAndIdIn(tenantId, List.of(targetUserId)).stream().findFirst()
                        .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy đồng nghiệp muốn đổi ca"));
            }

            ShiftChangeRequest request = ShiftChangeRequest.builder()
                    .tenantId(user.getTenantId())
                    .user(user)
                    .targetUser(targetUser)
                    .targetDate(targetDate)
                    .currentShift(currentShift)
                    .requestedShift(requestedShift)
                    .reason(reason)
                    .status(ApprovalStatus.PENDING)
                    .peerAccepted(targetUser == null) // Đổi ca 1 mình thì coi như xong bước peer
                    .peerAcceptedAt(targetUser == null ? new Timestamp(System.currentTimeMillis()) : null)
                    .build();

            ShiftChangeRequest saved = shiftChangeRequestRepository.save(request);
            ApiResponse<ShiftChangeRequestDTO> response = ApiResponse.success("Nộp đơn đổi ca thành công!", ShiftChangeRequestDTO.fromEntity(saved));
            idempotencyService.complete(effectiveKey, response, ttl);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            // Hoàn lại suất ca nếu lỗi
            shiftQuotaService.releaseSlot(tenantId, requestedShiftId, targetDate);
            idempotencyService.release(effectiveKey);
            throw e;
        }
    }

    // 2. Peer B chấp thuận đề xuất đổi ca từ Peer A
    @PostMapping("/{id}/peer-accept")
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> peerAcceptShiftRequest(@PathVariable Long id) {
        User currentUser = authenticatedUserService.getCurrentUser();
        ShiftChangeRequest request = shiftChangeRequestRepository.findByTenantIdAndId(dataScopeService.currentTenantId(), id)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND));

        if (request.getTargetUser() == null || currentUser == null || !request.getTargetUser().getId().equals(currentUser.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không phải là đồng nghiệp được chỉ định đổi ca trong yêu cầu này!");
        }

        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED, "Yêu cầu đổi ca này đã kết thúc xử lý!");
        }

        request.setPeerAccepted(true);
        request.setPeerAcceptedAt(new Timestamp(System.currentTimeMillis()));
        ShiftChangeRequest updated = shiftChangeRequestRepository.save(request);

        return ResponseEntity.ok(ApiResponse.success("Xác nhận chấp thuận đổi ca thành công! Yêu cầu đang chờ cấp quản lý phê duyệt.", ShiftChangeRequestDTO.fromEntity(updated)));
    }

    // 3. Nhân viên lấy lịch sử đơn xin đổi ca của mình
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

    // 4. Admin / Manager lấy danh sách các đơn chờ duyệt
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

    // 5. Admin / Manager phê duyệt đơn đổi ca
    @PostMapping("/{id}/approve")
    @Transactional
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> approveShiftRequest(@PathVariable Long id, @RequestParam(required = false) Long approverId) {
        ShiftChangeRequest request = shiftChangeRequestRepository.findByTenantIdAndId(dataScopeService.currentTenantId(), id)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND));

        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }

        if (!dataScopeService.canAccessUser(request.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xử lý đơn ngoài phạm vi quản lý.");
        }

        User approver = authenticatedUserService.getCurrentUser();
        if (approver == null && approverId != null) {
            approver = userRepository.findById(approverId).orElse(null);
        }

        // Quy tắc bất biến: Cấm tự duyệt đơn đổi ca của chính mình
        if (request.getUser() != null && approver != null && approver.getId().equals(request.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quy tắc an toàn: Người nộp đơn không được tự phê duyệt đơn xin đổi ca của chính mình!");
        }

        // Nếu là đổi ca 2 người, bắt buộc Peer B đã xác nhận chấp thuận
        if (request.getTargetUser() != null && !Boolean.TRUE.equals(request.getPeerAccepted())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Đồng nghiệp được đổi ca chưa xác nhận đồng ý yêu cầu này!");
        }

        request.setStatus(ApprovalStatus.APPROVED);
        request.setApprover(approver);
        shiftChangeRequestRepository.save(request);

        // TỰ ĐỘNG CẬP NHẬT LỊCH XẾP CA (UserShiftSchedule) CHO PEER A
        Optional<UserShiftSchedule> existingScheduleA = scheduleRepository.findByTenantIdAndUserIdAndScheduleDate(
                request.getTenantId(), request.getUser().getId(), request.getTargetDate());

        UserShiftSchedule scheduleA = existingScheduleA.orElseGet(() -> UserShiftSchedule.builder().build());
        scheduleA.setTenantId(request.getTenantId());
        scheduleA.setUser(request.getUser());
        scheduleA.setShift(request.getRequestedShift());
        scheduleA.setScheduleDate(request.getTargetDate());
        scheduleA.setNote("Đổi ca theo đơn được duyệt #" + request.getId());
        scheduleRepository.save(scheduleA);

        // NẾU LÀ ĐỔI CA 2 CHIỀU: CẬP NHẬT LỊCH CHO PEER B
        if (request.getTargetUser() != null && request.getCurrentShift() != null) {
            Optional<UserShiftSchedule> existingScheduleB = scheduleRepository.findByTenantIdAndUserIdAndScheduleDate(
                    request.getTenantId(), request.getTargetUser().getId(), request.getTargetDate());
            UserShiftSchedule scheduleB = existingScheduleB.orElseGet(() -> UserShiftSchedule.builder().build());
            scheduleB.setTenantId(request.getTenantId());
            scheduleB.setUser(request.getTargetUser());
            scheduleB.setShift(request.getCurrentShift());
            scheduleB.setScheduleDate(request.getTargetDate());
            scheduleB.setNote("Đổi chéo ca với " + request.getUser().getFullName() + " theo đơn #" + request.getId());
            scheduleRepository.save(scheduleB);
        }

        // Lưu vết quyết định phê duyệt ApprovalDecision
        if (approvalDecisionRepository != null && approver != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
                    .tenantId(request.getTenantId())
                    .requestType("SHIFT_SWAP")
                    .requestId(request.getId())
                    .approverId(approver.getId())
                    .decision(ApprovalStatus.APPROVED.value())
                    .reason("Phê duyệt đổi ca #" + request.getId())
                    .build());
        }

        auditLogService.record(
                "APPROVE_SHIFT_CHANGE_REQUEST",
                "ShiftChangeRequest",
                request.getId(),
                approver,
                ApprovalStatus.PENDING.value(),
                ApprovalStatus.APPROVED.value() + " -> Assigned shift: " + request.getRequestedShift().getShiftName() + " on " + request.getTargetDate());

        return ResponseEntity.ok(ApiResponse.success("Đã phê duyệt đơn xin đổi ca và cập nhật lịch xếp ca thành công!", ShiftChangeRequestDTO.fromEntity(request)));
    }

    // 6. Admin / Manager từ chối đơn đổi ca
    @PostMapping("/{id}/reject")
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> rejectShiftRequest(
            @PathVariable Long id,
            @RequestParam(required = false) Long approverId,
            @RequestBody(required = false) Map<String, Object> body) {
        ShiftChangeRequest request = shiftChangeRequestRepository.findByTenantIdAndId(dataScopeService.currentTenantId(), id)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND));

        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }

        if (!dataScopeService.canAccessUser(request.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xử lý đơn ngoài phạm vi quản lý.");
        }

        User approver = authenticatedUserService.getCurrentUser();
        if (approver == null && approverId != null) {
            approver = userRepository.findById(approverId).orElse(null);
        }

        // Quy tắc bất biến: Cấm tự từ chối đơn đổi ca của chính mình
        if (request.getUser() != null && approver != null && approver.getId().equals(request.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quy tắc an toàn: Không được tự từ chối đơn đổi ca của chính mình!");
        }

        String rejectionReason = (body != null && body.containsKey("reason")) ? body.get("reason").toString() : null;

        request.setStatus(ApprovalStatus.REJECTED);
        request.setApprover(approver);
        request.setRejectionReason(rejectionReason);
        shiftChangeRequestRepository.save(request);

        // Giải phóng slot quota đã giữ trong RAM nếu đơn bị từ chối
        shiftQuotaService.releaseSlot(request.getTenantId(), request.getRequestedShift().getId(), request.getTargetDate());

        // Lưu vết quyết định từ chối ApprovalDecision
        if (approvalDecisionRepository != null && approver != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
                    .tenantId(request.getTenantId())
                    .requestType("SHIFT_SWAP")
                    .requestId(request.getId())
                    .approverId(approver.getId())
                    .decision(ApprovalStatus.REJECTED.value())
                    .reason(rejectionReason)
                    .build());
        }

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
