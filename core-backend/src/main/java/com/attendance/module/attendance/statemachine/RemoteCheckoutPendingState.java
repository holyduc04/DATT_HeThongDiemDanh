package com.attendance.module.attendance.statemachine;

import com.attendance.enums.AttendanceLifecycleState;

/**
 * Concrete State: Đã Check-in hợp lệ tại văn phòng (Face + GPS) và đã gửi yêu cầu Check-out từ xa,
 * đang chờ Quản lý phê duyệt giờ ra ca từ xa.
 */
public class RemoteCheckoutPendingState extends AttendanceState {

    @Override
    public AttendanceLifecycleState getLifecycleState() {
        return AttendanceLifecycleState.REMOTE_CHECKOUT_PENDING;
    }
}
