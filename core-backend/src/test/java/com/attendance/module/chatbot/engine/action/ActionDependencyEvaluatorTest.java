package com.attendance.module.chatbot.engine.action;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ActionDependencyEvaluatorTest {

    @Mock
    private UserShiftScheduleRepository scheduleRepository;

    @Mock
    private AnnualLeaveService annualLeaveService;

    @Mock
    private EmployeeRequestRepository employeeRequestRepository;

    @Mock
    private AtomicScheduleSegmenter atomicScheduleSegmenter;

    @InjectMocks
    private ActionDependencyEvaluator evaluator;

    private User employee;
    private User manager;
    private Department department;

    @BeforeEach
    void setUp() {
        manager = User.builder()
                .id(2L)
                .fullName("Trần Quốc Bảo")
                .email("manager.hn@demo.local")
                .build();

        department = Department.builder()
                .id(5L)
                .departmentName("Phòng Kinh doanh")
                .manager(manager)
                .build();

        employee = User.builder()
                .id(6L)
                .fullName("Vũ Ngọc Mai")
                .email("employee.hn@demo.local")
                .departmentEntity(department)
                .build();
    }

    @Test
    @DisplayName("Khi nhân viên KHÔNG có ca làm việc nào ngày mai: Không bắt buộc tạo đơn, không trừ phép, không báo thiếu phép chuyển sang không lương")
    void testEvaluateLeaveDependencies_NoShiftAssigned() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);

        when(scheduleRepository.findByUserIdAndScheduleDateBetween(eq(6L), any(Date.class), any(Date.class)))
                .thenReturn(Collections.emptyList());

        when(annualLeaveService.balance(eq(6L), anyInt()))
                .thenReturn(new AnnualLeaveService.Balance(2026, 12, 0, 0, 0, 0, 12));

        when(employeeRequestRepository.countOverlappingRequests(eq(6L), anyCollection(), any(Date.class), any(Date.class)))
                .thenReturn(0L);

        when(atomicScheduleSegmenter.slice(6L, tomorrow, tomorrow)).thenReturn(
                SlicingResult.builder()
                        .totalCalendarDays(1)
                        .actualDeductibleDays(0)
                        .slices(List.of(AtomicDaySlice.builder()
                                .date(tomorrow)
                                .type(AtomicDaySlice.SliceType.EXEMPT_NO_SHIFT)
                                .reason("chưa có ca làm việc nào được phân công")
                                .build()))
                        .exemptDates(List.of(tomorrow))
                        .build()
        );

        var report = evaluator.evaluateLeaveDependencies(employee, tomorrow, tomorrow, "Đi khám tổng quát", true);

        assertNotNull(report);
        assertFalse(report.isHasShiftAssigned(), "Không có ca làm việc phân bổ");
        assertTrue(report.isAllHoles(), "Toàn bộ khoảng thời gian là ngày không có ca phân bổ");
        assertEquals(0, report.getDeductibleWorkingDays(), "Không phát sinh ngày công trừ phép");
        assertFalse(report.isOutOfBalance(), "Không bị tính vượt phép hay chuyển sang không lương");
        assertEquals("Trần Quốc Bảo", report.getManagerName());
        assertEquals("manager.hn@demo.local", report.getManagerEmail());
        assertTrue(report.getFormattedAdvisoryText().contains("chưa có ca làm việc nào được phân công"),
                "Tư vấn trung thực với CSDL rằng chưa có ca làm việc được phân công");
    }

    @Test
    @DisplayName("Khi nhân viên CÓ ca làm việc ngày mai: Thẩm định chính xác ca và người duyệt")
    void testEvaluateLeaveDependencies_HasShiftAssigned() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);

        Shift shift = new Shift();
        shift.setId(10L);
        shift.setShiftName("Ca Sáng");
        shift.setStartTime(LocalTime.of(8, 0));
        shift.setEndTime(LocalTime.of(17, 0));

        UserShiftSchedule schedule = new UserShiftSchedule();
        schedule.setId(100L);
        schedule.setUser(employee);
        schedule.setShift(shift);
        schedule.setScheduleDate(Date.valueOf(tomorrow));

        when(scheduleRepository.findByUserIdAndScheduleDateBetween(eq(6L), any(Date.class), any(Date.class)))
                .thenReturn(List.of(schedule));

        when(annualLeaveService.balance(eq(6L), anyInt()))
                .thenReturn(new AnnualLeaveService.Balance(2026, 12, 0, 0, 0, 5, 7));

        when(employeeRequestRepository.countOverlappingRequests(eq(6L), anyCollection(), any(Date.class), any(Date.class)))
                .thenReturn(0L);

        when(atomicScheduleSegmenter.slice(6L, tomorrow, tomorrow)).thenReturn(
                SlicingResult.builder()
                        .totalCalendarDays(1)
                        .actualDeductibleDays(1)
                        .slices(List.of(AtomicDaySlice.builder()
                                .date(tomorrow)
                                .type(AtomicDaySlice.SliceType.WORKING_DAY)
                                .reason("Ngày làm việc theo ca")
                                .build()))
                        .exemptDates(List.of())
                        .build()
        );

        var report = evaluator.evaluateLeaveDependencies(employee, tomorrow, tomorrow, "Việc cá nhân", false);

        assertNotNull(report);
        assertTrue(report.isHasShiftAssigned(), "Có ca làm việc phân bổ");
        assertFalse(report.isAllHoles(), "Có ngày làm việc");
        assertEquals("Ca Sáng", report.getShiftName());
        assertEquals("Trần Quốc Bảo", report.getManagerName());
        assertFalse(report.isOutOfBalance(), "Đủ số dư phép");
    }
}
