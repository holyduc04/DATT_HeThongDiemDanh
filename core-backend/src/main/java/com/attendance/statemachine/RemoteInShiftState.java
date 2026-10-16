package com.attendance.statemachine;

import com.attendance.enums.AttendanceLifecycleState;
import com.attendance.model.Attendance;
import com.attendance.service.AttendanceService;

/**
 * Concrete State: Đã được duyệt làm việc từ xa (Remote In Shift).
 * Cho phép Check-out kết thúc ca làm từ xa.
 * Không cho phép Check-in lại bằng camera.
 */
public class RemoteInShiftState extends AttendanceState {

    private final AttendanceService attendanceService;

    public RemoteInShiftState(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @Override
    public AttendanceLifecycleState getLifecycleState() {
        return AttendanceLifecycleState.REMOTE_IN_SHIFT;
    }

    @Override
    public boolean canCheckOut() {
        return true;
    }

    @Override
    public Attendance handleCheckOut(AttendanceContext context, Object payload) {
        Attendance saved = attendanceService.saveCheckOutRecord(context.getUser(), null);
        context.setAttendance(saved);
        context.transitionTo(new ShiftCompletedState());
        return saved;
    }
}
