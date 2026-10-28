package com.attendance.module.attendance.statemachine;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.auth.model.User;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

/**
 * Ngữ cảnh thực thi State Machine của luồng Điểm danh.
 * Chứa User hiện tại, bản ghi Attendance (nếu có), và State hiện tại.
 */
@Getter
@Setter
@Builder
public class AttendanceContext {
    private User user;
    private Attendance attendance;
    private AttendanceState currentState;

    public void transitionTo(AttendanceState nextState) {
        this.currentState = nextState;
    }
}
