package com.attendance.module.attendance.statemachine;

import com.attendance.enums.AttendanceLifecycleState;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.service.AttendanceService;

/**
 * Concrete State: Chưa vào ca làm việc (Awaiting Check-in).
 * Cho phép Check-in hoặc Gửi đơn làm việc từ xa.
 * Nghiêm cấm hành vi Check-out.
 */
public class AwaitingCheckInState extends AttendanceState {

    private final AttendanceService attendanceService;

    public AwaitingCheckInState(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @Override
    public AttendanceLifecycleState getLifecycleState() {
        return AttendanceLifecycleState.AWAITING_CHECK_IN;
    }

    @Override
    public boolean canCheckIn() {
        return true;
    }

    @Override
    public boolean canSubmitRemote() {
        return true;
    }

    @Override
    public Attendance handleCheckIn(AttendanceContext context, Object payload) {
        // Thực hiện lưu check-in
        Attendance saved = attendanceService.saveCheckIn(context.getUser(), null, payload instanceof Long ? (Long) payload : null);
        context.setAttendance(saved);
        // Chuyển sang trạng thái InShiftState
        context.transitionTo(new InShiftState(attendanceService));
        return saved;
    }
}
