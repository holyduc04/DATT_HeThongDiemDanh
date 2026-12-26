package com.attendance.module.system.service;

import com.attendance.enums.*;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetDeptConfirmationRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.service.RbacService;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.dto.DashboardOverviewDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DashboardOverviewServiceTest {

    @Mock private DataScopeService dataScopeService;
    @Mock private RbacService rbacService;
    @Mock private UserRepository userRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private EmployeeRequestRepository requestRepository;
    @Mock private TimesheetPeriodRepository timesheetPeriodRepository;
    @Mock private TimesheetDeptConfirmationRepository deptConfirmationRepository;

    private DashboardOverviewService service;

    @BeforeEach
    void setUp() {
        service = new DashboardOverviewService(
                dataScopeService,
                rbacService,
                userRepository,
                departmentRepository,
                attendanceRepository,
                scheduleRepository,
                requestRepository,
                timesheetPeriodRepository,
                deptConfirmationRepository
        );
    }

    @Test
    @DisplayName("canAccessOverview chỉ cho phép người có quyền report:executive hoặc report:department")
    void shouldEnforceOverviewPermissionGate() {
        User ceo = User.builder().id(1L).fullName("CEO").build();
        User staff = User.builder().id(2L).fullName("Staff").build();
        when(rbacService.getPermissionsForUser(ceo)).thenReturn(Set.of("report:executive", "attendance:read_all"));
        when(rbacService.getPermissionsForUser(staff)).thenReturn(Set.of("attendance:read_own", "policy:read"));

        assertTrue(service.canAccessOverview(ceo));
        assertFalse(service.canAccessOverview(staff));
    }

    @Test
    @DisplayName("Tổng hợp chính xác KPI hôm nay, xu hướng 7 ngày, phân bổ phòng ban, kỳ công và hàng đợi chờ duyệt")
    void shouldAggregateOverviewMetricsAccurately() {
        LocalDate date = LocalDate.of(2026, 12, 25);
        Department tech = Department.builder().id(10L).departmentName("Phòng Kỹ thuật").build();
        Department hr = Department.builder().id(20L).departmentName("Phòng Nhân sự").build();

        User manager = User.builder().id(1L).fullName("Giám đốc").role("ROLE_DIRECTOR").status(AccountStatus.ACTIVE).departmentEntity(hr).build();
        User emp1 = User.builder().id(2L).fullName("Nguyễn An").role("ROLE_EMPLOYEE").status(AccountStatus.ACTIVE).departmentEntity(tech).build();
        User emp2 = User.builder().id(3L).fullName("Trần Bình").role("ROLE_EMPLOYEE").status(AccountStatus.ACTIVE).departmentEntity(tech).build();
        User emp3 = User.builder().id(4L).fullName("Lê Chi").role("ROLE_EMPLOYEE").status(AccountStatus.ACTIVE).departmentEntity(hr).build();

        when(rbacService.getPermissionsForUser(manager)).thenReturn(Set.of(
                "report:executive", "leave:approve", "timesheet:lock_company"));
        when(dataScopeService.visibleUserIds(anyString())).thenReturn(Set.of(1L, 2L, 3L, 4L));
        when(userRepository.findByIdIn(anyCollection())).thenReturn(List.of(manager, emp1, emp2, emp3));

        // 3 người có ca ngày 25/12: emp1 (đúng giờ), emp2 (đi muộn), emp3 (nghỉ phép duyệt)
        UserShiftSchedule s1 = UserShiftSchedule.builder().user(emp1).scheduleDate(Date.valueOf(date)).build();
        UserShiftSchedule s2 = UserShiftSchedule.builder().user(emp2).scheduleDate(Date.valueOf(date)).build();
        UserShiftSchedule s3 = UserShiftSchedule.builder().user(emp3).scheduleDate(Date.valueOf(date)).build();
        when(scheduleRepository.findByUserIdInAndScheduleDateBetween(anyCollection(), any(), any()))
                .thenReturn(List.of(s1, s2, s3));

        Attendance a1 = Attendance.builder().id(101L).user(emp1).date(Date.valueOf(date))
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 25, 8, 0)))
                .status(AttendanceStatus.ON_TIME).build();
        Attendance a2 = Attendance.builder().id(102L).user(emp2).date(Date.valueOf(date))
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 25, 8, 25)))
                .status(AttendanceStatus.LATE).build();
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), anyCollection()))
                .thenReturn(List.of(a1, a2));

        EmployeeRequest approvedLeave = EmployeeRequest.builder()
                .id(501L).user(emp3).requestType(EmployeeRequestType.LEAVE).status(ApprovalStatus.APPROVED)
                .startDate(Date.valueOf(date)).endDate(Date.valueOf(date)).build();
        when(requestRepository.findOverlappingPeriod(anyCollection(), any(), any()))
                .thenReturn(List.of(approvedLeave));

        EmployeeRequest pendingLeave = EmployeeRequest.builder()
                .id(502L).user(emp2).requestType(EmployeeRequestType.LEAVE).status(ApprovalStatus.PENDING).build();
        when(requestRepository.findByRequestTypeAndStatusAndUserIdInOrderByCreatedAtDesc(
                eq(EmployeeRequestType.LEAVE), eq(ApprovalStatus.PENDING), anyCollection()))
                .thenReturn(List.of(pendingLeave));

        TimesheetPeriod tp = TimesheetPeriod.builder()
                .id(9L).month(12).year(2026).status(TimesheetPeriodStatus.OPEN).currentRevision(1).build();
        when(timesheetPeriodRepository.findByMonthAndYear(12, 2026)).thenReturn(Optional.of(tp));
        when(deptConfirmationRepository.findByPeriodIdAndRevisionNumber(9L, 1)).thenReturn(List.of(
                TimesheetDeptConfirmation.builder().periodId(9L).revisionNumber(1).departmentId(10L)
                        .status(TimesheetDeptConfirmationStatus.CONFIRMED).build()
        ));

        DashboardOverviewDTO dto = service.getOverview(manager, date, null);

        assertEquals("2026-12-25", dto.getDate());
        assertEquals("Toàn công ty", dto.getScopeLabel());
        assertEquals(4, dto.getKpis().getTotalEmployees());
        assertEquals(3, dto.getKpis().getScheduledCount());
        assertEquals(2, dto.getKpis().getCheckedInCount());
        assertEquals(1, dto.getKpis().getOnTimeCount());
        assertEquals(1, dto.getKpis().getLateCount());
        assertEquals(1, dto.getKpis().getApprovedLeaveCount());
        assertEquals(0, dto.getKpis().getAbsentOrPendingCount());
        assertEquals(7, dto.getTrend7Days().size());
        assertEquals(2, dto.getDepartmentBreakdown().size());
        assertEquals(1, dto.getTimesheetPeriod().getConfirmedDepartments());
        assertEquals(2, dto.getTimesheetPeriod().getTotalDepartments());
        assertTrue(dto.getActionQueue().stream().anyMatch(a -> "pending_leaves".equals(a.getKey()) && a.getCount() == 1));
        assertTrue(dto.getActionQueue().stream().anyMatch(a -> "unconfirmed_timesheets".equals(a.getKey()) && a.getCount() == 1));

        // Kiểm chứng attendanceGroups đã liên kết đầy đủ đối tượng từ KnowledgeGraphEngine
        assertNotNull(dto.getAttendanceGroups());
        assertEquals(1, dto.getAttendanceGroups().getLateEmployees().size());
        assertEquals("Trần Bình", dto.getAttendanceGroups().getLateEmployees().get(0).getFullName());
        assertEquals("Phòng Kỹ thuật", dto.getAttendanceGroups().getLateEmployees().get(0).getDepartmentName());
        assertEquals("08:25", dto.getAttendanceGroups().getLateEmployees().get(0).getCheckIn());
        assertEquals(1, dto.getAttendanceGroups().getApprovedLeaveEmployees().size());
        assertEquals("Lê Chi", dto.getAttendanceGroups().getApprovedLeaveEmployees().get(0).getFullName());
        assertEquals(1, dto.getAttendanceGroups().getOnTimeEmployees().size());
        assertEquals("Nguyễn An", dto.getAttendanceGroups().getOnTimeEmployees().get(0).getFullName());
        assertTrue(dto.getAttendanceGroups().getNotCheckedInEmployees().isEmpty());
    }
}
