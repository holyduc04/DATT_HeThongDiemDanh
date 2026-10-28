package com.attendance.module.attendance.statemachine;

import com.attendance.module.schedule.model.Shift;

import com.attendance.enums.AttendanceLifecycleState;
/**
 * Concrete State: Ca làm việc đã hoàn thành (Shift Completed).
 * Không cho phép Check-in, không cho phép Check-out, không cho phép gửi đơn remote.
 * Trạng thái bất biến (Terminal State) của ca làm việc.
 */
public class ShiftCompletedState extends AttendanceState {

    @Override
    public AttendanceLifecycleState getLifecycleState() {
        return AttendanceLifecycleState.SHIFT_COMPLETED;
    }

    // Kế thừa toàn bộ hành vi chặn mặc định từ AttendanceState
}
