package com.attendance.module.attendance.verification;

import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.FaceVerificationJobStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * Mắt xích #7: Đẩy kết quả xác thực khuôn mặt cuối cùng qua 1 kênh WebSocket STOMP duy nhất.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VerificationNotifier {

    @Autowired(required = false)
    private SimpMessagingTemplate messagingTemplate;

    public void notifyUser(FaceVerificationJob job, Integer workedMinutes) {
        if (job == null || job.getUserId() == null) {
            return;
        }
        VerificationDtos.VerificationJobStatusDto dto = toStatusDto(job, workedMinutes);
        if (messagingTemplate != null) {
            try {
                messagingTemplate.convertAndSend("/topic/attendance-verification/" + job.getUserId(), dto);
            } catch (Exception e) {
                log.warn("Failed to push WebSocket notification for job={}: {}", job.getJobUuid(), e.getMessage());
            }
        }
    }

    public VerificationDtos.VerificationJobStatusDto toStatusDto(FaceVerificationJob job, Integer workedMinutes) {
        return new VerificationDtos.VerificationJobStatusDto(
                job.getJobUuid(),
                job.getStatus() != null ? job.getStatus().name() : null,
                job.getEventType() != null ? job.getEventType().name() : null,
                job.getVerifyResultCode(),
                buildUserMessage(job, workedMinutes),
                job.getCapturedAt(),
                job.getAttendanceId(),
                job.getAttendanceLogId(),
                null,
                null,
                workedMinutes
        );
    }

    private String buildUserMessage(FaceVerificationJob job, Integer workedMinutes) {
        if (job.getStatus() == FaceVerificationJobStatus.APPLIED
                || job.getStatus() == FaceVerificationJobStatus.MANUALLY_OVERRIDDEN) {
            if (job.getEventType() == AttendanceLogEventType.CHECK_OUT && workedMinutes != null) {
                return String.format("Check-out thành công! Tổng thời gian: %d giờ %d phút.",
                        workedMinutes / 60, workedMinutes % 60);
            }
            return job.getEventType() == AttendanceLogEventType.CHECK_OUT
                    ? "Check-out thành công!"
                    : "Check-in thành công!";
        }
        if (job.getStatus() == FaceVerificationJobStatus.SPOOF_REJECTED) {
            return "Cảnh báo gian lận: Phát hiện ảnh giả mạo hoặc màn hình phát lại.";
        }
        if (job.getStatus() == FaceVerificationJobStatus.FAILED_SYSTEM) {
            return "Hệ thống AI đang bận. Dữ liệu chấm công của bạn đã được lưu lại để Quản trị viên xác nhận.";
        }
        if (job.getStatus() == FaceVerificationJobStatus.FAILED_VERIFY) {
            return switch (String.valueOf(job.getVerifyResultCode())) {
                case "OCCLUDED" -> "Khuôn mặt đang bị che khuất. Vui lòng tháo khẩu trang hoặc kính râm rồi thử lại.";
                case "NO_FACE" -> "Không nhận diện được khuôn mặt trong khung hình. Vui lòng giữ thẳng mặt trước camera.";
                case "MULTI_FACE" -> "Phát hiện nhiều hơn 1 khuôn mặt trong khung hình.";
                default -> "Khuôn mặt không khớp với hồ sơ nhân viên đã đăng ký.";
            };
        }
        return "Yêu cầu đang được xác thực khuôn mặt...";
    }
}
