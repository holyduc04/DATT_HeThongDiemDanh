package com.attendance.module.attendance.statemachine;

import com.attendance.module.schedule.repository.UserShiftScheduleRepository;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.User;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.AttendanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.util.Optional;

/**
 * Factory khởi tạo và khôi phục Trạng thái (Reconstitute State) từ Database.
 * Ánh xạ chuẩn xác dữ liệu DB thành Concrete State Object.
 */
@Component
@RequiredArgsConstructor
public class AttendanceStateFactory {

    private final AttendanceService attendanceService;
    private final AttendanceRepository attendanceRepository;
    private final com.attendance.module.schedule.repository.UserShiftScheduleRepository scheduleRepository;

    /**
     * Khởi tạo Ngữ cảnh và Trạng thái hiện tại của User trong ngày hôm nay.
     */
    public AttendanceContext createContextForUser(User user) {
        Date today = new Date(System.currentTimeMillis());

        // 1. Kiểm tra xem có ca làm nào đang mở check-in chưa check-out không (kể cả ca đêm bắt đầu từ hôm trước)
        Optional<Attendance> activeOpt = attendanceRepository.findActiveCheckInForCheckOut(user.getId())
                .or(() -> attendanceRepository.findPendingRemoteCheckInForCheckOut(user.getId()));
        Attendance attendance = activeOpt.orElse(null);
        AttendanceState state;
        if (attendance != null) {
            state = resolveState(attendance);
        } else {
            var records = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(user.getId(), today);
            var schedules = scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(user.getId(), today);
            var otShifts = attendanceService != null ? attendanceService.findApprovedOvertimeShifts(user, today) : java.util.List.<com.attendance.module.schedule.model.Shift>of();
            java.util.Set<Long> eligibleShiftIds = new java.util.LinkedHashSet<>();
            if (schedules != null) {
                schedules.stream()
                        .map(s -> s.getShift() != null ? s.getShift().getId() : null)
                        .filter(java.util.Objects::nonNull)
                        .forEach(eligibleShiftIds::add);
            }
            if (otShifts != null) {
                otShifts.stream()
                        .map(com.attendance.module.schedule.model.Shift::getId)
                        .filter(java.util.Objects::nonNull)
                        .forEach(eligibleShiftIds::add);
            }
            Attendance pending = records.stream()
                    .filter(record -> record.getStatus() == AttendanceStatus.PENDING_REMOTE
                            || record.getStatus() == AttendanceStatus.PENDING_REMOTE_CHECKOUT)
                    .findFirst().orElse(null);
            if (eligibleShiftIds.stream().anyMatch(shiftId -> records.stream()
                    .noneMatch(record -> record.getShift() != null
                            && shiftId.equals(record.getShift().getId())
                            && record.getStatus() != AttendanceStatus.REJECTED))) {
                attendance = null;
                state = new AwaitingCheckInState(attendanceService);
            } else if (pending != null) {
                attendance = pending;
                state = resolveState(pending);
            } else {
                attendance = records.stream().findFirst().orElse(null);
                state = resolveState(attendance);
            }
        }

        return AttendanceContext.builder()
                .user(user)
                .attendance(attendance)
                .currentState(state)
                .build();
    }

    /**
     * Xác định Concrete State dựa trên bản ghi Attendance
     */
    public AttendanceState resolveState(Attendance attendance) {
        if (attendance == null) {
            return new AwaitingCheckInState(attendanceService);
        }

        AttendanceStatus status = attendance.getStatus();

        // 1. Nếu đang chờ duyệt check-out từ xa (đã check-in VP, gửi ra ca từ xa)
        if (status == AttendanceStatus.PENDING_REMOTE_CHECKOUT) {
            return new RemoteCheckoutPendingState();
        }

        // 2. Nếu đang chờ duyệt từ xa (vào ca từ xa)
        if (status == AttendanceStatus.PENDING_REMOTE) {
            if (attendance.getCheckOutTime() != null) {
                return new RemotePendingCompletedState();
            }
            return new RemotePendingState();
        }

        // 2. Nếu là ca làm từ xa đã duyệt
        if (status == AttendanceStatus.REMOTE) {
            if (attendance.getCheckOutTime() != null) {
                return new ShiftCompletedState();
            }
            return new RemoteInShiftState(attendanceService);
        }

        // 3. Nếu là ca bị từ chối đơn từ xa, cho phép check-in lại bằng camera
        if (status == AttendanceStatus.REJECTED) {
            return new AwaitingCheckInState(attendanceService);
        }

        // 4. Ca làm việc tại văn phòng:
        if (attendance.getCheckInTime() != null && attendance.getCheckOutTime() != null) {
            return new ShiftCompletedState();
        }

        if (attendance.getCheckInTime() != null && attendance.getCheckOutTime() == null) {
            return new InShiftState(attendanceService);
        }

        // Mặc định
        return new AwaitingCheckInState(attendanceService);
    }
}
