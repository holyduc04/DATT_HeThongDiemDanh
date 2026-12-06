package com.attendance.controller;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.schedule.controller.ShiftChangeRequestController;
import com.attendance.module.schedule.dto.SubmitShiftChangeRequest;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.schedule.service.DepartmentScheduleService;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.IdempotencyService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Date;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShiftSwapGuardTest {
    @Mock EmployeeRequestRepository requests;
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

    private static EmployeeRequest shiftSwapRequest(Long id, User owner, Long targetUserId, Date date,
                                                    Long currentShiftId, Long requestedShiftId, boolean peerAccepted) {
        EmployeeRequestPayload.ShiftChangePayload payload = new EmployeeRequestPayload.ShiftChangePayload(
                targetUserId, null, currentShiftId, null, requestedShiftId, null, null, null,
                peerAccepted, peerAccepted ? "2026-05-01 08:00:00" : null,
                null, null, null);
        return EmployeeRequest.builder()
                .id(id)
                .user(owner)
                .requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(date)
                .endDate(date)
                .status(ApprovalStatus.PENDING)
                .payloadJson(EmployeeRequestPayload.toJson(payload))
                .build();
    }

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
        when(requests.findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING))
                .thenReturn(List.of(shiftSwapRequest(10L, user, null, date, 5L, 6L, true)));
        assertEquals(ErrorCode.VALIDATION_FAILED, assertThrows(AppException.class, () -> controller.submitShiftRequest(
                "new-key", new SubmitShiftChangeRequest(1L, "2026-12-03", 6L, 5L, null, "Đổi ca"))).getErrorCode());
        var order = inOrder(gate, requests);
        order.verify(gate).assertOpenForRequest(date.toLocalDate(), date.toLocalDate(), null);
        order.verify(requests).findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING);
        verify(requests, never()).save(any());
        verify(idempotency).release(anyString());
    }

    @Test void invitedManagerCannotApproveOwnSwapEvenWithScope() {
        User owner = User.builder().id(1L).build();
        User peer = User.builder().id(2L).build();
        Date date = Date.valueOf("2026-12-03");
        EmployeeRequest request = shiftSwapRequest(9L, owner, peer.getId(), date, 5L, 6L, true);
        when(requests.findByIdAndRequestType(9L, EmployeeRequestType.SHIFT_CHANGE)).thenReturn(Optional.of(request));
        when(scope.canAccessUser(anyLong(), eq("shift:swap_approve"))).thenReturn(true);
        when(auth.getCurrentUser()).thenReturn(peer);
        assertEquals(ErrorCode.AUTH_FORBIDDEN, assertThrows(AppException.class,
                () -> controller.approveShiftRequest(9L, 99L)).getErrorCode());
        verifyNoInteractions(assignment, decisions);
        verify(requests, never()).save(any());
    }

    @Test void pendingQueueRequiresBothParticipantsInScope() {
        EmployeeRequest request = shiftSwapRequest(11L, User.builder().id(1L).build(), 2L,
                Date.valueOf("2026-12-03"), 5L, 6L, true);
        when(requests.findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING))
                .thenReturn(List.of(request));
        when(scope.canAccessUser(1L, "shift:swap_approve")).thenReturn(true);
        assertTrue(controller.getPendingShiftRequests().getBody().getData().isEmpty());
    }
}
