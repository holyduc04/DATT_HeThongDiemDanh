package com.attendance.module.attendance.statemachine;

import com.attendance.enums.AttendanceLifecycleState;

/**
 * Concrete State: Đã chấm công vào & ra ca từ xa nhưng đơn làm việc từ xa vẫn đang chờ Quản lý duyệt.
 * Bảo toàn đủ checkInTime + checkOutTime để khi quản lý duyệt (kể cả qua ngày) vẫn tính đủ công & lương.
 */
public class RemotePendingCompletedState extends AttendanceState {

    @Override
    public AttendanceLifecycleState getLifecycleState() {
        return AttendanceLifecycleState.REMOTE_PENDING_COMPLETED;
    }
}
