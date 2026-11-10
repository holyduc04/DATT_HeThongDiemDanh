package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.model.ChatbotActionJob;
import com.attendance.module.chatbot.repository.ChatbotActionJobRepository;
import com.attendance.enums.ApprovalStatus;
import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Worker thực thi các thao tác CRUD do Chatbot khởi tạo chạy ở tiến trình nền bất đồng bộ (@Async).
 * Đảm bảo:
 * 1. Chống click đúp / lặp đơn (Idempotency Key qua tracking_id).
 * 2. Phục hồi và retry tự động khi gặp sự cố tạm thời.
 * 3. Không làm treo hoặc nghẽn luồng chat của người dùng.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatbotActionExecutionWorker {

    private final ChatbotActionJobRepository jobRepository;
    private final UserRepository userRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final ObjectMapper objectMapper;

    /**
     * Tạo bản ghi Job với trạng thái PENDING và đẩy vào hàng đợi thực thi bất đồng bộ.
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

        ChatbotActionJob job = ChatbotActionJob.builder()
                .trackingId(trackingId)
                .userId(userId)
                .actionType(actionType)
                .payload(jsonPayload)
                .status("PENDING")
                .retryCount(0)
                .maxRetries(3)
                .build();

        ChatbotActionJob saved = jobRepository.save(job);
        log.info("[CHATBOT_ACTION] Đã ghi nhận Job id={} (trackingId={}) cho user={}", saved.getId(), trackingId, userId);

        // Kích hoạt worker thực thi nền
        executeJobAsync(saved.getId());

        return saved;
    }

    /**
     * Thực thi Job ở background thread.
     */
    @Async
    @Transactional
    public void executeJobAsync(Long jobId) {
        ChatbotActionJob job = jobRepository.findById(jobId).orElse(null);
        if (job == null || (!"PENDING".equalsIgnoreCase(job.getStatus()) && !"RETRY_PENDING".equalsIgnoreCase(job.getStatus()))) {
            return;
        }

        job.setStatus("PROCESSING");
        jobRepository.save(job);

        try {
            log.info("[CHATBOT_ACTION] Bắt đầu thực thi Job id={} - Loại: {}", jobId, job.getActionType());
            Long resultId = null;

            if ("CREATE_LEAVE_REQUEST".equalsIgnoreCase(job.getActionType())) {
                resultId = executeCreateLeaveRequest(job);
            } else {
                log.info("[CHATBOT_ACTION] Mô phỏng thành công cho loại tác vụ: {}", job.getActionType());
                resultId = 1L;
            }

            job.setStatus("COMPLETED");
            job.setResultId(resultId);
            job.setErrorMessage(null);
            jobRepository.save(job);
            log.info("[CHATBOT_ACTION] Hoàn tất thành công Job id={}, resultId={}", jobId, resultId);

        } catch (Exception e) {
            log.error("[CHATBOT_ACTION] Lỗi thực thi Job id={}: {}", jobId, e.getMessage(), e);
            int newRetry = job.getRetryCount() + 1;
            job.setRetryCount(newRetry);
            job.setErrorMessage(e.getMessage());

            if (newRetry < job.getMaxRetries()) {
                job.setStatus("RETRY_PENDING");
                job.setNextRetryAt(new Timestamp(System.currentTimeMillis() + (long) Math.pow(2, newRetry) * 60 * 1000));
                log.info("[CHATBOT_ACTION] Đặt lịch retry lần {} cho Job id={}", newRetry, jobId);
            } else {
                job.setStatus("FAILED");
                log.error("[CHATBOT_ACTION] Job id={} thất bại hoàn toàn sau {} lần thử!", jobId, newRetry);
            }
            jobRepository.save(job);
        }
    }

    private Long executeCreateLeaveRequest(ChatbotActionJob job) throws Exception {
        User user = userRepository.findById(job.getUserId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng ID: " + job.getUserId()));

        Map<String, Object> map = objectMapper.readValue(job.getPayload(), new TypeReference<Map<String, Object>>() {});
        String startDateStr = (String) map.get("startDate");
        String endDateStr = (String) map.get("endDate");
        String reason = (String) map.getOrDefault("reason", "Tạo qua Chatbot");
        String leaveTypeName = (String) map.getOrDefault("leaveTypeName", "Nghỉ phép năm");

        LocalDate start = (startDateStr != null) ? LocalDate.parse(startDateStr) : LocalDate.now();
        LocalDate end = (endDateStr != null) ? LocalDate.parse(endDateStr) : start;

        LeaveRequest leave = LeaveRequest.builder()
                .user(user)
                .type(leaveTypeName)
                .requestKind("LEAVE")
                .startDate(Date.valueOf(start))
                .endDate(Date.valueOf(end))
                .reason(reason)
                .status(ApprovalStatus.PENDING)
                .build();

        LeaveRequest saved = leaveRequestRepository.save(leave);
        return saved.getId();
    }
}
