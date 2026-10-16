package com.attendance.service;

import com.attendance.dto.SystemHealthResponseDTO;
import com.attendance.dto.SystemMetricsResponseDTO;
import com.attendance.model.Attendance;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.TenantRepository;
import com.attendance.repository.UserRepository;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class SystemMonitoringServiceTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private TenantRepository tenantRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AttendanceRepository attendanceRepository;

    @Spy
    private SystemTrafficMetricsCollector metricsCollector = new SystemTrafficMetricsCollector();

    @InjectMocks
    private SystemMonitoringService systemMonitoringService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(systemMonitoringService, "aiServiceUrl", "http://localhost:5000");
        metricsCollector.reset();
    }

    @Test
    @DisplayName("Kiểm tra System Health khi Database và Storage hoạt động bình thường")
    void testGetSystemHealth_Success() throws SQLException {
        Connection mockConnection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(mockConnection);
        when(mockConnection.isValid(anyInt())).thenReturn(true);

        SystemHealthResponseDTO health = systemMonitoringService.getSystemHealth();

        assertNotNull(health);
        assertNotNull(health.getBackendStatus());
        assertTrue(health.getBackendUptimeSeconds() >= 0);
        assertTrue(health.getJvmHeapUsedBytes() > 0);
        assertTrue(health.getJvmHeapMaxBytes() > 0);
        assertTrue(health.getActiveThreads() > 0);
        assertNotNull(health.getJavaVersion());

        assertEquals("UP", health.getDatabaseStatus());
        assertTrue(health.getDatabaseResponseTimeMs() >= 0);
        assertTrue(health.getDatabaseActiveConnections() >= 1);

        assertNotNull(health.getStorageStatus());
        assertTrue(health.getStorageDiskTotalBytes() > 0);
        assertNotNull(health.getAiServiceStatus());
    }

    @Test
    @DisplayName("Kiểm tra System Health khi kết nối Database gặp sự cố (DOWN)")
    void testGetSystemHealth_DatabaseDown() throws SQLException {
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));

        SystemHealthResponseDTO health = systemMonitoringService.getSystemHealth();

        assertNotNull(health);
        assertEquals("DOWN", health.getDatabaseStatus());
        assertEquals(0, health.getDatabaseActiveConnections());
    }

    @Test
    @DisplayName("Kiểm tra System Health với HikariDataSource đọc active pool connections")
    void testGetSystemHealth_HikariDataSourceActiveConnections() throws SQLException {
        HikariDataSource hikariDataSource = mock(HikariDataSource.class);
        HikariPoolMXBean poolMXBean = mock(HikariPoolMXBean.class);
        Connection mockConnection = mock(Connection.class);

        when(hikariDataSource.getHikariPoolMXBean()).thenReturn(poolMXBean);
        when(poolMXBean.getActiveConnections()).thenReturn(7);
        when(hikariDataSource.getConnection()).thenReturn(mockConnection);
        when(mockConnection.isValid(anyInt())).thenReturn(true);

        SystemMonitoringService customService = new SystemMonitoringService(
                hikariDataSource, tenantRepository, userRepository, attendanceRepository, metricsCollector
        );
        ReflectionTestUtils.setField(customService, "aiServiceUrl", "http://localhost:5000");

        SystemHealthResponseDTO health = customService.getSystemHealth();

        assertNotNull(health);
        assertEquals("UP", health.getDatabaseStatus());
        assertEquals(7, health.getDatabaseActiveConnections());
    }

    @Test
    @DisplayName("Kiểm tra System Metrics: lưu lượng, doanh nghiệp, người dùng và phân bổ điểm danh 24 giờ")
    void testGetSystemMetrics_Comprehensive() {
        // Giả lập traffic metrics
        metricsCollector.recordRequest(200, 20);
        metricsCollector.recordRequest(201, 30);
        metricsCollector.recordRequest(500, 100);

        when(tenantRepository.count()).thenReturn(12L);
        when(userRepository.countActiveUsers()).thenReturn(350L);

        // Giả lập danh sách điểm danh hôm nay với các mốc giờ 8h, 8h, 9h, 14h
        LocalDateTime baseTime = LocalDate.now().atTime(8, 15);
        Attendance att1 = Attendance.builder().id(1L).checkInTime(Timestamp.valueOf(baseTime)).build();
        Attendance att2 = Attendance.builder().id(2L).checkInTime(Timestamp.valueOf(baseTime.plusMinutes(20))).build(); // 8h
        Attendance att3 = Attendance.builder().id(3L).checkInTime(Timestamp.valueOf(baseTime.plusHours(1))).build(); // 9h
        Attendance att4 = Attendance.builder().id(4L).checkInTime(Timestamp.valueOf(baseTime.plusHours(6))).build(); // 14h
        Attendance att5 = Attendance.builder().id(5L).checkInTime(null).build(); // Chưa check-in

        when(attendanceRepository.findByDate(any(Date.class))).thenReturn(Arrays.asList(att1, att2, att3, att4, att5));

        SystemMetricsResponseDTO metrics = systemMonitoringService.getSystemMetrics();

        assertNotNull(metrics);
        assertEquals(3L, metrics.getTotalRequestsToday());
        assertEquals(66.7, metrics.getSuccessRatePercent());
        assertEquals(50.0, metrics.getAverageLatencyMs());

        assertEquals(12L, metrics.getTotalTenants());
        assertEquals(350L, metrics.getTotalActiveUsers());
        assertEquals(4L, metrics.getTotalCheckInsToday()); // Chỉ đếm các record có checkInTime != null

        // Kiểm tra phân bổ lưu lượng điểm danh theo 24 giờ
        assertNotNull(metrics.getHourlyAttendanceTraffic());
        assertEquals(24, metrics.getHourlyAttendanceTraffic().size());
        assertEquals(2L, metrics.getHourlyAttendanceTraffic().get(8)); // 2 check-in lúc 8h
        assertEquals(1L, metrics.getHourlyAttendanceTraffic().get(9)); // 1 check-in lúc 9h
        assertEquals(1L, metrics.getHourlyAttendanceTraffic().get(14)); // 1 check-in lúc 14h
        assertEquals(0L, metrics.getHourlyAttendanceTraffic().get(0)); // 0 lúc 0h
        assertEquals(0L, metrics.getHourlyAttendanceTraffic().get(23)); // 0 lúc 23h

        // Kiểm tra rolling window per minute
        assertNotNull(metrics.getRecentTrafficPerMinute());
        assertEquals(15, metrics.getRecentTrafficPerMinute().size());
    }

    @Test
    @DisplayName("Kiểm tra SystemTrafficMetricsCollector: Rolling Window, Success Rate và Latency")
    void testSystemTrafficMetricsCollector_Logic() {
        SystemTrafficMetricsCollector collector = new SystemTrafficMetricsCollector();
        collector.reset();

        assertEquals(0L, collector.getTotalRequestsToday());
        assertEquals(100.0, collector.getSuccessRatePercent());
        assertEquals(0.0, collector.getAverageLatencyMs());

        // 10 requests thành công (200), latency 10ms
        for (int i = 0; i < 10; i++) {
            collector.recordRequest(200, 10);
        }

        // 2 requests lỗi (400, 500), latency 30ms và 50ms
        collector.recordRequest(400, 30);
        collector.recordRequest(500, 50);

        assertEquals(12L, collector.getTotalRequestsToday());
        assertEquals(10L, collector.getSuccessRequestsToday());
        assertEquals(2L, collector.getErrorRequestsToday());

        // Success rate: 10/12 * 100 = 83.333% -> 83.3
        assertEquals(83.3, collector.getSuccessRatePercent());

        // Avg latency: (10*10 + 30 + 50) / 12 = 180 / 12 = 15.0 ms
        assertEquals(15.0, collector.getAverageLatencyMs());

        List<SystemMetricsResponseDTO.TrafficPointDTO> points = collector.getRecentTrafficPerMinute(15);
        assertEquals(15, points.size());
        long lastPointCount = points.get(points.size() - 1).getRequestCount();
        assertEquals(12L, lastPointCount);
    }
}
