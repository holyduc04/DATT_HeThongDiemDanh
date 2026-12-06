package com.attendance.module.attendance.verification;

import com.attendance.enums.FaceVerificationJobStatus;
import com.attendance.module.system.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/verification-jobs")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
@Tag(name = "Admin Face Verification Queue", description = "APIs quản lý hàng đợi xác thực khuôn mặt bất đồng bộ (Retry / Duyệt thủ công)")
public class AdminVerificationJobController {

    private final AdminVerificationReviewService reviewService;

    @GetMapping
    @Operation(summary = "Lấy danh sách các phiên xác thực khuôn mặt theo trạng thái")
    public ResponseEntity<ApiResponse<List<VerificationDtos.AdminVerificationJobDto>>> listJobs(
            @RequestParam(name = "status", required = false) String statusCsv,
            @RequestParam(name = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate workDate) {
        List<FaceVerificationJobStatus> statuses = null;
        if (statusCsv != null && !statusCsv.isBlank()) {
            statuses = Arrays.stream(statusCsv.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(FaceVerificationJobStatus::valueOf)
                    .toList();
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy hàng đợi xác thực khuôn mặt thành công",
                reviewService.listJobs(statuses, workDate)));
    }

    @PostMapping("/{jobUuid}/retry")
    @Operation(summary = "Đẩy lại phiên xác thực khuôn mặt vào hàng đợi AI")
    public ResponseEntity<ApiResponse<VerificationDtos.VerificationJobStatusDto>> retryJob(
            @PathVariable("jobUuid") String jobUuid) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã xếp lại hàng đợi xác thực khuôn mặt",
                reviewService.retryJob(jobUuid)));
    }

    @PostMapping("/{jobUuid}/manual-approve")
    @Operation(summary = "Duyệt thủ công ghi nhận chấm công theo giờ bấm nút ban đầu")
    public ResponseEntity<ApiResponse<VerificationDtos.VerificationJobStatusDto>> manualApprove(
            @PathVariable("jobUuid") String jobUuid,
            @RequestBody(required = false) VerificationDtos.AdminReviewRequest request) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(ApiResponse.success(
                "Đã duyệt thủ công bản ghi chấm công",
                reviewService.manualApprove(jobUuid, reason)));
    }

    @PostMapping("/{jobUuid}/manual-reject")
    @Operation(summary = "Xác nhận từ chối phiên xác thực khuôn mặt lỗi")
    public ResponseEntity<ApiResponse<VerificationDtos.VerificationJobStatusDto>> manualReject(
            @PathVariable("jobUuid") String jobUuid,
            @RequestBody(required = false) VerificationDtos.AdminReviewRequest request) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(ApiResponse.success(
                "Đã đánh dấu từ chối phiên xác thực",
                reviewService.manualReject(jobUuid, reason)));
    }
}
