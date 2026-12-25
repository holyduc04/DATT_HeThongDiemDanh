package com.attendance.enums;

import com.attendance.module.attendance.statemachine.AwaitingCheckInState;
import com.attendance.module.attendance.statemachine.InShiftState;
import com.attendance.module.attendance.statemachine.RemoteInShiftState;
import com.attendance.module.attendance.statemachine.RemotePendingState;
import com.attendance.module.attendance.statemachine.ShiftCompletedState;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Danh mục chuẩn hóa các Trạng thái trong State Machine Điểm danh.
 * Đồng bộ 1-1 với State Pattern ở Frontend:
 * AwaitingCheckInState, InShiftState, ShiftCompletedState, RemotePendingState, RemoteInShiftState
 */
public enum AttendanceLifecycleState {
    AWAITING_CHECK_IN("Chưa vào ca"),
    IN_SHIFT("Đang trong ca"),
    SHIFT_COMPLETED("Hoàn thành ca"),
    REMOTE_PENDING("Chờ duyệt từ xa"),
    REMOTE_PENDING_COMPLETED("Chờ duyệt từ xa (Đã ra ca)"),
    REMOTE_IN_SHIFT("Làm việc từ xa"),
    REMOTE_CHECKOUT_PENDING("Chờ duyệt ra ca từ xa");

    private final String description;

    AttendanceLifecycleState(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }

    @JsonValue
    public String getCode() {
        return this.name();
    }
}
