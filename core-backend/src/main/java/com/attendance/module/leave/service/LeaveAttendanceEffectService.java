package com.attendance.module.leave.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class LeaveAttendanceEffectService {
    private final JdbcTemplate jdbc;
    private final AttendanceRepository attendanceRepository;

    public record Effect(Long attendanceId, boolean createdForLeave, String previousStatus,
                         String previousNote, String appliedNote) { }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long leaveId, Attendance attendance, boolean createdForLeave,
                       AttendanceStatus previousStatus, String previousNote) {
        attendanceRepository.saveAndFlush(attendance);
        jdbc.update("""
                INSERT INTO leave_approval_attendance_effects
                    (leave_request_id, attendance_id, created_for_leave, previous_status, previous_note, applied_note)
                VALUES (?, ?, ?, ?, ?, ?)
                """, leaveId, attendance.getId(), createdForLeave,
                previousStatus == null ? null : previousStatus.name(), previousNote, attendance.getNote());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reverse(Long leaveId) {
        List<Effect> effects = jdbc.query("""
                SELECT attendance_id, created_for_leave, previous_status, previous_note, applied_note
                FROM leave_approval_attendance_effects WHERE leave_request_id = ? ORDER BY id
                """, (rs, rowNum) -> new Effect(rs.getLong("attendance_id"),
                        rs.getBoolean("created_for_leave"), rs.getString("previous_status"),
                        rs.getString("previous_note"), rs.getString("applied_note")), leaveId);
        for (Effect effect : effects) {
            jdbc.queryForObject("SELECT id FROM attendances WHERE id = ? FOR UPDATE",
                    Long.class, effect.attendanceId());
            Attendance attendance = attendanceRepository.findById(effect.attendanceId())
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                            "Bản chấm công gắn với đơn đã thay đổi; cần HR xử lý điều chỉnh công"));
            if (attendance.getStatus() != AttendanceStatus.APPROVED_LEAVE
                    || !Objects.equals(attendance.getNote(), effect.appliedNote())
                    || attendance.getCheckInTime() != null || attendance.getCheckOutTime() != null) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Bản chấm công đã thay đổi sau duyệt; cần HR xử lý điều chỉnh công trước khi hủy đơn");
            }
            // A newly created leave row becomes an absence, preserving an audit-visible row.
            attendance.setStatus(effect.createdForLeave() ? AttendanceStatus.ABSENT
                    : AttendanceStatus.valueOf(effect.previousStatus()));
            attendance.setNote(effect.createdForLeave() ? null : effect.previousNote());
            attendanceRepository.save(attendance);
        }
    }
}
