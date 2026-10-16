package com.attendance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Chỉ số lưu lượng và hiệu năng hệ thống (System Metrics & Observability)")
public class SystemMetricsResponseDTO {

    @Schema(description = "Tổng số yêu cầu nhận được trong ngày hôm nay", example = "12450")
    private Long totalRequestsToday;

    @Schema(description = "Tỷ lệ xử lý thành công tính theo phần trăm (%)", example = "99.8")
    private Double successRatePercent;

    @Schema(description = "Thời gian xử lý trung bình của hệ thống (ms)", example = "35.2")
    private Double averageLatencyMs;

    @Schema(description = "Mức độ sử dụng CPU hiện tại (%)", example = "12.5")
    private Double cpuUsagePercent;

    @Schema(description = "Mức độ sử dụng bộ nhớ JVM (%)", example = "45.0")
    private Double memoryUsagePercent;

    @Schema(description = "Tổng số doanh nghiệp (tenants) trong hệ thống", example = "15")
    private Long totalTenants;

    @Schema(description = "Tổng số người dùng đang hoạt động trong toàn hệ thống", example = "350")
    private Long totalActiveUsers;

    @Schema(description = "Tổng số lượt điểm danh check-in thành công trong ngày hôm nay", example = "280")
    private Long totalCheckInsToday;

    @Schema(description = "Thống kê số lượt điểm danh check-in 24 giờ (từ 0h đến 23h) trong ngày hôm nay")
    private Map<Integer, Long> hourlyAttendanceTraffic;

    @Schema(description = "Danh sách các điểm lưu lượng thời gian thực (rolling window 10-15 phút gần nhất)")
    private List<TrafficPointDTO> recentTrafficPerMinute;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "Điểm lưu lượng truy cập theo từng phút")
    public static class TrafficPointDTO {
        @Schema(description = "Thời gian phút dạng HH:mm", example = "10:30")
        private String minute;

        @Schema(description = "Số lượng yêu cầu ghi nhận trong phút này", example = "150")
        private Long requestCount;
    }
}
