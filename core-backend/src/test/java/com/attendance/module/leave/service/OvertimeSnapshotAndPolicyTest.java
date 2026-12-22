package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.schedule.model.Shift;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OvertimeSnapshotAndPolicyTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private CalendarExceptionRepository holidayRepository;

    @Mock
    private WorkingDayService workingDayService;

    @Mock
    private OvertimePolicyService policyService;

    private OvertimeSnapshotService overtimeSnapshotService;
    private OvertimePolicyService realPolicyService;

    private User employee;
    private Shift normalShift;

    @BeforeEach
    void setUp() {
        employee = User.builder().id(100L).fullName("Nguyễn Văn A").build();
        normalShift = Shift.builder().id(1L).shiftName("Ca Chiều Tối")
                .startTime(LocalTime.of(14, 0))
                .endTime(LocalTime.of(22, 0))
                .build();
        overtimeSnapshotService = new OvertimeSnapshotService(policyService, jdbcTemplate);
        realPolicyService = new OvertimePolicyService(jdbcTemplate, holidayRepository, workingDayService);
    }

    @Nested
    @DisplayName("1. Kiểm tra phân rã phân đoạn OT (Slicing) qua nửa đêm & khung DAY/NIGHT")
    class OvertimeSnapshotSlicingTests {

        @Test
        @DisplayName("OT qua nửa đêm (22:00 đến 02:00 sáng hôm sau): Tách thành 2 lát cắt NIGHT trên 2 ngày lịch")
        void testOvernightSlicingAcrossMidnight() {
            LocalDate workDate = LocalDate.of(2026, 11, 10);
            LocalDateTime startOt = LocalDateTime.of(2026, 11, 10, 22, 0);
            LocalDateTime endOt = LocalDateTime.of(2026, 11, 11, 2, 0); // 4 giờ = 240 phút

            Attendance attendance = Attendance.builder()
                    .id(501L)
                    .user(employee)
                    .shift(normalShift)
                    .date(Date.valueOf(workDate))
                    .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 10, 14, 0)))
                    .checkOutTime(Timestamp.valueOf(endOt))
                    .workedMinutes(720) // 12 tiếng = 720 phút
                    .overtimeMinutes(240)
                    .build();

            EmployeeRequest approvedOt = buildOtRequest(801L, workDate, 1L, startOt, endOt);

            when(policyService.resolve(any(User.class), eq(workDate), eq("NIGHT")))
                    .thenReturn(new OvertimePolicyService.Rate(1L, "WORKDAY", "NIGHT", BigDecimal.valueOf(2.0)));
            when(policyService.resolve(any(User.class), eq(workDate.plusDays(1)), eq("NIGHT")))
                    .thenReturn(new OvertimePolicyService.Rate(2L, "WORKDAY", "NIGHT", BigDecimal.valueOf(2.0)));

            List<OvertimeSnapshotService.Slice> slices = overtimeSnapshotService.capture(
                    LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                    List.of(attendance), List.of(approvedOt)
            );

            assertThat(slices).hasSize(2);

            OvertimeSnapshotService.Slice slice1 = slices.get(0);
            assertThat(slice1.workDate()).isEqualTo(workDate);
            assertThat(slice1.anchorDate()).isEqualTo(workDate);
            assertThat(slice1.startAt()).isEqualTo(startOt);
            assertThat(slice1.endAt()).isEqualTo(LocalDateTime.of(2026, 11, 11, 0, 0));
            assertThat(slice1.minutes()).isEqualTo(120);
            assertThat(slice1.timeBand()).isEqualTo("NIGHT");

            OvertimeSnapshotService.Slice slice2 = slices.get(1);
            assertThat(slice2.workDate()).isEqualTo(workDate.plusDays(1));
            assertThat(slice2.anchorDate()).isEqualTo(workDate);
            assertThat(slice2.startAt()).isEqualTo(LocalDateTime.of(2026, 11, 11, 0, 0));
            assertThat(slice2.endAt()).isEqualTo(endOt);
            assertThat(slice2.minutes()).isEqualTo(120);
            assertThat(slice2.timeBand()).isEqualTo("NIGHT");

            assertThat(slice1.minutes() + slice2.minutes()).isEqualTo(240);
        }

        @Test
        @DisplayName("OT chuyển giao giữa khung Ngày và Đêm (20:00 - 23:00): Tách thành DAY (20-22) và NIGHT (22-23)")
        void testDayAndNightBoundarySlicingSameDay() {
            LocalDate workDate = LocalDate.of(2026, 11, 15);
            LocalDateTime startOt = LocalDateTime.of(2026, 11, 15, 20, 0);
            LocalDateTime endOt = LocalDateTime.of(2026, 11, 15, 23, 0); // 3 tiếng = 180 phút

            Attendance attendance = Attendance.builder()
                    .id(502L)
                    .user(employee)
                    .shift(normalShift)
                    .date(Date.valueOf(workDate))
                    .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 15, 14, 0)))
                    .checkOutTime(Timestamp.valueOf(endOt))
                    .workedMinutes(540)
                    .overtimeMinutes(180)
                    .build();

            EmployeeRequest approvedOt = buildOtRequest(802L, workDate, 1L, startOt, endOt);

            when(policyService.resolve(any(User.class), eq(workDate), eq("DAY")))
                    .thenReturn(new OvertimePolicyService.Rate(10L, "WORKDAY", "DAY", BigDecimal.valueOf(1.5)));
            when(policyService.resolve(any(User.class), eq(workDate), eq("NIGHT")))
                    .thenReturn(new OvertimePolicyService.Rate(11L, "WORKDAY", "NIGHT", BigDecimal.valueOf(2.0)));

            List<OvertimeSnapshotService.Slice> slices = overtimeSnapshotService.capture(
                    LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                    List.of(attendance), List.of(approvedOt)
            );

            assertThat(slices).hasSize(2);

            OvertimeSnapshotService.Slice daySlice = slices.get(0);
            assertThat(daySlice.workDate()).isEqualTo(workDate);
            assertThat(daySlice.startAt()).isEqualTo(startOt);
            assertThat(daySlice.endAt()).isEqualTo(LocalDateTime.of(2026, 11, 15, 22, 0));
            assertThat(daySlice.minutes()).isEqualTo(120);
            assertThat(daySlice.timeBand()).isEqualTo("DAY");

            OvertimeSnapshotService.Slice nightSlice = slices.get(1);
            assertThat(nightSlice.workDate()).isEqualTo(workDate);
            assertThat(nightSlice.startAt()).isEqualTo(LocalDateTime.of(2026, 11, 15, 22, 0));
            assertThat(nightSlice.endAt()).isEqualTo(endOt);
            assertThat(nightSlice.minutes()).isEqualTo(60);
            assertThat(nightSlice.timeBand()).isEqualTo("NIGHT");
        }

        @Test
        @DisplayName("OT sáng sớm trước 06:00 (05:00 - 07:00): Tách thành NIGHT (05-06) và DAY (06-07)")
        void testEarlyMorningNightToDaySlicing() {
            LocalDate workDate = LocalDate.of(2026, 11, 16);
            LocalDateTime startOt = LocalDateTime.of(2026, 11, 16, 5, 0);
            LocalDateTime endOt = LocalDateTime.of(2026, 11, 16, 7, 0); // 2 tiếng = 120 phút

            Shift morningShift = Shift.builder().id(2L).shiftName("Ca Sáng")
                    .startTime(LocalTime.of(7, 0))
                    .endTime(LocalTime.of(15, 0))
                    .build();

            Attendance attendance = Attendance.builder()
                    .id(503L)
                    .user(employee)
                    .shift(morningShift)
                    .date(Date.valueOf(workDate))
                    .checkInTime(Timestamp.valueOf(startOt))
                    .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 16, 15, 0)))
                    .workedMinutes(600)
                    .overtimeMinutes(120)
                    .build();

            EmployeeRequest approvedOt = buildOtRequest(803L, workDate, 2L, startOt, endOt);

            when(policyService.resolve(any(User.class), eq(workDate), eq("NIGHT")))
                    .thenReturn(new OvertimePolicyService.Rate(21L, "WORKDAY", "NIGHT", BigDecimal.valueOf(2.0)));
            when(policyService.resolve(any(User.class), eq(workDate), eq("DAY")))
                    .thenReturn(new OvertimePolicyService.Rate(22L, "WORKDAY", "DAY", BigDecimal.valueOf(1.5)));

            List<OvertimeSnapshotService.Slice> slices = overtimeSnapshotService.capture(
                    LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                    List.of(attendance), List.of(approvedOt)
            );

            assertThat(slices).hasSize(2);
            assertThat(slices.get(0).timeBand()).isEqualTo("NIGHT");
            assertThat(slices.get(0).minutes()).isEqualTo(60);
            assertThat(slices.get(1).timeBand()).isEqualTo("DAY");
            assertThat(slices.get(1).minutes()).isEqualTo(60);
        }

        @Test
        @DisplayName("Bảo vệ Invariant: Từ chối nếu số phút OT trên bảng công không khớp số phút đơn duyệt")
        void testOvertimeMinutesMismatchThrowsException() {
            LocalDate workDate = LocalDate.of(2026, 11, 10);
            Attendance attendance = Attendance.builder()
                    .id(504L)
                    .user(employee)
                    .shift(normalShift)
                    .date(Date.valueOf(workDate))
                    .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 10, 14, 0)))
                    .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 10, 23, 0)))
                    .workedMinutes(540)
                    .overtimeMinutes(180) // 180 phút
                    .build();

            EmployeeRequest approvedOt = buildOtRequest(
                    804L, workDate, 1L,
                    LocalDateTime.of(2026, 11, 10, 22, 0),
                    LocalDateTime.of(2026, 11, 10, 23, 0)); // Chỉ có 60 phút

            when(policyService.resolve(any(), any(), any()))
                    .thenReturn(new OvertimePolicyService.Rate(1L, "WORKDAY", "NIGHT", BigDecimal.valueOf(2.0)));

            assertThatThrownBy(() -> overtimeSnapshotService.capture(
                    LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                    List.of(attendance), List.of(approvedOt)))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Phút OT chấm công không khớp đơn đã duyệt");
        }

        @Test
        @DisplayName("Bảo vệ Invariant: Từ chối nếu các đơn OT được duyệt bị chồng giờ nhau")
        void testOverlappingRequestsThrowsException() {
            LocalDate workDate = LocalDate.of(2026, 11, 10);
            Attendance attendance = Attendance.builder()
                    .id(505L)
                    .user(employee)
                    .shift(normalShift)
                    .date(Date.valueOf(workDate))
                    .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 10, 14, 0)))
                    .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 11, 10, 23, 0)))
                    .workedMinutes(540)
                    .overtimeMinutes(120)
                    .build();

            EmployeeRequest ot1 = buildOtRequest(
                    805L, workDate, 1L,
                    LocalDateTime.of(2026, 11, 10, 22, 0),
                    LocalDateTime.of(2026, 11, 10, 23, 0));

            EmployeeRequest ot2 = buildOtRequest(
                    806L, workDate, 1L,
                    LocalDateTime.of(2026, 11, 10, 22, 30), // Chồng 30 phút
                    LocalDateTime.of(2026, 11, 10, 23, 30));

            when(policyService.resolve(any(), any(), any()))
                    .thenReturn(new OvertimePolicyService.Rate(1L, "WORKDAY", "NIGHT", BigDecimal.valueOf(2.0)));

            assertThatThrownBy(() -> overtimeSnapshotService.capture(
                    LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                    List.of(attendance), List.of(ot1, ot2)))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Các đơn tăng ca đã duyệt bị chồng giờ");
        }

        @Test
        @DisplayName("Bảo vệ Invariant: Chặn chi 2 lần khi OT vắt qua tháng đã được ghi nhận trong kỳ công cũ")
        void testCrossMonthCarryGuard() {
            LocalDate anchorDate = LocalDate.of(2026, 10, 31); // Tháng trước
            LocalDateTime startOt = LocalDateTime.of(2026, 10, 31, 23, 0);
            LocalDateTime endOt = LocalDateTime.of(2026, 11, 1, 1, 0); // Vắt sang tháng 11: 120 phút

            Attendance attendance = Attendance.builder()
                    .id(506L)
                    .user(employee)
                    .shift(normalShift)
                    .date(Date.valueOf(anchorDate))
                    .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 10, 31, 14, 0)))
                    .checkOutTime(Timestamp.valueOf(endOt))
                    .workedMinutes(660)
                    .overtimeMinutes(120)
                    .build();

            EmployeeRequest approvedOt = buildOtRequest(807L, anchorDate, 1L, startOt, endOt);

            when(policyService.resolve(any(User.class), any(LocalDate.class), anyString()))
                    .thenReturn(new OvertimePolicyService.Rate(99L, "WORKDAY", "NIGHT", BigDecimal.valueOf(2.0)));

            // Bảng công cũ đã ghi nhận overtime_hours > 0 nhưng chưa có timesheet_overtime_segments
            when(jdbcTemplate.queryForObject(contains("timesheet_daily_lines"), eq(Integer.class), any(), any()))
                    .thenReturn(1);
            when(jdbcTemplate.queryForObject(contains("timesheet_overtime_segments"), eq(Integer.class), any(), any()))
                    .thenReturn(0);

            assertThatThrownBy(() -> overtimeSnapshotService.capture(
                    LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                    List.of(attendance), List.of(approvedOt)))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Tăng ca qua tháng đã được ghi toàn bộ vào bảng công cũ");
        }
    }

    private EmployeeRequest buildOtRequest(Long id, LocalDate anchorDate, Long shiftId,
                                           LocalDateTime startAt, LocalDateTime endAt) {
        EmployeeRequestPayload.LeavePayload payload = new EmployeeRequestPayload.LeavePayload(
                "OT", null, false, false, false, null,
                shiftId,
                EmployeeRequestPayload.formatLocalDateTime(startAt),
                EmployeeRequestPayload.formatLocalDateTime(endAt),
                List.of());
        return EmployeeRequest.builder()
                .id(id)
                .user(employee)
                .requestType(EmployeeRequestType.OVERTIME)
                .status(ApprovalStatus.APPROVED)
                .startDate(Date.valueOf(anchorDate))
                .endDate(Date.valueOf(endAt.toLocalDate()))
                .payloadJson(EmployeeRequestPayload.toJson(payload))
                .build();
    }

    @Nested
    @DisplayName("2. Kiểm tra chính sách tăng ca & phân định khung giờ (OvertimePolicyService)")
    class OvertimePolicyServiceTests {

        @Test
        @DisplayName("Kiểm tra xác định TimeBand: < 06:00 hoặc >= 22:00 là NIGHT, còn lại là DAY")
        void testTimeBandAt() {
            assertThat(realPolicyService.timeBandAt(LocalTime.of(0, 0))).isEqualTo("NIGHT");
            assertThat(realPolicyService.timeBandAt(LocalTime.of(5, 59))).isEqualTo("NIGHT");
            assertThat(realPolicyService.timeBandAt(LocalTime.of(6, 0))).isEqualTo("DAY");
            assertThat(realPolicyService.timeBandAt(LocalTime.of(12, 0))).isEqualTo("DAY");
            assertThat(realPolicyService.timeBandAt(LocalTime.of(21, 59))).isEqualTo("DAY");
            assertThat(realPolicyService.timeBandAt(LocalTime.of(22, 0))).isEqualTo("NIGHT");
            assertThat(realPolicyService.timeBandAt(LocalTime.of(23, 59))).isEqualTo("NIGHT");
        }

        @Test
        @DisplayName("Kiểm tra DayType: HOLIDAY ưu tiên số 1, sau đó đến WORKDAY / REST_DAY")
        void testDayTypeResolution() {
            LocalDate nationalHoliday = LocalDate.of(2026, 9, 2);
            CalendarException holiday = CalendarException.builder()
                    .title("Quốc Khánh")
                    .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                    .status(AccountStatus.ACTIVE)
                    .startDate(nationalHoliday)
                    .endDate(nationalHoliday)
                    .isRecurringYearly(true)
                    .build();

            when(holidayRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY))
                    .thenReturn(List.of(holiday));
            assertThat(realPolicyService.dayType(nationalHoliday)).isEqualTo("HOLIDAY");

            LocalDate ordinaryDay = LocalDate.of(2026, 11, 10);
            when(workingDayService.isWorkingDay(ordinaryDay)).thenReturn(true);
            assertThat(realPolicyService.dayType(ordinaryDay)).isEqualTo("WORKDAY");

            LocalDate weekendDay = LocalDate.of(2026, 11, 15);
            when(workingDayService.isWorkingDay(weekendDay)).thenReturn(false);
            assertThat(realPolicyService.dayType(weekendDay)).isEqualTo("REST_DAY");
        }

        @Test
        @DisplayName("requireRates duyệt qua toàn bộ các lát cắt DAY và NIGHT bắt buộc phải có chính sách hiệu lực")
        @SuppressWarnings("unchecked")
        void testRequireRatesAcrossDayAndNightBands() {
            LocalDateTime startAt = LocalDateTime.of(2026, 11, 10, 20, 0);
            LocalDateTime endAt = LocalDateTime.of(2026, 11, 10, 23, 0); // Vắt qua 22:00 (có cả DAY và NIGHT)

            when(holidayRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(Collections.emptyList());
            when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);

            // Giả lập trả về chính sách hợp lệ cho cả DAY và NIGHT
            when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(), any(), any(), any()))
                    .thenReturn(List.of(new OvertimePolicyService.Rate(1L, "WORKDAY", "DAY", BigDecimal.valueOf(1.5))))
                    .thenReturn(List.of(new OvertimePolicyService.Rate(2L, "WORKDAY", "NIGHT", BigDecimal.valueOf(2.0))));

            // Không ném exception nghĩa là đạt
            realPolicyService.requireRates(startAt, endAt);
        }

        @Test
        @DisplayName("requireRates ném lỗi khi thiếu chính sách NIGHT trong khoảng thời gian có làm đêm")
        @SuppressWarnings("unchecked")
        void testRequireRatesMissingNightRateThrowsException() {
            LocalDateTime startAt = LocalDateTime.of(2026, 11, 10, 21, 0);
            LocalDateTime endAt = LocalDateTime.of(2026, 11, 10, 23, 0); // Có cả 21-22 (DAY) và 22-23 (NIGHT)

            when(holidayRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(Collections.emptyList());
            when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);

            // Lần 1 (DAY): Có chính sách; Lần 2 (NIGHT): Rỗng (thiếu chính sách)
            when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(), any(), any(), any()))
                    .thenReturn(List.of(new OvertimePolicyService.Rate(1L, "WORKDAY", "DAY", BigDecimal.valueOf(1.5))))
                    .thenReturn(Collections.emptyList());

            assertThatThrownBy(() -> realPolicyService.requireRates(startAt, endAt))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Thiếu hoặc trùng chính sách tăng ca có hiệu lực");
        }

        @Test
        @DisplayName("syncPolicyRates chấp nhận HOLIDAY >= 3.00 theo Quy chế và chèn trực tiếp đúng hệ số được cấu hình")
        @SuppressWarnings("unchecked")
        void testSyncPolicyRatesUsesExplicitRatesAndPreservesHistory() {
            LocalDate today = LocalDate.now();
            when(jdbcTemplate.query(contains("FROM compensation_policy_locks"), any(RowMapper.class)))
                    .thenReturn(List.of(1L));
            when(jdbcTemplate.query(contains("FROM overtime_rate_policies"), any(RowMapper.class), any(), any()))
                    .thenReturn(List.of(
                            new OvertimePolicyService.ExistingRate(
                                    1L, new BigDecimal("1.50"),
                                    today.minusDays(60), today.minusDays(1), null)));
            when(jdbcTemplate.queryForList(contains("FROM overtime_rate_policies WHERE source_policy_id"), eq(1L)))
                    .thenReturn(Collections.emptyList());

            int changed = realPolicyService.syncPolicyRates(1L, List.of(
                    new OvertimePolicyService.RateSyncItem(
                            "HOLIDAY", "DAY", new BigDecimal("3.00"),
                            today.minusDays(90), null, "Đồng bộ từ Quy chế #1")
            ), 100L);

            assertThat(changed).isEqualTo(1);
            org.mockito.Mockito.verify(jdbcTemplate).update(
                    contains("INSERT INTO overtime_rate_policies"),
                    eq("HOLIDAY"), eq("DAY"), eq(new BigDecimal("3.00")),
                    eq(today), org.mockito.ArgumentMatchers.isNull(),
                    eq("Đồng bộ từ Quy chế #1"), eq(100L), eq(1L));
        }

        @Test
        @DisplayName("syncPolicyRates từ chối hệ số thấp hơn mức sàn tối thiểu (HOLIDAY < 3.00)")
        void testSyncPolicyRatesRejectsBelowFloor() {
            assertThatThrownBy(() -> realPolicyService.syncPolicyRates(1L, List.of(
                    new OvertimePolicyService.RateSyncItem(
                            "HOLIDAY", "DAY", new BigDecimal("2.50"),
                            LocalDate.now(), null, "Sai mức sàn")
            ), 100L))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("thấp hơn mức tối thiểu");
        }
    }
}
