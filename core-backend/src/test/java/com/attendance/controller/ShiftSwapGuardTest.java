package com.attendance.controller;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.schedule.controller.ShiftChangeRequestController;
import com.attendance.module.schedule.dto.SubmitShiftChangeRequest;
import com.attendance.module.schedule.model.*;
import com.attendance.module.schedule.repository.*;
import com.attendance.module.schedule.service.DepartmentScheduleService;
import com.attendance.module.system.service.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import java.sql.Date;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShiftSwapGuardTest {
    @Mock ShiftChangeRequestRepository requests;
    @Mock UserRepository users;
    @Mock ShiftRepository shifts;
    @Mock UserShiftScheduleRepository schedules;
    @Mock ApprovalDecisionRepository decisions;
    @Mock AuditLogService audit;
    @Mock AuthenticatedUserService auth;
    @Mock DataScopeService scope;
    @Mock IdempotencyService idempotency;
    @Mock DepartmentScheduleService assignment;
    @Mock TimesheetRequestGateService gate;
    @Mock EntityManager entityManager;
    @InjectMocks ShiftChangeRequestController controller;

    @Test void unauthorizedSubmissionCannotReadCachedResponse() {
        assertEquals(ErrorCode.AUTH_FORBIDDEN, assertThrows(AppException.class, () -> controller.submitShiftRequest(
                "same-key", new SubmitShiftChangeRequest(1L, "2026-12-03", 6L, 5L, null, "Đổi ca"))).getErrorCode());
        verifyNoInteractions(idempotency, requests);
    }

    @Test void pendingConflictIsCheckedUnderMonthLockBeforeSaving() {
        User user = User.builder().id(1L).build();
        Shift current = Shift.builder().id(5L).build();
        when(scope.canAccessUser(1L, "shift:swap_propose")).thenReturn(true);
        when(idempotency.tryAcquire(anyString(), any())).thenReturn(IdempotencyService.AcquireResult.acquired());
        when(users.findByIdIn(List.of(1L))).thenReturn(List.of(user));
        when(shifts.findById(6L)).thenReturn(Optional.of(Shift.builder().id(6L).build()));
        Date date = Date.valueOf("2026-12-03");
        when(schedules.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(1L, date))
                .thenReturn(List.of(UserShiftSchedule.builder().id(9L).shift(current).build()));
        when(requests.countPendingForSchedule(1L, 5L, date, ApprovalStatus.PENDING)).thenReturn(1L);
        assertEquals(ErrorCode.VALIDATION_FAILED, assertThrows(AppException.class, () -> controller.submitShiftRequest(
                "new-key", new SubmitShiftChangeRequest(1L, "2026-12-03", 6L, 5L, null, "Đổi ca"))).getErrorCode());
        var order = inOrder(gate, requests);
        order.verify(gate).assertOpenForRequest(date.toLocalDate(), date.toLocalDate(), null);
        order.verify(requests).countPendingForSchedule(1L, 5L, date, ApprovalStatus.PENDING);
        verify(requests, never()).save(any());
        verify(idempotency).release(anyString());
    }

    @Test void invitedManagerCannotApproveOwnSwapEvenWithScope() {
        User owner = User.builder().id(1L).build();
        User peer = User.builder().id(2L).build();
        ShiftChangeRequest request = ShiftChangeRequest.builder().id(9L).user(owner).targetUser(peer)
                .targetDate(Date.valueOf("2026-12-03")).status(ApprovalStatus.PENDING).peerAccepted(true).build();
        when(requests.findById(9L)).thenReturn(Optional.of(request));
        when(scope.canAccessUser(anyLong(), eq("shift:swap_approve"))).thenReturn(true);
        when(auth.getCurrentUser()).thenReturn(peer);
        assertEquals(ErrorCode.AUTH_FORBIDDEN, assertThrows(AppException.class,
                () -> controller.approveShiftRequest(9L, 99L)).getErrorCode());
        verifyNoInteractions(assignment, decisions);
        verify(requests, never()).save(any());
    }

    @Test void pendingQueueRequiresBothParticipantsInScope() {
        var request = ShiftChangeRequest.builder().user(User.builder().id(1L).build())
                .targetUser(User.builder().id(2L).build()).build();
        when(requests.findByStatusOrderByCreatedAtDesc(ApprovalStatus.PENDING)).thenReturn(List.of(request));
        when(scope.canAccessUser(1L, "shift:swap_approve")).thenReturn(true);
        assertTrue(controller.getPendingShiftRequests().getBody().getData().isEmpty());
    }
}
