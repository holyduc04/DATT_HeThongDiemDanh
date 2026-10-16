package com.attendance.service;

import com.attendance.dto.SystemHealthResponseDTO;
import com.attendance.dto.SystemMetricsResponseDTO;
import com.attendance.model.Attendance;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.TenantRepository;
import com.attendance.repository.UserRepository;
import com.zaxxer.hikari.HikariDataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class SystemMonitoringService {

    private final DataSource dataSource;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final AttendanceRepository attendanceRepository;
    private final SystemTrafficMetricsCollector metricsCollector;

    @Value("${attendance.ai.base-url:http://localhost:5000}")
    private String aiServiceUrl;

    /**
     * Thu thập trạng thái sức khỏe toàn diện của hệ thống (System Health)
     */
    public SystemHealthResponseDTO getSystemHealth() {
        // 1. Backend JVM Health
        Runtime runtime = Runtime.getRuntime();
        RuntimeMXBean runtimeMXBean = ManagementFactory.getRuntimeMXBean();
        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();

        long uptimeSeconds = runtimeMXBean.getUptime() / 1000;
        long heapMaxBytes = runtime.maxMemory();
        long heapUsedBytes = runtime.totalMemory() - runtime.freeMemory();
        int activeThreads = threadMXBean.getThreadCount();
        String javaVersion = System.getProperty("java.version");

        String backendStatus = "UP";
        if (heapMaxBytes > 0 && ((double) heapUsedBytes / heapMaxBytes) > 0.95) {
            backendStatus = "DEGRADED";
        }

        // 2. AI Face Service Health
        AiHealthResult aiHealth = checkAiServiceHealth(aiServiceUrl);

        // 3. Database Health
        DatabaseHealthResult dbHealth = checkDatabaseHealth();

        // 4. Storage Disk Health
        StorageHealthResult storageHealth = checkStorageHealth();

        return SystemHealthResponseDTO.builder()
                .backendStatus(backendStatus)
                .backendUptimeSeconds(uptimeSeconds)
                .jvmHeapUsedBytes(heapUsedBytes)
                .jvmHeapMaxBytes(heapMaxBytes)
                .activeThreads(activeThreads)
                .javaVersion(javaVersion)
                .aiServiceStatus(aiHealth.status())
                .aiServiceResponseTimeMs(aiHealth.responseTimeMs())
                .aiServiceUrl(aiServiceUrl)
                .databaseStatus(dbHealth.status())
                .databaseResponseTimeMs(dbHealth.responseTimeMs())
                .databaseActiveConnections(dbHealth.activeConnections())
                .storageStatus(storageHealth.status())
                .storageDiskFreeBytes(storageHealth.freeBytes())
                .storageDiskTotalBytes(storageHealth.totalBytes())
                .build();
    }

    /**
     * Thu thập các chỉ số lưu lượng, hiệu năng và hoạt động thời gian thực (System Metrics)
     */
    public SystemMetricsResponseDTO getSystemMetrics() {
        // 1. Lưu lượng HTTP & Latency từ Collector
        long totalRequestsToday = metricsCollector.getTotalRequestsToday();
        double successRatePercent = metricsCollector.getSuccessRatePercent();
        double averageLatencyMs = metricsCollector.getAverageLatencyMs();
        var recentTrafficPerMinute = metricsCollector.getRecentTrafficPerMinute(15);

        // 2. CPU và JVM Memory Usage
        double memoryUsagePercent = calculateMemoryUsagePercent();
        double cpuUsagePercent = calculateCpuUsagePercent();

        // 3. Nghiệp vụ: Tenants, Active Users, Check-in hôm nay
        long totalTenants = tenantRepository.count();
        long totalActiveUsers = userRepository.countActiveUsers();

        Date today = Date.valueOf(LocalDate.now());
        List<Attendance> todayRecords = attendanceRepository.findByDate(today);
        if (todayRecords == null) {
            todayRecords = Collections.emptyList();
        }

        long totalCheckInsToday = todayRecords.stream()
                .filter(a -> a.getCheckInTime() != null)
                .count();

        // 4. Phân bổ lưu lượng điểm danh theo 24 giờ trong ngày (0h - 23h)
        Map<Integer, Long> hourlyTraffic = new TreeMap<>();
        for (int h = 0; h < 24; h++) {
            hourlyTraffic.put(h, 0L);
        }
        for (Attendance record : todayRecords) {
            if (record.getCheckInTime() != null) {
                int hour = record.getCheckInTime().toLocalDateTime().getHour();
                hourlyTraffic.put(hour, hourlyTraffic.getOrDefault(hour, 0L) + 1L);
            }
        }

        return SystemMetricsResponseDTO.builder()
                .totalRequestsToday(totalRequestsToday)
                .successRatePercent(successRatePercent)
                .averageLatencyMs(averageLatencyMs)
                .cpuUsagePercent(cpuUsagePercent)
                .memoryUsagePercent(memoryUsagePercent)
                .totalTenants(totalTenants)
                .totalActiveUsers(totalActiveUsers)
                .totalCheckInsToday(totalCheckInsToday)
                .hourlyAttendanceTraffic(hourlyTraffic)
                .recentTrafficPerMinute(recentTrafficPerMinute)
                .build();
    }

    protected AiHealthResult checkAiServiceHealth(String targetUrl) {
        if (targetUrl == null || targetUrl.isBlank()) {
            return new AiHealthResult("DOWN", -1L);
        }

        String checkUrl = targetUrl.endsWith("/") ? targetUrl : targetUrl + "/";
        long startTime = System.currentTimeMillis();
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(2))
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(checkUrl))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();

            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            long latency = Math.max(1, System.currentTimeMillis() - startTime);

            int code = response.statusCode();
            if (code >= 200 && code < 400) {
                return new AiHealthResult("UP", latency);
            } else {
                return new AiHealthResult("DEGRADED", latency);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("AI Face Service health check bị gián đoạn: {}", e.getMessage());
            return new AiHealthResult("DOWN", -1L);
        } catch (Exception e) {
            log.warn("Không thể kết nối tới AI Face Service tại {}: {}", checkUrl, e.getMessage());
            long elapsed = System.currentTimeMillis() - startTime;
            return new AiHealthResult("DOWN", elapsed > 2000 ? 2000L : elapsed);
        }
    }

    protected DatabaseHealthResult checkDatabaseHealth() {
        long startTime = System.currentTimeMillis();
        int activeConnections = 0;
        try {
            if (dataSource instanceof HikariDataSource hikari && hikari.getHikariPoolMXBean() != null) {
                activeConnections = hikari.getHikariPoolMXBean().getActiveConnections();
            } else {
                activeConnections = 1;
            }

            try (Connection conn = dataSource.getConnection()) {
                boolean valid = conn.isValid(2);
                long latency = Math.max(1, System.currentTimeMillis() - startTime);
                if (valid) {
                    return new DatabaseHealthResult("UP", latency, Math.max(1, activeConnections));
                } else {
                    return new DatabaseHealthResult("DOWN", latency, activeConnections);
                }
            }
        } catch (Exception e) {
            log.error("Lỗi kết nối cơ sở dữ liệu khi kiểm tra health: {}", e.getMessage());
            long elapsed = Math.max(1, System.currentTimeMillis() - startTime);
            return new DatabaseHealthResult("DOWN", elapsed, 0);
        }
    }

    protected StorageHealthResult checkStorageHealth() {
        try {
            File root = new File(".");
            long free = root.getFreeSpace();
            long total = root.getTotalSpace();

            String status = "UP";
            if (total > 0 && ((double) free / total) < 0.05) {
                status = "DEGRADED";
            }
            return new StorageHealthResult(status, free, total);
        } catch (Exception e) {
            log.warn("Lỗi kiểm tra dung lượng ổ đĩa: {}", e.getMessage());
            return new StorageHealthResult("DEGRADED", 0L, 0L);
        }
    }

    private double calculateMemoryUsagePercent() {
        Runtime runtime = Runtime.getRuntime();
        long max = runtime.maxMemory();
        long used = runtime.totalMemory() - runtime.freeMemory();
        if (max <= 0) {
            return 0.0;
        }
        double percent = (double) used / max * 100.0;
        return Math.round(percent * 10.0) / 10.0;
    }

    private double calculateCpuUsagePercent() {
        try {
            OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
            if (osBean instanceof com.sun.management.OperatingSystemMXBean sunOsBean) {
                double load = sunOsBean.getCpuLoad();
                if (load < 0) {
                    load = sunOsBean.getProcessCpuLoad();
                }
                if (load >= 0) {
                    return Math.round(load * 1000.0) / 10.0;
                }
            }
        } catch (Throwable ignored) {
            // JVM không hỗ trợ com.sun.management
        }
        return 0.0;
    }

    public record AiHealthResult(String status, Long responseTimeMs) {}
    public record DatabaseHealthResult(String status, Long responseTimeMs, Integer activeConnections) {}
    public record StorageHealthResult(String status, Long freeBytes, Long totalBytes) {}
}
