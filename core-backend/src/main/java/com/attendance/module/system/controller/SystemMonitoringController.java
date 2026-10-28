package com.attendance.module.system.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.SystemHealthResponseDTO;
import com.attendance.module.system.dto.SystemMetricsResponseDTO;
import com.attendance.module.system.service.SystemMonitoringService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/monitoring")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
@Tag(name = "System Monitoring", description = "APIs giám sát sức khỏe, tài nguyên và lưu lượng hệ thống dành cho Quản trị viên")
public class SystemMonitoringController {

    private final SystemMonitoringService systemMonitoringService;

    @GetMapping("/health")
    @PreAuthorize("hasAuthority('system:config')")
    @Operation(summary = "Kiểm tra sức khỏe hệ thống (System Health Check)",
            description = "Trả về trạng thái hoạt động của Backend JVM, AI Face Service, Database và Ổ đĩa lưu trữ")
    public ResponseEntity<ApiResponse<SystemHealthResponseDTO>> getSystemHealth() {
        SystemHealthResponseDTO health = systemMonitoringService.getSystemHealth();
        return ResponseEntity.ok(ApiResponse.success(health));
    }

    @GetMapping("/metrics")
    @PreAuthorize("hasAuthority('system:config')")
    @Operation(summary = "Thu thập số liệu lưu lượng và hiệu năng hệ thống (System Metrics)",
            description = "Trả về chỉ số requests hôm nay, tỷ lệ thành công, độ trễ, CPU/Memory, nhân sự và lưu lượng điểm danh theo giờ và theo từng phút")
    public ResponseEntity<ApiResponse<SystemMetricsResponseDTO>> getSystemMetrics() {
        SystemMetricsResponseDTO metrics = systemMonitoringService.getSystemMetrics();
        return ResponseEntity.ok(ApiResponse.success(metrics));
    }
}
