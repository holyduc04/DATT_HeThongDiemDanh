package com.attendance.module.chatbot.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionExecutionPort;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.ChatbotActionCompletedEvent;
import com.attendance.module.chatbot.model.ChatbotActionJob;
import com.attendance.module.chatbot.repository.ChatbotActionJobRepository;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.system.service.AuditLogService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Worker thực thi các thao tác CRUD do Chatbot khởi tạo chạy ở tiến trình nền bất đồng bộ (@Async).
 * Đảm bảo:
 * 1. Chống click đúp / lặp đơn (Idempotency Key qua tracking_id).
 * 2. Phục hồi và retry tự động khi gặp sự cố tạm thời (Backoff).
 * 3. Hỗ trợ luồng đồng thuận 2 pha (Two-Phase Peer Consent).
 * 4. Ghi Audit Log và phát thông báo WebSocket thời gian thực.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatbotActionExecutionWorker {

    private final ChatbotActionJobRepository jobRepository;
    private final UserRepository userRepository;
    private final EmployeeRequestRepository employeeRequestRepository;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private final AuditLogService auditLogService;

    @Autowired(required = false)
    private final SimpMessagingTemplate messagingTemplate;

    @Autowired(required = false)
    private ActionRegistry actionRegistry;

    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    @Autowired(required = false)
    private AnnualLeaveService annualLeaveService;

    @Autowired(required = false)
    private TimesheetRequestGateService timesheetRequestGateService;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    @Lazy
    @Autowired(required = false)
    private ChatbotActionExecutionWorker self;

    /**
     * Tạo bản ghi Job và đẩy vào hàng đợi thực thi hoặc chuyển sang chờ đồng thuận đối tác.
     */
    @Transactional
    public ChatbotActionJob queueActionJob(Long userId, String actionType, Map<String, Object> payload) {
        String trackingId = UUID.randomUUID().toString();
        String jsonPayload = "{}";
        try {
            jsonPayload = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            log.warn("Không thể serialize payload sang JSON: {}", e.getMessage());
        }

        boolean requiresPeerConsent = ActionType.CREATE_SHIFT_CHANGE_REQUEST.name().equalsIgnoreCase(actionType)
                && payload != null
                && payload.get("targetUserId") != null;

        String initialStatus = requiresPeerConsent ? "AWAITING_PEER_CONFIRMATION" : "PENDING";

        ChatbotActionJob job = ChatbotActionJob.builder()
                .trackingId(trackingId)
                .userId(userId)
                .actionType(actionType)
                .payload(jsonPayload)
                .status(initialStatus)
                .retryCount(0)
                .maxRetries(3)
                .build();

        ChatbotActionJob saved = jobRepository.save(job);
        log.info("[CHATBOT_ACTION] Đã ghi nhận Job id={} (status={}, trackingId={}) cho user={}",
                saved.getId(), initialStatus, trackingId, userId);

        // Ghi Audit Log
        if (auditLogService != null) {
            try {
                User user = userRepository.findById(userId).orElse(null);
                String email = user != null ? user.getEmail() : "user_" + userId;
                auditLogService.record("QUEUE_ACTION_JOB", "ChatbotActionJob", saved.getId(), email, null, jsonPayload);
            } catch (Exception e) {
                log.warn("Không thể ghi audit log: {}", e.getMessage());
            }
        }

        // Bắn WebSocket thông báo
        broadcastActionUpdate(saved, "ACTION_QUEUED");

        if (!requiresPeerConsent) {
            // Chỉ kích hoạt worker @Async SAU KHI TX1 đã commit xong (tránh self-invocation & rollback-only)
            scheduleAsyncAfterCommit(saved.getId());
        } else {
            log.info("[CHATBOT_ACTION] Tác vụ {} cần sự đồng thuận của đối phương, chuyển trạng thái AWAITING_PEER_CONFIRMATION", actionType);
        }

        return saved;
    }

    private void scheduleAsyncAfterCommit(Long jobId) {
        Runnable trigger = () -> {
            if (self != null) {
                self.executeJobAsync(jobId);
            } else {
                executeJobAsync(jobId);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    trigger.run();
                }
            });
        } else {
            trigger.run();
        }
    }

    /**
     * Tiếp nhận quyết định phản hồi đồng thuận từ đối phương (Peer Consent).
     */
    @Transactional
    public ChatbotActionJob handlePeerConsent(Long jobId, Long peerUserId, boolean approved, String note) {
        ChatbotActionJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tác vụ ID: " + jobId));

        if (!"AWAITING_PEER_CONFIRMATION".equalsIgnoreCase(job.getStatus())) {
            throw new IllegalStateException("Tác vụ này không ở trạng thái chờ đối phương xác nhận (Hiện tại: " + job.getStatus() + ")");
        }

        if (approved) {
            log.info("[CHATBOT_ACTION] Đối phương (user={}) đã chấp thuận tác vụ id={}", peerUserId, jobId);
            job.setStatus("PENDING");
            ChatbotActionJob saved = jobRepository.save(job);
            scheduleAsyncAfterCommit(saved.getId());
            broadcastActionUpdate(saved, "PEER_ACCEPTED");
            return saved;
        } else {
            log.info("[CHATBOT_ACTION] Đối phương (user={}) đã từ chối tác vụ id={}, lý do: {}", peerUserId, jobId, note);
            job.setStatus("REJECTED");
            job.setErrorMessage("Đối phương từ chối: " + (note != null ? note : "Không có lý do chi tiết"));
            ChatbotActionJob saved = jobRepository.save(job);
            broadcastActionUpdate(saved, "PEER_REJECTED");
            return saved;
        }
    }

    @Transactional
    public ChatbotActionJob cancelActionJob(Long jobId, Long actorUserId, String reason) {
        ChatbotActionJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tác vụ ID: " + jobId));
        if (actorUserId == null || !actorUserId.equals(job.getUserId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền hủy tác vụ này");
        }
        String currStatus = job.getStatus() != null ? job.getStatus().trim().toUpperCase() : "";
        if (!java.util.Set.of("PENDING", "AWAITING_PEER_CONFIRMATION", "RETRY_PENDING").contains(currStatus)) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED,
                    "Tác vụ đã hoàn tất hoặc không còn ở trạng thái chờ (Hiện tại: " + job.getStatus() + ")");
        }
        String cleanReason = (reason != null && !reason.isBlank()) ? reason.trim() : null;
        job.setStatus("CANCELLED");
        job.setErrorMessage(cleanReason != null ? "Người dùng hủy: " + cleanReason : "Người dùng chủ động thu hồi tác vụ");
        ChatbotActionJob saved = jobRepository.save(job);

        if (auditLogService != null) {
            try {
                User user = userRepository.findById(actorUserId).orElse(null);
                auditLogService.record("CANCEL_ACTION_JOB", "ChatbotActionJob", saved.getId(), user,
                        currStatus, "CANCELLED" + (cleanReason != null ? "; reason=" + cleanReason : ""));
            } catch (Exception e) {
                log.warn("Không thể ghi audit log khi hủy job: {}", e.getMessage());
            }
        }
        broadcastActionUpdate(saved, "ACTION_CANCELLED");
        return saved;
    }

    /**
     * Thực thi Job ở background thread với transaction độc lập (TX2) cho phần nghiệp vụ,
     * đảm bảo lỗi nghiệp vụ (AppException) không làm rollback trạng thái FAILED & thông báo WebSocket.
     */
    @Async
    public void executeJobAsync(Long jobId) {
        ChatbotActionJob job = jobRepository.findById(jobId).orElse(null);
        if (job == null || (!"PENDING".equalsIgnoreCase(job.getStatus()) && !"RETRY_PENDING".equalsIgnoreCase(job.getStatus()))) {
            return;
        }

        job.setStatus("PROCESSING");
        job = jobRepository.save(job);

        try {
            log.info("[CHATBOT_ACTION] Bắt đầu thực thi Job id={} - Loại: {}", jobId, job.getActionType());
            final ChatbotActionJob currentJob = job;
            Long resultRequestId = runInNewTransaction(() -> executeActionPayload(currentJob));

            job.setStatus("COMPLETED");
            job.setResultRequestId(resultRequestId);
            job.setErrorMessage(null);
            job = jobRepository.save(job);
            log.info("[CHATBOT_ACTION] Hoàn tất thành công Job id={}, resultRequestId={}", jobId, resultRequestId);

            // Bắn WebSocket thông báo hoàn tất & Spring Event hậu xử lý
            broadcastActionUpdate(job, "ACTION_COMPLETED");
            if (eventPublisher != null) {
                eventPublisher.publishEvent(new ChatbotActionCompletedEvent(job, true, resultRequestId, null));
            }

        } catch (AppException bizEx) {
            // Lỗi nghiệp vụ (khóa kỳ công, không đủ quyền, validate sai) -> dừng ngay thành FAILED, không retry vô ích
            log.warn("[CHATBOT_ACTION] Job id={} dừng do lỗi nghiệp vụ: {}", jobId, bizEx.getMessage());
            job.setStatus("FAILED");
            job.setErrorMessage(bizEx.getMessage());
            job = jobRepository.save(job);
            broadcastActionUpdate(job, "ACTION_FAILED");
            if (eventPublisher != null) {
                eventPublisher.publishEvent(new ChatbotActionCompletedEvent(job, false, null, bizEx.getMessage()));
            }
        } catch (Exception e) {
            log.error("[CHATBOT_ACTION] Lỗi hệ thống khi thực thi Job id={}: {}", jobId, e.getMessage(), e);
            int newRetry = job.getRetryCount() + 1;
            job.setRetryCount(newRetry);
            job.setErrorMessage(e.getMessage() != null ? e.getMessage() : "Lỗi hệ thống tạm thời khi xử lý tác vụ.");

            if (newRetry < job.getMaxRetries()) {
                job.setStatus("RETRY_PENDING");
                job.setNextRetryAt(new Timestamp(System.currentTimeMillis() + (long) Math.pow(2, newRetry) * 60 * 1000));
                log.info("[CHATBOT_ACTION] Đặt lịch retry lần {} cho Job id={}", newRetry, jobId);
            } else {
                job.setStatus("FAILED");
                log.error("[CHATBOT_ACTION] Job id={} thất bại hoàn toàn sau {} lần thử!", jobId, newRetry);
            }
            job = jobRepository.save(job);
            broadcastActionUpdate(job, "ACTION_FAILED");
        }
    }

    private Long executeActionPayload(ChatbotActionJob job) throws Exception {
        Long resultRequestId = null;
        ActionContract contract = actionRegistry != null
                ? actionRegistry.getContractByName(job.getActionType()).orElse(null)
                : null;
        if (contract instanceof ActionExecutionPort execPort) {
            User actor = userRepository.findById(job.getUserId())
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy người dùng ID: " + job.getUserId()));
            Map<String, Object> map = objectMapper.readValue(job.getPayload(), new TypeReference<Map<String, Object>>() {});
            Long execId = execPort.execute(actor, map);
            if (execId != null && employeeRequestRepository.existsById(execId)) {
                resultRequestId = execId;
            }
        } else if ("CREATE_LEAVE_REQUEST".equalsIgnoreCase(job.getActionType())) {
            resultRequestId = executeCreateLeaveRequest(job);
        } else {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Tác vụ chưa hỗ trợ thực thi tự động: " + job.getActionType());
        }
        return resultRequestId;
    }

    @FunctionalInterface
    private interface CheckedSupplier<T> {
        T get() throws Exception;
    }

    private <T> T runInNewTransaction(CheckedSupplier<T> supplier) throws Exception {
        if (transactionManager == null) {
            return supplier.get();
        }
        TransactionTemplate tpl = new TransactionTemplate(transactionManager);
        tpl.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        final Exception[] captured = new Exception[1];
        T result = tpl.execute(status -> {
            try {
                return supplier.get();
            } catch (RuntimeException re) {
                throw re;
            } catch (Exception ex) {
                captured[0] = ex;
                status.setRollbackOnly();
                return null;
            }
        });
        if (captured[0] != null) {
            throw captured[0];
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Long executeCreateLeaveRequest(ChatbotActionJob job) throws Exception {
        User user = userRepository.findById(job.getUserId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng ID: " + job.getUserId()));

        Map<String, Object> map = objectMapper.readValue(job.getPayload(), new TypeReference<Map<String, Object>>() {});
        String reason = map.get("reason") != null ? String.valueOf(map.get("reason")).trim() : "";
        if (reason.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Vui lòng cung cấp lý do xin nghỉ.");
        }
        boolean defaultAcceptUnpaid = Boolean.TRUE.equals(map.get("acceptUnpaidExcess"));

        java.util.List<Map<String, Object>> segments = new java.util.ArrayList<>();
        Object rawSegments = map.get("effectiveSegments");
        if (rawSegments instanceof java.util.List<?> list && !list.isEmpty()) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> segMap) {
                    segments.add((Map<String, Object>) segMap);
                }
            }
        }
        if (segments.isEmpty()) {
            Map<String, Object> single = new java.util.LinkedHashMap<>();
            single.put("startDate", map.get("startDate"));
            single.put("endDate", map.get("endDate"));
            single.put("acceptUnpaidExcess", defaultAcceptUnpaid);
            segments.add(single);
        }

        java.util.List<Long> createdIds = new java.util.ArrayList<>();
        for (Map<String, Object> seg : segments) {
            String startDateStr = seg.get("startDate") != null ? String.valueOf(seg.get("startDate")) : null;
            String endDateStr = seg.get("endDate") != null ? String.valueOf(seg.get("endDate")) : startDateStr;
            boolean segAcceptUnpaid = Boolean.TRUE.equals(seg.get("acceptUnpaidExcess")) || defaultAcceptUnpaid;

            LocalDate start = (startDateStr != null && !startDateStr.isBlank()) ? LocalDate.parse(startDateStr) : LocalDate.now();
            LocalDate end = (endDateStr != null && !endDateStr.isBlank()) ? LocalDate.parse(endDateStr) : start;
            if (end.isBefore(start)) {
                LocalDate tmp = start;
                start = end;
                end = tmp;
            }

            if (timesheetRequestGateService != null) {
                timesheetRequestGateService.assertOpenForRequest(start, end, user.getDepartmentId());
            }

            // Chốt chặn cứng lớp 2: chống trùng đơn hiện có
            long overlap = employeeRequestRepository.countOverlappingRequests(
                    user.getId(),
                    java.util.List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME),
                    Date.valueOf(start), Date.valueOf(end));
            if (overlap > 0) {
                throw new AppException(ErrorCode.LEAVE_DATE_OVERLAPPING,
                        "Đã có đơn nghỉ phép trùng khoảng ngày " + start + " -> " + end);
            }

            // Thống nhất 1 loại đơn xin nghỉ duy nhất (NGHI_PHEP): ưu tiên trừ phép năm, phần vượt quỹ tính không lương
            EmployeeRequestPayload.LeavePayload leavePayload = new EmployeeRequestPayload.LeavePayload(
                    LeavePayPolicy.NGHI_PHEP.value(),
                    LeavePayPolicy.NGHI_PHEP.value(),
                    segAcceptUnpaid,
                    false,
                    false,
                    null,
                    null,
                    null,
                    null,
                    java.util.List.of()
            );

            EmployeeRequest leave = EmployeeRequest.builder()
                    .user(user)
                    .requestType(EmployeeRequestType.LEAVE)
                    .startDate(Date.valueOf(start))
                    .endDate(Date.valueOf(end))
                    .reason(reason)
                    .isPostPayroll(false)
                    .payloadJson(EmployeeRequestPayload.toJson(leavePayload))
                    .status(ApprovalStatus.PENDING)
                    .build();

            // Chốt chặn cứng lớp 2: phân bổ từng ngày qua AnnualLeaveService.allocate (tự loại ngày lễ & bảo vệ quỹ phép năm)
            if (annualLeaveService != null) {
                annualLeaveService.allocate(leave);
            }

            EmployeeRequest saved = employeeRequestRepository.save(leave);
            createdIds.add(saved.getId());
        }
        log.info("[CHATBOT_ACTION] Đã tạo {} đơn nghỉ phép cho user={} (ids={})", createdIds.size(), user.getId(), createdIds);
        return createdIds.isEmpty() ? null : createdIds.get(0);
    }

    private void broadcastActionUpdate(ChatbotActionJob job, String event) {
        if (messagingTemplate != null && job != null) {
            try {
                String actionTitle = resolveActionTitle(job.getActionType());
                Map<String, Object> msg = new java.util.LinkedHashMap<>();
                msg.put("event", event);
                msg.put("jobId", job.getId());
                msg.put("trackingId", job.getTrackingId() != null ? job.getTrackingId() : "");
                msg.put("status", job.getStatus());
                msg.put("actionType", job.getActionType());
                msg.put("actionTitle", actionTitle);
                if (job.getErrorMessage() != null && !job.getErrorMessage().isBlank()) {
                    msg.put("errorMessage", job.getErrorMessage());
                }
                messagingTemplate.convertAndSend("/topic/actions/" + job.getUserId(), msg);
            } catch (Exception e) {
                log.warn("Không thể gửi WebSocket event {}: {}", event, e.getMessage());
            }
        }
    }

    private String resolveActionTitle(String actionType) {
        if (actionType == null) return "Yêu cầu";
        if (actionRegistry != null) {
            var c = actionRegistry.getContractByName(actionType);
            if (c.isPresent() && c.get().getTitle() != null) {
                return c.get().getTitle();
            }
        }
        try {
            return ActionType.valueOf(actionType.trim().toUpperCase()).getTitle();
        } catch (Exception ignored) {
            return "Yêu cầu";
        }
    }
}
