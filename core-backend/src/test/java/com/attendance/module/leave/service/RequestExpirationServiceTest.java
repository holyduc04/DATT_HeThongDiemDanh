package com.attendance.module.leave.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.system.service.AuditLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RequestExpirationServiceTest {

    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private AttendanceRepository attendanceRepository;

    private RequestExpirationService service;
    private User employee;
    private Shift morningShift;

    @BeforeEach
    void setUp() {
        service = new RequestExpirationService(employeeRequestRepository, shiftRepository, auditLogService);
        ReflectionTestUtils.setField(service, "attendanceRepository", attendanceRepository);
        employee = User.builder().id(50L).email("nv@demo.local").fullName("Lê Thu Hà").build();
        morningShift = Shift.builder().id(5L).shiftName("Ca hành chính").startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
    }

    // 19. Đơn SHIFT_CHANGE quá giờ bắt đầu ca nguồn -> tự chuyển EXPIRED và ghi AuditLog
    @Test
    void expireOverdueRequests_shiftChangePastShiftStart_marksExpiredAndAudits() {
        LocalDate targetDate = LocalDate.of(2026, 12, 25);
        EmployeeRequestPayload.ShiftChangePayload payload = new EmployeeRequestPayload.ShiftChangePayload(
                51L, "Đồng nghiệp", 5L, "Ca hành chính", 6L, "Ca chiều", "13:00-22:00", null,
                true, "2026-12-24 10:00:00", null, null, null
        );
        EmployeeRequest shiftReq = EmployeeRequest.builder()
                .id(101L)
                .user(employee)
                .requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(Date.valueOf(targetDate))
                .endDate(Date.valueOf(targetDate))
                .reason("Đổi ca sáng sang chiều")
                .payloadJson(EmployeeRequestPayload.toJson(payload))
                .status(ApprovalStatus.PENDING)
                .build();

        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)).thenReturn(List.of(shiftReq));
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(morningShift));

        int expired = service.expireOverdueRequests(LocalDateTime.of(2026, 12, 25, 8, 1));

        assertEquals(1, expired);
        assertEquals(ApprovalStatus.EXPIRED, shiftReq.getStatus());
        EmployeeRequestPayload.ShiftChangePayload updated = EmployeeRequestPayload.parseShiftChange(shiftReq.getPayloadJson());
        assertNotNull(updated.rejectionReason());
        assertTrue(updated.rejectionReason().contains("tự động hết hạn"));
        verify(employeeRequestRepository).save(shiftReq);
        verify(auditLogService).record("AUTO_EXPIRE_SHIFT_CHANGE", "ShiftChangeRequest", 101L, "SYSTEM", "PENDING", "EXPIRED");
    }

    // 20. Đơn SHIFT_CHANGE chưa đến giờ bắt đầu ca -> giữ nguyên PENDING
    @Test
    void expireOverdueRequests_shiftChangeBeforeShiftStart_remainsPending() {
        LocalDate targetDate = LocalDate.of(2026, 12, 25);
        EmployeeRequestPayload.ShiftChangePayload payload = new EmployeeRequestPayload.ShiftChangePayload(
                51L, "Đồng nghiệp", 5L, "Ca hành chính", 6L, "Ca chiều", "13:00-22:00", null,
                false, null, null, null, null
        );
        EmployeeRequest shiftReq = EmployeeRequest.builder()
                .id(102L)
                .user(employee)
                .requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(Date.valueOf(targetDate))
                .endDate(Date.valueOf(targetDate))
                .payloadJson(EmployeeRequestPayload.toJson(payload))
                .status(ApprovalStatus.PENDING)
                .build();

        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)).thenReturn(List.of(shiftReq));
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(morningShift));

        int expired = service.expireOverdueRequests(LocalDateTime.of(2026, 12, 25, 7, 59));

        assertEquals(0, expired);
        assertEquals(ApprovalStatus.PENDING, shiftReq.getStatus());
        verify(employeeRequestRepository, never()).save(any());
    }

    // 21. Đơn OVERTIME quá giờ kết thúc otEndAt -> tự chuyển EXPIRED và ghi AuditLog
    @Test
    void expireOverdueRequests_overtimePastEndWindow_marksExpiredAndAudits() {
        LocalDate targetDate = LocalDate.of(2026, 12, 25);
        EmployeeRequestPayload.LeavePayload otPayload = new EmployeeRequestPayload.LeavePayload(
                "OVERTIME", null, false, false, false, null,
                5L, "2026-12-25T17:30:00", "2026-12-25T20:00:00", List.of()
        );
        EmployeeRequest otReq = EmployeeRequest.builder()
                .id(201L)
                .user(employee)
                .requestType(EmployeeRequestType.OVERTIME)
                .startDate(Date.valueOf(targetDate))
                .endDate(Date.valueOf(targetDate))
                .payloadJson(EmployeeRequestPayload.toJson(otPayload))
                .status(ApprovalStatus.PENDING)
                .build();

        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING)).thenReturn(List.of(otReq));

        int expired = service.expireOverdueRequests(LocalDateTime.of(2026, 12, 25, 20, 0));

        assertEquals(1, expired);
        assertEquals(ApprovalStatus.EXPIRED, otReq.getStatus());
        EmployeeRequestPayload.LeavePayload updated = EmployeeRequestPayload.parseLeave(otReq.getPayloadJson());
        assertNotNull(updated.rejectionReason());
        assertTrue(updated.rejectionReason().contains("tự động hết hạn"));
        verify(employeeRequestRepository).save(otReq);
        verify(auditLogService).record("AUTO_EXPIRE_OVERTIME", "LeaveRequest", 201L, "SYSTEM", "PENDING", "EXPIRED");
    }

    // 22. Đơn OVERTIME vẫn trong khung giờ OT (chưa tới otEndAt) -> giữ nguyên PENDING
    @Test
    void expireOverdueRequests_overtimeBeforeEndWindow_remainsPending() {
        LocalDate targetDate = LocalDate.of(2026, 12, 25);
        EmployeeRequestPayload.LeavePayload otPayload = new EmployeeRequestPayload.LeavePayload(
                "OVERTIME", null, false, false, false, null,
                5L, "2026-12-25T17:30:00", "2026-12-25T20:00:00", List.of()
        );
        EmployeeRequest otReq = EmployeeRequest.builder()
                .id(202L)
                .user(employee)
                .requestType(EmployeeRequestType.OVERTIME)
                .startDate(Date.valueOf(targetDate))
                .endDate(Date.valueOf(targetDate))
                .payloadJson(EmployeeRequestPayload.toJson(otPayload))
                .status(ApprovalStatus.PENDING)
                .build();

        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING)).thenReturn(List.of(otReq));

        int expired = service.expireOverdueRequests(LocalDateTime.of(2026, 12, 25, 19, 30));

        assertEquals(0, expired);
        assertEquals(ApprovalStatus.PENDING, otReq.getStatus());
        verify(employeeRequestRepository, never()).save(any());
    }

    // 23. Fallback mốc 23:59:59 khi đơn thiếu shiftId hoặc otEndAt
    @Test
    void expireOverdueRequests_fallsBackToEndOfDateWhenShiftOrOtEndMissing() {
        LocalDate yesterday = LocalDate.of(2026, 12, 24);
        EmployeeRequest shiftNoShiftId = EmployeeRequest.builder()
                .id(301L)
                .user(employee)
                .requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(Date.valueOf(yesterday))
                .endDate(Date.valueOf(yesterday))
                .payloadJson(EmployeeRequestPayload.toJson(EmployeeRequestPayload.ShiftChangePayload.empty()))
                .status(ApprovalStatus.PENDING)
                .build();
        EmployeeRequest otNoEndAt = EmployeeRequest.builder()
                .id(302L)
                .user(employee)
                .requestType(EmployeeRequestType.OVERTIME)
                .startDate(Date.valueOf(yesterday))
                .endDate(Date.valueOf(yesterday))
                .payloadJson(EmployeeRequestPayload.toJson(EmployeeRequestPayload.LeavePayload.empty()))
                .status(ApprovalStatus.PENDING)
                .build();

        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)).thenReturn(List.of(shiftNoShiftId));
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING)).thenReturn(List.of(otNoEndAt));

        int expired = service.expireOverdueRequests(LocalDateTime.of(2026, 12, 25, 0, 5));

        assertEquals(2, expired);
        assertEquals(ApprovalStatus.EXPIRED, shiftNoShiftId.getStatus());
        assertEquals(ApprovalStatus.EXPIRED, otNoEndAt.getStatus());
    }

    // 24. Không tự hủy đơn LEAVE khi chưa có chấm công đi làm, và không bao giờ đụng ATTENDANCE_CORRECTION
    @Test
    void expireOverdueRequests_neverTouchesUnattendedLeaveOrCorrectionRequests() {
        LocalDate leaveDate = LocalDate.of(2026, 12, 18);
        EmployeeRequest unattendedLeave = EmployeeRequest.builder()
                .id(401L)
                .user(employee)
                .requestType(EmployeeRequestType.LEAVE)
                .startDate(Date.valueOf(leaveDate))
                .endDate(Date.valueOf(leaveDate))
                .payloadJson(EmployeeRequestPayload.toJson(EmployeeRequestPayload.LeavePayload.empty()))
                .status(ApprovalStatus.PENDING)
                .build();

        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.LEAVE, ApprovalStatus.PENDING)).thenReturn(List.of(unattendedLeave));
        when(attendanceRepository.findByDateAndUserId(Date.valueOf(leaveDate), employee.getId()))
                .thenReturn(List.of());

        int expired = service.expireOverdueRequests(LocalDateTime.of(2026, 12, 31, 23, 59));

        assertEquals(0, expired);
        assertEquals(ApprovalStatus.PENDING, unattendedLeave.getStatus());
        verify(employeeRequestRepository, never()).findByRequestTypeAndStatusOrderByCreatedAtDesc(
                eq(EmployeeRequestType.ATTENDANCE_CORRECTION), any());
    }

    // 25. Đơn LEAVE 1 ngày PENDING nhưng nhân viên đã chấm công thực tế ngày đó -> tự chuyển EXPIRED kèm ghi chú hệ thống
    @Test
    void expireOverdueRequests_singleDayPendingLeaveWithRealAttendance_marksExpiredWithNoteAndAudit() {
        LocalDate targetDate = LocalDate.of(2026, 12, 17);
        EmployeeRequest leaveReq = EmployeeRequest.builder()
                .id(402L)
                .user(employee)
                .requestType(EmployeeRequestType.LEAVE)
                .startDate(Date.valueOf(targetDate))
                .endDate(Date.valueOf(targetDate))
                .reason("Nghỉ cá nhân")
                .payloadJson(EmployeeRequestPayload.toJson(EmployeeRequestPayload.LeavePayload.empty()))
                .status(ApprovalStatus.PENDING)
                .build();
        Attendance attended = Attendance.builder()
                .id(900L)
                .user(employee)
                .date(Date.valueOf(targetDate))
                .checkInTime(Timestamp.valueOf(targetDate.atTime(9, 12)))
                .status(AttendanceStatus.FORGOT_CHECKOUT)
                .build();

        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.LEAVE, ApprovalStatus.PENDING)).thenReturn(List.of(leaveReq));
        when(attendanceRepository.findByDateAndUserId(Date.valueOf(targetDate), employee.getId()))
                .thenReturn(List.of(attended));

        int expired = service.expireOverdueRequests(LocalDateTime.of(2026, 12, 25, 10, 0));

        assertEquals(1, expired);
        assertEquals(ApprovalStatus.EXPIRED, leaveReq.getStatus());
        EmployeeRequestPayload.LeavePayload updated = EmployeeRequestPayload.parseLeave(leaveReq.getPayloadJson());
        assertNotNull(updated.rejectionReason());
        assertTrue(updated.rejectionReason().contains("17/12/2026"));
        assertTrue(updated.rejectionReason().contains("Không thể duyệt hoặc hủy"));
        verify(employeeRequestRepository).save(leaveReq);
        verify(auditLogService).record("AUTO_EXPIRE_ATTENDED_LEAVE", "LeaveRequest", 402L, "SYSTEM", "PENDING", "EXPIRED");
    }

    // 26. Đơn LEAVE nhiều ngày chỉ mới chấm công 1 phần -> KHÔNG tự động hủy, giữ PENDING
    @Test
    void expireOverdueRequests_multiDayPendingLeavePartiallyAttended_remainsPending() {
        LocalDate d1 = LocalDate.of(2026, 12, 17);
        LocalDate d2 = LocalDate.of(2026, 12, 18);
        EmployeeRequest leaveReq = EmployeeRequest.builder()
                .id(403L)
                .user(employee)
                .requestType(EmployeeRequestType.LEAVE)
                .startDate(Date.valueOf(d1))
                .endDate(Date.valueOf(d2))
                .payloadJson(EmployeeRequestPayload.toJson(EmployeeRequestPayload.LeavePayload.empty()))
                .status(ApprovalStatus.PENDING)
                .build();
        LeaveRequestDay day1 = new LeaveRequestDay();
        day1.setLeaveDate(d1);
        day1.setCountsAgainstPeriod(true);
        LeaveRequestDay day2 = new LeaveRequestDay();
        day2.setLeaveDate(d2);
        day2.setCountsAgainstPeriod(true);
        leaveReq.setDays(List.of(day1, day2));

        Attendance attendedDay1 = Attendance.builder()
                .id(901L).user(employee).date(Date.valueOf(d1))
                .checkInTime(Timestamp.valueOf(d1.atTime(8, 0)))
                .status(AttendanceStatus.ON_TIME).build();

        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.LEAVE, ApprovalStatus.PENDING)).thenReturn(List.of(leaveReq));
        when(attendanceRepository.findByDateAndUserId(Date.valueOf(d1), employee.getId())).thenReturn(List.of(attendedDay1));
        when(attendanceRepository.findByDateAndUserId(Date.valueOf(d2), employee.getId())).thenReturn(List.of());

        int expired = service.expireOverdueRequests(LocalDateTime.of(2026, 12, 25, 10, 0));

        assertEquals(0, expired);
        assertEquals(ApprovalStatus.PENDING, leaveReq.getStatus());
        verify(employeeRequestRepository, never()).save(any());
    }

    // 27. Bản ghi ABSENT hoặc PENDING_REMOTE chưa duyệt không làm hết hạn đơn LEAVE PENDING
    @Test
    void expireOverdueRequests_pendingLeaveWithOnlyAbsentOrPendingRemote_remainsPending() {
        LocalDate d1 = LocalDate.of(2026, 12, 17);
        EmployeeRequest leaveReq = EmployeeRequest.builder()
                .id(404L)
                .user(employee)
                .requestType(EmployeeRequestType.LEAVE)
                .startDate(Date.valueOf(d1))
                .endDate(Date.valueOf(d1))
                .payloadJson(EmployeeRequestPayload.toJson(EmployeeRequestPayload.LeavePayload.empty()))
                .status(ApprovalStatus.PENDING)
                .build();
        Attendance absentRec = Attendance.builder()
                .id(902L).user(employee).date(Date.valueOf(d1)).status(AttendanceStatus.ABSENT).build();
        Attendance pendingRemote = Attendance.builder()
                .id(903L).user(employee).date(Date.valueOf(d1))
                .checkInTime(Timestamp.valueOf(d1.atTime(8, 5)))
                .status(AttendanceStatus.PENDING_REMOTE).build();

        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING)).thenReturn(List.of());
        when(employeeRequestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.LEAVE, ApprovalStatus.PENDING)).thenReturn(List.of(leaveReq));
        when(attendanceRepository.findByDateAndUserId(Date.valueOf(d1), employee.getId()))
                .thenReturn(List.of(absentRec, pendingRemote));

        int expired = service.expireOverdueRequests(LocalDateTime.of(2026, 12, 25, 10, 0));

        assertEquals(0, expired);
        assertEquals(ApprovalStatus.PENDING, leaveReq.getStatus());
        verify(employeeRequestRepository, never()).save(any());
    }

    // 28. Hook ngay tại thời điểm check-in: expireAttendedPendingLeavesForUserDate hết hạn ngay đơn nghỉ trùng ngày
    @Test
    void expireAttendedPendingLeavesForUserDate_immediateCheckInTrigger_expiresConflictingLeave() {
        LocalDate workDate = LocalDate.of(2026, 12, 25);
        EmployeeRequest leaveReq = EmployeeRequest.builder()
                .id(405L)
                .user(employee)
                .requestType(EmployeeRequestType.LEAVE)
                .startDate(Date.valueOf(workDate))
                .endDate(Date.valueOf(workDate))
                .payloadJson(EmployeeRequestPayload.toJson(EmployeeRequestPayload.LeavePayload.empty()))
                .status(ApprovalStatus.PENDING)
                .build();
        Attendance checkIn = Attendance.builder()
                .id(904L).user(employee).date(Date.valueOf(workDate))
                .checkInTime(Timestamp.valueOf(workDate.atTime(8, 3)))
                .status(AttendanceStatus.ON_TIME).build();

        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                EmployeeRequestType.LEAVE, employee.getId(), List.of(ApprovalStatus.PENDING),
                Date.valueOf(workDate), Date.valueOf(workDate))).thenReturn(List.of(leaveReq));
        when(attendanceRepository.findByDateAndUserId(Date.valueOf(workDate), employee.getId()))
                .thenReturn(List.of(checkIn));

        int expired = service.expireAttendedPendingLeavesForUserDate(employee.getId(), workDate);

        assertEquals(1, expired);
        assertEquals(ApprovalStatus.EXPIRED, leaveReq.getStatus());
        verify(employeeRequestRepository).save(leaveReq);
        verify(auditLogService).record("AUTO_EXPIRE_ATTENDED_LEAVE", "LeaveRequest", 405L, "SYSTEM", "PENDING", "EXPIRED");
    }
}
