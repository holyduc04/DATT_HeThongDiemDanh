package com.attendance.module.attendance.statemachine;

import com.attendance.enums.AttendanceLifecycleState;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.attendance.model.Attendance;

/**
 * Abstract Base Class cho mẫu thiết kế GoF State Pattern ở Backend.
 * Định nghĩa hợp đồng và hành vi bảo vệ mặc định (Local Guard).
 * Nếu State con không ghi đè một hành vi nào đó, mặc định sẽ ném lỗi INVALID_ATTENDANCE_STATE.
 */
public abstract class AttendanceState {

    /**
     * Trả về loại trạng thái tương ứng trong AttendanceLifecycleState
     */
    public abstract AttendanceLifecycleState getLifecycleState();

    /**
     * Xử lý sự kiện Check-in (Vào ca tại văn phòng bằng nhận diện khuôn mặt)
     */
    public Attendance handleCheckIn(AttendanceContext context, Object payload) {
        throw new AppException(
                ErrorCode.INVALID_ATTENDANCE_STATE,
                String.format("Không thể Check-in khi đang ở trạng thái: %s", getLifecycleState().getDescription())
        );
    }

    /**
     * Xử lý sự kiện Check-out (Tan ca tại văn phòng bằng nhận diện khuôn mặt)
     */
    public Attendance handleCheckOut(AttendanceContext context, Object payload) {
        throw new AppException(
                ErrorCode.INVALID_ATTENDANCE_STATE,
                String.format("Không thể Check-out khi đang ở trạng thái: %s", getLifecycleState().getDescription())
        );
    }

    /**
     * Xử lý sự kiện Gửi yêu cầu làm từ xa (Remote Request)
     */
    public Attendance handleRemoteSubmit(AttendanceContext context, String reason) {
        throw new AppException(
                ErrorCode.INVALID_ATTENDANCE_STATE,
                String.format("Không thể gửi yêu cầu làm việc từ xa khi đang ở trạng thái: %s", getLifecycleState().getDescription())
        );
    }

    /**
     * Kiểm tra nhanh xem hành động có được phép trong State này hay không
     */
    public boolean canCheckIn() {
        return false;
    }

    public boolean canCheckOut() {
        return false;
    }

    public boolean canSubmitRemote() {
        return false;
    }

    public boolean canSubmitRemoteCheckOut() {
        return false;
    }
}
