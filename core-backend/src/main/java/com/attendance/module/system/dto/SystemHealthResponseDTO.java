package com.attendance.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Thông tin tình trạng sức khỏe của toàn bộ hệ thống (System Health)")
public class SystemHealthResponseDTO {

    @Schema(description = "Trạng thái Backend core (UP, DEGRADED, DOWN)", example = "UP")
    private String backendStatus;

    @Schema(description = "Thời gian hoạt động liên tục của backend tính bằng giây (Uptime)", example = "86400")
    private Long backendUptimeSeconds;

    @Schema(description = "Bộ nhớ JVM Heap đang sử dụng (Bytes)", example = "104857600")
    private Long jvmHeapUsedBytes;

    @Schema(description = "Bộ nhớ JVM Heap tối đa được cấp phát (Bytes)", example = "536870912")
    private Long jvmHeapMaxBytes;

    @Schema(description = "Số luồng đang hoạt động (Active Threads)", example = "42")
    private Integer activeThreads;

    @Schema(description = "Phiên bản Java môi trường thực thi", example = "21.0.2")
    private String javaVersion;

    @Schema(description = "Trạng thái AI Face Service (UP, DEGRADED, DOWN)", example = "UP")
    private String aiServiceStatus;

    @Schema(description = "Thời gian phản hồi của AI Face Service (ms)", example = "45")
    private Long aiServiceResponseTimeMs;

    @Schema(description = "URL endpoint của AI Face Service", example = "http://localhost:5000")
    private String aiServiceUrl;

    @Schema(description = "Trạng thái kết nối cơ sở dữ liệu Database (UP, DOWN)", example = "UP")
    private String databaseStatus;

    @Schema(description = "Thời gian phản hồi truy vấn kiểm tra Database (ms)", example = "5")
    private Long databaseResponseTimeMs;

    @Schema(description = "Số kết nối database đang hoạt động (Active Connections)", example = "3")
    private Integer databaseActiveConnections;

    @Schema(description = "Trạng thái ổ đĩa lưu trữ (UP, DEGRADED)", example = "UP")
    private String storageStatus;

    @Schema(description = "Dung lượng trống của ổ đĩa lưu trữ (Bytes)", example = "50000000000")
    private Long storageDiskFreeBytes;

    @Schema(description = "Tổng dung lượng của phân vùng ổ đĩa lưu trữ (Bytes)", example = "100000000000")
    private Long storageDiskTotalBytes;
}
