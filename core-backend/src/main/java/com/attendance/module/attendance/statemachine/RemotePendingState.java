package com.attendance.module.attendance.statemachine;

import com.attendance.enums.AttendanceLifecycleState;

/**
 * Concrete State: Đang có yêu cầu làm việc từ xa chờ phê duyệt (Remote Pending, chưa check-out).
 * Chặn Check-in lại tại văn phòng nhưng CHO PHÉP Check-out từ xa cuối ca để không mất giờ ra ca
 * nếu quản lý duyệt muộn sang ngày hôm sau.
 */
public class RemotePendingState extends AttendanceState {

    @Override
    public AttendanceLifecycleState getLifecycleState() {
        return AttendanceLifecycleState.REMOTE_PENDING;
    }

    @Override
    public boolean canCheckOut() {
        return false;
    }

    @Override
    public boolean canSubmitRemoteCheckOut() {
        return true;
    }
}
