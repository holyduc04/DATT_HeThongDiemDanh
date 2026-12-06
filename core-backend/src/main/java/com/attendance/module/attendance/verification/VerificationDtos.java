package com.attendance.module.attendance.verification;

import java.time.LocalDateTime;
import java.util.List;

/** DTOs & queue message contracts for async face verification pipeline. */
public final class VerificationDtos {

    private VerificationDtos() {}

    public record VerificationJobStatusDto(
            String jobUuid,
            String status,
            String eventType,
            String verifyResultCode,
            String message,
            LocalDateTime capturedAt,
            Long attendanceId,
            Long attendanceLogId,
            Double distance,
            Double minRfProba,
            Integer workedMinutes
    ) {}

    public record VerificationResultPayload(
            String messageId,
            String requestMessageId,
            String jobUuid,
            String workerId,
            String resultCode,
            String bestFrameKey,
            Double minRfProba,
            Double distance,
            Double tolerance,
            String embedderType,
            Boolean earlyBreak,
            String earlyBreakReason,
            Long processedMs,
            String errorMessage
    ) {}

    public record AdminVerificationMessageDto(
            String messageId,
            String direction,
            String queueName,
            String deliveryStatus,
            Integer attemptNo,
            String errorDetail,
            LocalDateTime createdAt,
            LocalDateTime processedAt
    ) {}

    public record AdminVerificationJobDto(
            String jobUuid,
            Long userId,
            String employeeName,
            String employeeEmail,
            Long shiftId,
            String shiftName,
            String workDate,
            String eventType,
            String status,
            String verifyResultCode,
            String errorMessage,
            LocalDateTime capturedAt,
            Double latitude,
            Double longitude,
            Integer retryCount,
            Integer publishAttempts,
            Long attendanceId,
            Long attendanceLogId,
            String bestFrameUrl,
            List<String> frameUrls,
            String resultPayloadJson,
            String reviewAction,
            String reviewReason,
            LocalDateTime reviewedAt,
            List<AdminVerificationMessageDto> messages
    ) {}

    public record AdminReviewRequest(String reason) {}
}
