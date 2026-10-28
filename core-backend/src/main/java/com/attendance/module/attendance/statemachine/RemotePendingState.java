package com.attendance.module.attendance.statemachine;

import com.attendance.enums.AttendanceLifecycleState;
/**
 * Concrete State: Đang có yêu cầu làm việc từ xa chờ phê duyệt (Remote Pending).
 * Tạm thời chặn Check-in / Check-out tại văn phòng và không cho gửi thêm yêu cầu mới.
 */
public class RemotePendingState extends AttendanceState {

    @Override
    public AttendanceLifecycleState getLifecycleState() {
        return AttendanceLifecycleState.REMOTE_PENDING;
    }

    // Kế thừa toàn bộ hành vi chặn mặc định từ AttendanceState
}
