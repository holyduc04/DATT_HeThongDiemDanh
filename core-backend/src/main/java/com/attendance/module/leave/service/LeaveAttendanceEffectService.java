package com.attendance.module.leave.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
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
    public void record(EmployeeRequest leave, Attendance attendance, boolean createdForLeave,
                       AttendanceStatus previousStatus, String previousNote) {
        attendanceRepository.saveAndFlush(attendance);
        EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        EmployeeRequestPayload.AttendanceEffectItem item = new EmployeeRequestPayload.AttendanceEffectItem(
                attendance.getId(),
                createdForLeave,
                previousStatus == null ? null : previousStatus.name(),
                previousNote,
                attendance.getNote()
        );
        leave.setPayloadJson(EmployeeRequestPayload.toJson(payload.withAddedEffect(item)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reverse(EmployeeRequest leave) {
        List<EmployeeRequestPayload.AttendanceEffectItem> effects =
                EmployeeRequestPayload.parseLeave(leave.getPayloadJson()).safeAttendanceEffects();
        for (EmployeeRequestPayload.AttendanceEffectItem effect : effects) {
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
