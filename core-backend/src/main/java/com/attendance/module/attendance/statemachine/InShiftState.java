package com.attendance.module.attendance.statemachine;

import com.attendance.module.schedule.model.Shift;

import com.attendance.enums.AttendanceLifecycleState;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.service.AttendanceService;

/**
 * Concrete State: Đang trong ca làm việc (In Shift).
 * Cho phép Check-out.
 * Nghiêm cấm hành vi Check-in lại hoặc Gửi đơn làm việc từ xa.
 */
public class InShiftState extends AttendanceState {

    private final AttendanceService attendanceService;

    public InShiftState(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @Override
    public AttendanceLifecycleState getLifecycleState() {
        return AttendanceLifecycleState.IN_SHIFT;
    }

    @Override
    public boolean canCheckOut() {
        return true;
    }

    @Override
    public boolean canSubmitRemoteCheckOut() {
        return true;
    }

    @Override
    public Attendance handleCheckOut(AttendanceContext context, Object payload) {
        // Thực hiện lưu check-out
        Attendance saved = attendanceService.saveCheckOutRecord(context.getUser(), null);
        context.setAttendance(saved);
        // Chuyển sang trạng thái ShiftCompletedState
        context.transitionTo(new ShiftCompletedState());
        return saved;
    }
}
