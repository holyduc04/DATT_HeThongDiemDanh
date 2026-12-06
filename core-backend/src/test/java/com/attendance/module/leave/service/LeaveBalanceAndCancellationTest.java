package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.leave.model.AnnualLeavePeriod;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.repository.AnnualLeavePeriodRepository;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LeaveBalanceAndCancellationTest {

    @Mock
    private AnnualLeavePeriodRepository periodRepository;

    @Mock
    private EmploymentProfileRepository employmentProfileRepository;

    @Mock
    private LeaveRequestDayRepository dayRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private WorkingDayService workingDayService;

    @Mock
    private UserShiftScheduleRepository scheduleRepository;

    @Mock
    private CalendarExceptionRepository holidayRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private AttendanceRepository attendanceRepository;

    private AnnualLeaveService annualLeaveService;
    private LeaveAttendanceEffectService effectService;

    private User employee;

    @BeforeEach
    void setUp() {
        employee = User.builder().id(100L).fullName("Nguyễn Văn A").build();
        EmploymentProfile profile = EmploymentProfile.builder()
                .userId(100L)
                .annualLeaveServiceStartDate(LocalDate.of(2020, 1, 1))
                .annualLeaveCategory("NORMAL")
                .annualLeaveVerifiedAt(LocalDateTime.now())
                .build();
        lenient().when(employmentProfileRepository.findByUserId(100L)).thenReturn(Optional.of(profile));

        annualLeaveService = new AnnualLeaveService(
                periodRepository, employmentProfileRepository, dayRepository,
                userRepository, workingDayService, scheduleRepository, holidayRepository
        );
        effectService = new LeaveAttendanceEffectService(jdbcTemplate, attendanceRepository);
    }

    @Nested
    @DisplayName("1. IL-057: Quản lý Quỹ phép & Phân tách đơn vượt số dư (AnnualLeaveService)")
    class LeaveBalanceAllocationTests {

        @Test
        @DisplayName("Đơn nghỉ trong hạn mức quỹ: Toàn bộ ngày được cấp PAID_ANNUAL")
        void testAllocateWithinAvailableBalance() {
            LocalDate start = LocalDate.of(2026, 6, 1);
            LocalDate end = LocalDate.of(2026, 6, 3); // 3 ngày

            EmployeeRequest request = EmployeeRequest.builder()
                    .id(1L)
                    .user(employee)
                    .requestType(EmployeeRequestType.LEAVE)
                    .startDate(Date.valueOf(start))
                    .endDate(Date.valueOf(end))
                    .payloadJson(EmployeeRequestPayload.toJson(new EmployeeRequestPayload.LeavePayload(
                            null, LeavePayPolicy.NGHI_PHEP.value(), false, false, false,
                            null, null, null, null, List.of())))
                    .days(new ArrayList<>())
                    .build();

            AnnualLeavePeriod period = new AnnualLeavePeriod();
            period.setUserId(100L);
            period.setLeaveYear(2026);
            period.setGrantedDays(12);
            period.setEntitlementCategory("NORMAL");
            period.setEntitlementServiceStartDate(LocalDate.of(2020, 1, 1));
            period.setEntitlementCertifiedAt(LocalDateTime.now());

            when(scheduleRepository.findByUserIdAndScheduleDateBetween(anyLong(), any(), any()))
                    .thenReturn(Collections.emptyList());
            when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
            when(holidayRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(Collections.emptyList());
            when(periodRepository.findByUserIdAndLeaveYear(100L, 2026)).thenReturn(Optional.of(period));
            when(dayRepository.countReservedAnnualDays(eq(100L), eq(2026), any())).thenReturn(0L);

            annualLeaveService.allocate(request);

            assertThat(request.getDays()).hasSize(3);
            assertThat(request.getDays()).allMatch(d -> "PAID_ANNUAL".equals(d.getPayType()));
        }

        @Test
        @DisplayName("Đơn nghỉ vượt số dư CÓ đồng ý (acceptUnpaidExcess = true): Tách phần có lương và phần không lương")
        void testAllocateExceedingBalanceWithConsent() {
            LocalDate start = LocalDate.of(2026, 6, 1);
            LocalDate end = LocalDate.of(2026, 6, 4); // 4 ngày làm việc

            EmployeeRequest request = EmployeeRequest.builder()
                    .id(2L)
                    .user(employee)
                    .requestType(EmployeeRequestType.LEAVE)
                    .startDate(Date.valueOf(start))
                    .endDate(Date.valueOf(end))
                    .payloadJson(EmployeeRequestPayload.toJson(new EmployeeRequestPayload.LeavePayload(
                            null, LeavePayPolicy.NGHI_PHEP.value(), true, false, false,
                            null, null, null, null, List.of()))) // Người lao động đồng ý phần vượt
                    .days(new ArrayList<>())
                    .build();

            AnnualLeavePeriod period = new AnnualLeavePeriod();
            period.setUserId(100L);
            period.setLeaveYear(2026);
            period.setGrantedDays(2); // Chỉ còn 2 ngày khả dụng
            period.setEntitlementCategory("NORMAL");
            period.setEntitlementServiceStartDate(LocalDate.of(2020, 1, 1));
            period.setEntitlementCertifiedAt(LocalDateTime.now());

            when(scheduleRepository.findByUserIdAndScheduleDateBetween(anyLong(), any(), any()))
                    .thenReturn(Collections.emptyList());
            when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
            when(holidayRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(Collections.emptyList());
            when(periodRepository.findByUserIdAndLeaveYear(100L, 2026)).thenReturn(Optional.of(period));
            when(dayRepository.countReservedAnnualDays(eq(100L), eq(2026), any())).thenReturn(0L);

            annualLeaveService.allocate(request);

            assertThat(request.getDays()).hasSize(4);
            // 2 ngày đầu là PAID_ANNUAL, 2 ngày sau là UNPAID
            assertThat(request.getDays().get(0).getPayType()).isEqualTo("PAID_ANNUAL");
            assertThat(request.getDays().get(1).getPayType()).isEqualTo("PAID_ANNUAL");
            assertThat(request.getDays().get(2).getPayType()).isEqualTo("UNPAID");
            assertThat(request.getDays().get(3).getPayType()).isEqualTo("UNPAID");
        }

        @Test
        @DisplayName("Đơn nghỉ vượt số dư KHÔNG đồng ý: Ném INSUFFICIENT_LEAVE_BALANCE yêu cầu xác nhận")
        void testAllocateExceedingBalanceWithoutConsentThrowsException() {
            LocalDate start = LocalDate.of(2026, 6, 1);
            LocalDate end = LocalDate.of(2026, 6, 3); // 3 ngày

            EmployeeRequest request = EmployeeRequest.builder()
                    .id(3L)
                    .user(employee)
                    .requestType(EmployeeRequestType.LEAVE)
                    .startDate(Date.valueOf(start))
                    .endDate(Date.valueOf(end))
                    .payloadJson(EmployeeRequestPayload.toJson(new EmployeeRequestPayload.LeavePayload(
                            null, LeavePayPolicy.NGHI_PHEP.value(), false, false, false,
                            null, null, null, null, List.of()))) // Chưa đồng ý
                    .days(new ArrayList<>())
                    .build();

            AnnualLeavePeriod period = new AnnualLeavePeriod();
            period.setUserId(100L);
            period.setLeaveYear(2026);
            period.setGrantedDays(1); // Chỉ có 1 ngày
            period.setEntitlementCategory("NORMAL");
            period.setEntitlementServiceStartDate(LocalDate.of(2020, 1, 1));
            period.setEntitlementCertifiedAt(LocalDateTime.now());

            when(scheduleRepository.findByUserIdAndScheduleDateBetween(anyLong(), any(), any()))
                    .thenReturn(Collections.emptyList());
            when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
            when(holidayRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(Collections.emptyList());
            when(periodRepository.findByUserIdAndLeaveYear(100L, 2026)).thenReturn(Optional.of(period));
            when(dayRepository.countReservedAnnualDays(eq(100L), eq(2026), any())).thenReturn(0L);

            assertThatThrownBy(() -> annualLeaveService.allocate(request))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Không đủ phép năm; cần xác nhận phần nghỉ không hưởng lương");
        }

        @Test
        @DisplayName("Chính sách nghỉ không lương (NGHI_KHONG_LUONG): Toàn bộ ngày phân bổ UNPAID")
        void testAllocateUnpaidLeavePolicy() {
            LocalDate start = LocalDate.of(2026, 6, 1);
            LocalDate end = LocalDate.of(2026, 6, 2);

            EmployeeRequest request = EmployeeRequest.builder()
                    .id(4L)
                    .user(employee)
                    .requestType(EmployeeRequestType.LEAVE)
                    .startDate(Date.valueOf(start))
                    .endDate(Date.valueOf(end))
                    .payloadJson(EmployeeRequestPayload.toJson(new EmployeeRequestPayload.LeavePayload(
                            null, LeavePayPolicy.NGHI_KHONG_LUONG.value(), false, false, false,
                            null, null, null, null, List.of())))
                    .days(new ArrayList<>())
                    .build();

            when(scheduleRepository.findByUserIdAndScheduleDateBetween(anyLong(), any(), any()))
                    .thenReturn(Collections.emptyList());
            when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
            when(holidayRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(Collections.emptyList());

            annualLeaveService.allocate(request);

            assertThat(request.getDays()).hasSize(2);
            assertThat(request.getDays()).allMatch(d -> "UNPAID".equals(d.getPayType()));
        }

        @Test
        @DisplayName("Xác nhận quyền phép theo thâm niên: 10 năm thâm niên cộng thêm 2 ngày (12 + 2 = 14 ngày)")
        void testCertifyEntitlementCalculationSeniority() {
            LocalDate serviceStart = LocalDate.now().minusYears(10);
            EmploymentProfile profile = EmploymentProfile.builder()
                    .userId(100L)
                    .annualLeaveServiceStartDate(serviceStart)
                    .annualLeaveCategory("NORMAL")
                    .annualLeaveVerifiedAt(LocalDateTime.now())
                    .build();

            when(employmentProfileRepository.findByUserId(100L)).thenReturn(Optional.of(profile));
            when(periodRepository.findByUserIdAndLeaveYear(100L, 2026)).thenReturn(Optional.empty());
            when(dayRepository.countReservedAnnualDays(100L, 2026, null)).thenReturn(0L);

            AnnualLeaveService.Entitlement entitlement = annualLeaveService.certifyEntitlement(
                    100L, 2026, 12, null, "Hợp đồng chính thức 10 năm", 1L
            );

            assertThat(entitlement.baseDays()).isEqualTo(12);
            assertThat(entitlement.seniorityDays()).isEqualTo(2);
            assertThat(entitlement.minimumWholeDays()).isEqualTo(14);
        }
    }

    @Nested
    @DisplayName("2. IL-064: Dấu vết tác động chấm công & Hoàn nguyên khi Hủy đơn (LeaveAttendanceEffectService)")
    class LeaveAttendanceEffectTests {

        @Test
        @DisplayName("Hoàn nguyên bản công tạo mới do đơn nghỉ: Chuyển về ABSENT để bảo toàn dấu vết kiểm toán")
        @SuppressWarnings("unchecked")
        void testRecordAndReverseAttendanceCreatedForLeave() {
            Attendance attendance = Attendance.builder()
                    .id(701L)
                    .user(employee)
                    .status(AttendanceStatus.APPROVED_LEAVE)
                    .note("Nghỉ phép năm đã duyệt")
                    .build();

            EmployeeRequest leave = EmployeeRequest.builder()
                    .id(99L)
                    .user(employee)
                    .requestType(EmployeeRequestType.LEAVE)
                    .payloadJson(EmployeeRequestPayload.toJson(EmployeeRequestPayload.LeavePayload.empty()))
                    .build();

            when(attendanceRepository.saveAndFlush(any())).thenReturn(attendance);

            // Ghi nhận tác động lúc duyệt
            effectService.record(leave, attendance, true, null, null);

            List<EmployeeRequestPayload.AttendanceEffectItem> recorded =
                    EmployeeRequestPayload.parseLeave(leave.getPayloadJson()).safeAttendanceEffects();
            assertThat(recorded).hasSize(1);
            assertThat(recorded.get(0).attendanceId()).isEqualTo(701L);
            assertThat(recorded.get(0).createdForLeave()).isTrue();
            assertThat(recorded.get(0).appliedNote()).isEqualTo("Nghỉ phép năm đã duyệt");

            when(attendanceRepository.findById(701L)).thenReturn(Optional.of(attendance));

            // Thực hiện hoàn nguyên
            effectService.reverse(leave);

            // Hàng tạo mới phải chuyển thành ABSENT, note được reset về null
            assertThat(attendance.getStatus()).isEqualTo(AttendanceStatus.ABSENT);
            assertThat(attendance.getNote()).isNull();
            verify(attendanceRepository, times(1)).save(attendance);
        }

        @Test
        @DisplayName("Hoàn nguyên bản công có sẵn trước đó: Khôi phục lại trạng thái cũ và ghi chú cũ")
        void testRecordAndReversePreExistingAttendance() {
            Attendance attendance = Attendance.builder()
                    .id(702L)
                    .user(employee)
                    .status(AttendanceStatus.APPROVED_LEAVE)
                    .note("Nghỉ phép duyệt đè lên vắng")
                    .build();

            EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.LeavePayload.empty()
                    .withAddedEffect(new EmployeeRequestPayload.AttendanceEffectItem(
                            702L, false, AttendanceStatus.ABSENT.name(), "Vắng không phép ban đầu", "Nghỉ phép duyệt đè lên vắng"));
            EmployeeRequest leave = EmployeeRequest.builder()
                    .id(101L)
                    .user(employee)
                    .requestType(EmployeeRequestType.LEAVE)
                    .payloadJson(EmployeeRequestPayload.toJson(payload))
                    .build();
            when(attendanceRepository.findById(702L)).thenReturn(Optional.of(attendance));

            effectService.reverse(leave);

            // Trạng thái cũ và ghi chú cũ được khôi phục 100%
            assertThat(attendance.getStatus()).isEqualTo(AttendanceStatus.ABSENT);
            assertThat(attendance.getNote()).isEqualTo("Vắng không phép ban đầu");
            verify(attendanceRepository, times(1)).save(attendance);
        }

        @Test
        @DisplayName("Chặn hoàn nguyên nếu bản công đã bị can thiệp sau duyệt (Check-in/Check-out xuất hiện)")
        void testReverseFailsWhenAttendanceTamperedAfterApproval() {
            // Nhân viên đã đi làm và có quẹt thẻ sau khi được duyệt nghỉ
            Attendance tampered = Attendance.builder()
                    .id(703L)
                    .user(employee)
                    .status(AttendanceStatus.APPROVED_LEAVE)
                    .note("Nghỉ phép")
                    .checkInTime(Timestamp.valueOf(LocalDateTime.now()))
                    .build();

            EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.LeavePayload.empty()
                    .withAddedEffect(new EmployeeRequestPayload.AttendanceEffectItem(
                            703L, false, AttendanceStatus.ABSENT.name(), "Vắng", "Nghỉ phép"));
            EmployeeRequest leave = EmployeeRequest.builder()
                    .id(102L)
                    .user(employee)
                    .requestType(EmployeeRequestType.LEAVE)
                    .payloadJson(EmployeeRequestPayload.toJson(payload))
                    .build();
            when(attendanceRepository.findById(703L)).thenReturn(Optional.of(tampered));

            assertThatThrownBy(() -> effectService.reverse(leave))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Bản chấm công đã thay đổi sau duyệt; cần HR xử lý điều chỉnh công trước khi hủy đơn");
        }
    }
}
