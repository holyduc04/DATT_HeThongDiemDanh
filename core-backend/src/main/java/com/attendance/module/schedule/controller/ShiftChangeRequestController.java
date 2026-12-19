package com.attendance.module.schedule.controller;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.engine.meta.ChatbotCapable;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.model.ApprovalDecision;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.RequestWithdrawalService;
import com.attendance.module.schedule.dto.ShiftChangeRequestDTO;
import com.attendance.module.schedule.dto.SubmitShiftChangeRequest;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.schedule.service.DepartmentScheduleService;
import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.RequestCancellationReason;
import com.attendance.module.system.dto.RequestRejectionReason;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.IdempotencyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/shift-requests")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class ShiftChangeRequestController {

    private final EmployeeRequestRepository employeeRequestRepository;
    private final UserRepository userRepository;
    private final ShiftRepository shiftRepository;
    private final UserShiftScheduleRepository scheduleRepository;
    private final ApprovalDecisionRepository approvalDecisionRepository;
    private final AuditLogService auditLogService;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;
    private final IdempotencyService idempotencyService;
    private final DepartmentScheduleService departmentScheduleService;
    private final TimesheetRequestGateService requestGate;
    private final RequestWithdrawalService requestWithdrawalService;
    private final jakarta.persistence.EntityManager entityManager;

    // 1. Nộp đơn xin đổi ca (Áp dụng Idempotency Key & In-Memory Quota Check chống quá tải định biên)
    @ChatbotCapable(
            operationId = "create_shift_change_request",
            title = "Đơn xin đổi ca làm việc",
            description = "Gửi đơn xin đổi sang ca làm việc mong muốn vào ngày targetDate (YYYY-MM-DD) kèm requestedShiftId và lý do cụ thể."
    )
    @PostMapping("/submit")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> submitShiftRequest(
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody SubmitShiftChangeRequest payload) {

        if (payload == null || payload.userId() == null || payload.targetDate() == null
                || payload.requestedShiftId() == null) {
            throw new AppException(ErrorCode.MISSING_REQUIRED_FIELD, "Thiếu thông tin bắt buộc: userId, targetDate, requestedShiftId");
        }

        Long userId = payload.userId();
        Long tenantId = dataScopeService.currentTenantId();
        if (!dataScopeService.canAccessUser(userId, "shift:swap_propose")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền gửi đơn cho nhân viên này");
        }

        // 1. Kiểm tra Idempotency Key
        String effectiveKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? "IDEMP_REQ_" + tenantId + "_" + userId + "_" + idempotencyKey.trim()
                : idempotencyService.generateFingerprint("SPAM_REQ", tenantId, userId, "SUBMIT",
                         payload.targetDate() + "_" + payload.requestedShiftId() + "_"
                                 + payload.currentShiftId() + "_" + payload.targetUserId());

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
            targetDate = Date.valueOf(payload.targetDate());
        } catch (IllegalArgumentException e) {
            idempotencyService.release(effectiveKey);
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Định dạng targetDate không hợp lệ (YYYY-MM-DD)!");
        }

        Long requestedShiftId = payload.requestedShiftId();
        String reason = payload.reason();
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            idempotencyService.release(effectiveKey);
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần nêu lý do đổi ca, tối đa 500 ký tự");
        }
        reason = reason.trim();
        Long targetUserId = payload.targetUserId();

        try {
            User user = userRepository.findByIdIn(List.of(userId)).stream().findFirst()
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

            // Serialize submissions and decisions across instances, even with different idempotency keys.
            requestGate.assertOpenForRequest(targetDate.toLocalDate(), targetDate.toLocalDate(), user.getDepartmentId());

            Shift requestedShift = shiftRepository.findById(requestedShiftId)
                    .orElseThrow(() -> new AppException(ErrorCode.SHIFT_NOT_FOUND));

            // Đơn đổi ca phải chỉ rõ ca gốc nếu ngày đó có nhiều ca gãy.
            List<UserShiftSchedule> currentSchedules = scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(userId, targetDate);
            Long currentShiftId = payload.currentShiftId();
            if (currentShiftId == null && currentSchedules.size() != 1) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Hãy chọn ca hiện tại cần đổi trong ngày");
            }
            UserShiftSchedule currentSchedule = currentSchedules.stream()
                    .filter(s -> currentShiftId == null || s.getShift().getId().equals(currentShiftId))
                    .findFirst()
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Ca hiện tại không thuộc lịch được phân công"));
            Shift currentShift = currentSchedule.getShift();
            if (currentShift.getId().equals(requestedShiftId)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Ca muốn đổi phải khác ca hiện tại");
            }
            assertNoPendingSwap(userId, currentShift.getId(), targetDate);

            User targetUser = null;
            if (targetUserId != null) {
                if (targetUserId.equals(userId)) {
                    throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Không thể đổi ca với chính mình!");
                }
                targetUser = userRepository.findByIdIn(List.of(targetUserId)).stream().findFirst()
                        .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy đồng nghiệp muốn đổi ca"));
                if (user.getDepartmentId() == null || !user.getDepartmentId().equals(targetUser.getDepartmentId())) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ đổi ca với đồng nghiệp cùng phòng ban");
                }
                if (scheduleRepository.findByUserIdAndScheduleDateAndShiftId(targetUserId, targetDate, requestedShiftId).isEmpty()) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Đồng nghiệp không có ca cần đổi trong ngày đã chọn");
                }
                assertNoPendingSwap(targetUserId, requestedShiftId, targetDate);
            }

            boolean autoPeerAccepted = targetUser == null;
            Timestamp peerAcceptedAt = autoPeerAccepted ? new Timestamp(System.currentTimeMillis()) : null;
            EmployeeRequestPayload.ShiftChangePayload reqPayload = new EmployeeRequestPayload.ShiftChangePayload(
                    targetUser != null ? targetUser.getId() : null,
                    targetUser != null ? targetUser.getFullName() : null,
                    currentShift.getId(),
                    currentShift.getShiftName(),
                    requestedShift.getId(),
                    requestedShift.getShiftName(),
                    EmployeeRequestPayload.formatShiftTime(requestedShift),
                    currentSchedule.getId(),
                    autoPeerAccepted,
                    EmployeeRequestPayload.formatTimestamp(peerAcceptedAt),
                    null,
                    null,
                    null
            );

            EmployeeRequest request = EmployeeRequest.builder()
                    .user(user)
                    .requestType(EmployeeRequestType.SHIFT_CHANGE)
                    .startDate(targetDate)
                    .endDate(targetDate)
                    .reason(reason)
                    .isPostPayroll(false)
                    .payloadJson(EmployeeRequestPayload.toJson(reqPayload))
                    .status(ApprovalStatus.PENDING)
                    .build();

            requestGate.assertOpenForRequest(targetDate.toLocalDate(), targetDate.toLocalDate(), user.getDepartmentId());
            EmployeeRequest saved = employeeRequestRepository.save(request);
            ApiResponse<ShiftChangeRequestDTO> response = ApiResponse.success("Nộp đơn đổi ca thành công!", ShiftChangeRequestDTO.fromEntity(saved));
            idempotencyService.complete(effectiveKey, response, ttl);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            idempotencyService.release(effectiveKey);
            throw e;
        }
    }

    // 2. Peer B chấp thuận đề xuất đổi ca từ Peer A
    @PostMapping("/{id}/peer-accept")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> peerAcceptShiftRequest(@PathVariable Long id) {
        User currentUser = authenticatedUserService.getCurrentUser();
        EmployeeRequest request = employeeRequestRepository.findByIdAndRequestType(id, EmployeeRequestType.SHIFT_CHANGE)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND));

        EmployeeRequestPayload.ShiftChangePayload shiftPayload =
                EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());
        if (shiftPayload.targetUserId() == null || currentUser == null
                || !shiftPayload.targetUserId().equals(currentUser.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không phải là đồng nghiệp được chỉ định đổi ca trong yêu cầu này!");
        }
        assertOpenForShiftRequest(request, shiftPayload);
        entityManager.refresh(request);
        shiftPayload = EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());

        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED, "Yêu cầu đổi ca này đã kết thúc xử lý!");
        }
        if (Boolean.TRUE.equals(shiftPayload.peerAccepted())) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED, "Đồng nghiệp đã xác nhận yêu cầu này");
        }

        request.setPayloadJson(EmployeeRequestPayload.toJson(
                shiftPayload.withPeerAccepted(true, new Timestamp(System.currentTimeMillis()))));
        EmployeeRequest updated = employeeRequestRepository.save(request);

        return ResponseEntity.ok(ApiResponse.success("Xác nhận chấp thuận đổi ca thành công! Yêu cầu đang chờ cấp quản lý phê duyệt.", ShiftChangeRequestDTO.fromEntity(updated)));
    }

    // 3. Nhân viên lấy lịch sử đơn xin đổi ca của mình
    @GetMapping("/my-requests")
    public ResponseEntity<ApiResponse<List<ShiftChangeRequestDTO>>> getMyShiftRequests(@RequestParam(required = false) Long userId) {
        User current = authenticatedUserService.getCurrentUser();
        List<EmployeeRequest> list = employeeRequestRepository
                .findByRequestTypeOrderByCreatedAtDesc(EmployeeRequestType.SHIFT_CHANGE)
                .stream()
                .filter(r -> (r.getUser() != null && current.getId().equals(r.getUser().getId()))
                        || current.getId().equals(EmployeeRequestPayload.parseShiftChange(r.getPayloadJson()).targetUserId()))
                .toList();
        List<ShiftChangeRequestDTO> dtos = list.stream()
                .map(ShiftChangeRequestDTO::fromEntity)
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(dtos));
    }

    @GetMapping("/peers")
    @PreAuthorize("hasAuthority('shift:swap_propose')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAvailablePeers(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
            java.time.LocalDate date, @RequestParam Long shiftId) {
        User current = authenticatedUserService.getCurrentUser();
        Date sqlDate = Date.valueOf(date);
        List<Map<String, Object>> peers = scheduleRepository.findByScheduleDateBetween(sqlDate, sqlDate).stream()
                .filter(s -> s.getShift().getId().equals(shiftId))
                .map(UserShiftSchedule::getUser)
                .filter(u -> !u.getId().equals(current.getId()) && current.getDepartmentId() != null
                        && current.getDepartmentId().equals(u.getDepartmentId()))
                .distinct()
                .map(u -> Map.<String, Object>of("id", u.getId(), "fullName", u.getFullName()))
                .toList();
        return ResponseEntity.ok(ApiResponse.success(peers));
    }

    @PostMapping("/{id}/peer-reject")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> peerRejectShiftRequest(
            @PathVariable Long id, @Valid @RequestBody RequestRejectionReason body) {
        User current = authenticatedUserService.getCurrentUser();
        EmployeeRequest request = employeeRequestRepository.findByIdAndRequestType(id, EmployeeRequestType.SHIFT_CHANGE)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND));
        EmployeeRequestPayload.ShiftChangePayload shiftPayload =
                EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());
        if (shiftPayload.targetUserId() == null || !shiftPayload.targetUserId().equals(current.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không phải đồng nghiệp được mời");
        }
        assertOpenForShiftRequest(request, shiftPayload);
        entityManager.refresh(request);
        shiftPayload = EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());
        if (request.getStatus() != ApprovalStatus.PENDING || Boolean.TRUE.equals(shiftPayload.peerAccepted())) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }
        String reason = body.trimmedReason();
        request.setStatus(ApprovalStatus.REJECTED);
        request.setPayloadJson(EmployeeRequestPayload.toJson(shiftPayload.withRejection(null, reason)));
        employeeRequestRepository.save(request);
        approvalDecisionRepository.save(ApprovalDecision.builder()
                .requestType("SHIFT_SWAP_PEER").requestId(id).approverId(current.getId())
                .decision(ApprovalStatus.REJECTED.value()).reason(reason).build());
        return ResponseEntity.ok(ApiResponse.success("Đã từ chối lời mời đổi ca", ShiftChangeRequestDTO.fromEntity(request)));
    }

    // 4. Admin / Manager lấy danh sách các đơn chờ duyệt
    @GetMapping("/pending")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<ShiftChangeRequestDTO>>> getPendingShiftRequests() {
        List<EmployeeRequest> list = employeeRequestRepository
                .findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)
                .stream()
                .filter(this::canReviewBothParticipants)
                .toList();
        List<ShiftChangeRequestDTO> dtos = list.stream()
                .map(ShiftChangeRequestDTO::fromEntity)
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(dtos));
    }

    // 5. Admin / Manager phê duyệt đơn đổi ca
    @PostMapping("/{id}/approve")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> approveShiftRequest(@PathVariable Long id, @RequestParam(required = false) Long approverId) {
        EmployeeRequest request = employeeRequestRepository.findByIdAndRequestType(id, EmployeeRequestType.SHIFT_CHANGE)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND));
        EmployeeRequestPayload.ShiftChangePayload shiftPayload =
                EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());

        if (!canReviewBothParticipants(request)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xử lý đơn ngoài phạm vi quản lý.");
        }
        if (shiftPayload.targetUserId() != null
                && !dataScopeService.canAccessUser(shiftPayload.targetUserId(), "shift:swap_approve")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền đổi lịch của đồng nghiệp ngoài phạm vi quản lý.");
        }
        assertOpenForShiftRequest(request, shiftPayload);
        entityManager.refresh(request);
        shiftPayload = EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());
        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }

        User approver = authenticatedUserService.getCurrentUser();
        assertIndependentApprover(request, approver);

        // Nếu là đổi ca 2 người, bắt buộc Peer B đã xác nhận chấp thuận
        if (shiftPayload.targetUserId() != null && !Boolean.TRUE.equals(shiftPayload.peerAccepted())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Đồng nghiệp được đổi ca chưa xác nhận đồng ý yêu cầu này!");
        }

        Shift requestedShift = shiftPayload.requestedShiftId() != null
                ? shiftRepository.findById(shiftPayload.requestedShiftId())
                        .orElseThrow(() -> new AppException(ErrorCode.SHIFT_NOT_FOUND))
                : null;
        Shift currentShift = shiftPayload.currentShiftId() != null
                ? shiftRepository.findById(shiftPayload.currentShiftId()).orElse(null)
                : null;
        User targetUser = shiftPayload.targetUserId() != null
                ? userRepository.findById(shiftPayload.targetUserId())
                        .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND))
                : null;

        request.setStatus(ApprovalStatus.APPROVED);
        request.setPayloadJson(EmployeeRequestPayload.toJson(shiftPayload.withApproved(approver)));
        employeeRequestRepository.save(request);

        // Kiểm định biên của cả hai phòng ban và ghi lịch trong cùng giao dịch.
        departmentScheduleService.assignSwap(request.getUser(), requestedShift, currentShift,
                targetUser, currentShift, requestedShift,
                request.getStartDate(), approver, request.getId());

        // Lưu vết quyết định phê duyệt ApprovalDecision
        if (approvalDecisionRepository != null && approver != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
                    .requestType("SHIFT_SWAP")
                    .requestId(request.getId())
                    .approverId(approver.getId())
                    .decision(ApprovalStatus.APPROVED.value())
                    .reason("Phê duyệt đổi ca #" + request.getId())
                    .build());
        }

        String requestedShiftName = requestedShift != null ? requestedShift.getShiftName() : shiftPayload.requestedShiftName();
        auditLogService.record(
                "APPROVE_SHIFT_CHANGE_REQUEST",
                "ShiftChangeRequest",
                request.getId(),
                approver,
                ApprovalStatus.PENDING.value(),
                ApprovalStatus.APPROVED.value() + " -> Assigned shift: " + requestedShiftName + " on " + request.getStartDate());

        return ResponseEntity.ok(ApiResponse.success("Đã phê duyệt đơn xin đổi ca và cập nhật lịch xếp ca thành công!", ShiftChangeRequestDTO.fromEntity(request)));
    }

    // 6. Admin / Manager từ chối đơn đổi ca
    @PostMapping("/{id}/reject")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> rejectShiftRequest(
            @PathVariable Long id,
            @RequestParam(required = false) Long approverId,
            @Valid @RequestBody RequestRejectionReason body) {
        EmployeeRequest request = employeeRequestRepository.findByIdAndRequestType(id, EmployeeRequestType.SHIFT_CHANGE)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND));
        EmployeeRequestPayload.ShiftChangePayload shiftPayload =
                EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());

        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }

        if (!canReviewBothParticipants(request)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xử lý đơn ngoài phạm vi quản lý.");
        }
        assertOpenForShiftRequest(request, shiftPayload);
        entityManager.refresh(request);
        shiftPayload = EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());
        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }

        User approver = authenticatedUserService.getCurrentUser();
        assertIndependentApprover(request, approver);

        String rejectionReason = body.trimmedReason();

        request.setStatus(ApprovalStatus.REJECTED);
        request.setPayloadJson(EmployeeRequestPayload.toJson(shiftPayload.withRejection(approver, rejectionReason)));
        employeeRequestRepository.save(request);

        // Lưu vết quyết định từ chối ApprovalDecision
        if (approvalDecisionRepository != null && approver != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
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

    @ChatbotCapable(
            operationId = "cancel_shift_change_request",
            title = "Thu hồi đơn đổi ca",
            description = "Thu hồi hoặc hủy đơn đổi ca làm việc đang chờ duyệt theo mã đơn id."
    )
    @PutMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<ShiftChangeRequestDTO>> cancelShiftRequest(
            @PathVariable Long id,
            @RequestBody(required = false) RequestCancellationReason body) {
        User actor = authenticatedUserService.getCurrentUser();
        String reason = body != null ? body.normalizedReason() : null;
        ShiftChangeRequestDTO cancelled = requestWithdrawalService.cancelShiftChange(id, actor, reason);
        return ResponseEntity.ok(ApiResponse.success("Đã thu hồi đơn xin đổi ca!", cancelled));
    }

    private void assertNoPendingSwap(Long userId, Long shiftId, Date date) {
        boolean hasPending = employeeRequestRepository
                .findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)
                .stream()
                .filter(r -> date.equals(r.getStartDate()))
                .anyMatch(r -> {
                    EmployeeRequestPayload.ShiftChangePayload p =
                            EmployeeRequestPayload.parseShiftChange(r.getPayloadJson());
                    boolean asRequester = r.getUser() != null && userId.equals(r.getUser().getId())
                            && shiftId.equals(p.currentShiftId());
                    boolean asTarget = userId.equals(p.targetUserId())
                            && shiftId.equals(p.requestedShiftId());
                    return asRequester || asTarget;
                });
        if (hasPending) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Ca này đã có đơn đổi ca đang chờ xử lý");
        }
    }

    private boolean canReviewBothParticipants(EmployeeRequest request) {
        EmployeeRequestPayload.ShiftChangePayload p =
                EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());
        return dataScopeService.canAccessUser(request.getUser().getId(), "shift:swap_approve")
                && (p.targetUserId() == null
                || dataScopeService.canAccessUser(p.targetUserId(), "shift:swap_approve"));
    }

    private void assertIndependentApprover(EmployeeRequest request, User approver) {
        EmployeeRequestPayload.ShiftChangePayload p =
                EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());
        if (approver == null || approver.getId().equals(request.getUser().getId())
                || (p.targetUserId() != null && approver.getId().equals(p.targetUserId()))) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Người tham gia đổi ca không được tự duyệt hoặc từ chối đơn");
        }
    }

    private void assertOpenForShiftRequest(EmployeeRequest request, EmployeeRequestPayload.ShiftChangePayload shiftPayload) {
        java.time.LocalDate date = request.getStartDate().toLocalDate();
        requestGate.assertOpenForRequest(date, date, request.getUser().getDepartmentId());
        if (shiftPayload.targetUserId() != null) {
            userRepository.findById(shiftPayload.targetUserId()).ifPresent(targetUser -> {
                if (!java.util.Objects.equals(request.getUser().getDepartmentId(), targetUser.getDepartmentId())) {
                    requestGate.assertOpenForRequest(date, date, targetUser.getDepartmentId());
                }
            });
        }
    }
}
