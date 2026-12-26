package com.attendance.module.leave.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Captures verified overtime on its actual calendar date and clock band. */
@Service
@RequiredArgsConstructor
public class OvertimeSnapshotService {
    private final OvertimePolicyService policyService;
    private final JdbcTemplate jdbc;

    public record Slice(Long userId, LocalDate workDate, LocalDate anchorDate,
                        Long leaveRequestId, Long attendanceId,
                        LocalDateTime startAt, LocalDateTime endAt, int minutes,
                        String dayType, String timeBand, long policyId) { }

    private record OtEntry(EmployeeRequest request, Long otShiftId, LocalDateTime startAt, LocalDateTime endAt) { }

    public List<Slice> capture(LocalDate first, LocalDate last,
                               List<Attendance> attendances, List<EmployeeRequest> requests) {
        List<Slice> captured = new ArrayList<>();
        for (Attendance attendance : attendances) {
            if (attendance.getDate() == null || attendance.getUser() == null) continue;
            int storedMinutes = attendance.getOvertimeMinutes() == null ? 0 : attendance.getOvertimeMinutes();
            LocalDate anchor = attendance.getDate().toLocalDate();
            List<OtEntry> approved = requests.stream()
                    .filter(r -> r.getStatus() == ApprovalStatus.APPROVED
                            && r.getRequestType() == EmployeeRequestType.OVERTIME
                            && r.getUser().getId().equals(attendance.getUser().getId())
                            && r.getStartDate().toLocalDate().equals(anchor))
                    .map(r -> {
                        EmployeeRequestPayload.LeavePayload lp = EmployeeRequestPayload.parseLeave(r.getPayloadJson());
                        return new OtEntry(r, lp.otShiftId(), lp.otStartLocalDateTime(), lp.otEndLocalDateTime());
                    })
                    .filter(e -> attendance.getShift() != null
                            && attendance.getShift().getId().equals(e.otShiftId))
                    .sorted(Comparator.comparing(e -> e.startAt,
                            Comparator.nullsFirst(Comparator.naturalOrder())))
                    .toList();
            if (storedMinutes == 0 && approved.isEmpty()) continue;
            if (attendance.getCheckInTime() == null || attendance.getCheckOutTime() == null
                    || attendance.getShift() == null || attendance.getWorkedMinutes() == null
                    || storedMinutes < 0 || storedMinutes > attendance.getWorkedMinutes()) {
                throw invalid("Giờ chấm công tăng ca chưa được đối soát ngày " + anchor);
            }
            LocalDateTime checkIn = attendance.getCheckInTime().toLocalDateTime();
            LocalDateTime checkOut = attendance.getCheckOutTime().toLocalDateTime();
            if (!checkOut.isAfter(checkIn)) throw invalid("Khoảng chấm công tăng ca không hợp lệ ngày " + anchor);
            int sourceMinutes = 0;
            int segmentedMinutes = 0;
            boolean carriesIntoPeriod = false;
            LocalDateTime previousEnd = null;
            for (OtEntry entry : approved) {
                if (entry.startAt == null || entry.endAt == null
                        || !entry.endAt.isAfter(entry.startAt)) {
                    throw invalid("Đơn tăng ca thiếu khoảng giờ xác thực ngày " + anchor);
                }
                LocalDateTime start = checkIn.isAfter(entry.startAt) ? checkIn : entry.startAt;
                LocalDateTime end = checkOut.isBefore(entry.endAt) ? checkOut : entry.endAt;
                if (!end.isAfter(start)) continue;
                if (previousEnd != null && start.isBefore(previousEnd)) {
                    throw invalid("Các đơn tăng ca đã duyệt bị chồng giờ ngày " + anchor);
                }
                previousEnd = end;
                sourceMinutes += Math.toIntExact(Duration.between(start, end).toMinutes());
                while (start.isBefore(end)) {
                    LocalDate date = start.toLocalDate();
                    boolean night = start.toLocalTime().isBefore(LocalTime.of(6, 0))
                            || !start.toLocalTime().isBefore(LocalTime.of(22, 0));
                    LocalDateTime bandEnd = night
                            ? start.toLocalTime().isBefore(LocalTime.of(6, 0))
                                ? date.atTime(6, 0) : date.plusDays(1).atStartOfDay()
                            : date.atTime(22, 0);
                    LocalDateTime sliceEnd = end.isBefore(bandEnd) ? end : bandEnd;
                    int minutes = Math.toIntExact(Duration.between(start, sliceEnd).toMinutes());
                    if (minutes <= 0) throw invalid("Phân đoạn tăng ca không có phút hợp lệ ngày " + date);
                    segmentedMinutes += minutes;
                    if (!date.isBefore(first) && !date.isAfter(last)) {
                        if (anchor.isBefore(first)) carriesIntoPeriod = true;
                        String band = night ? "NIGHT" : "DAY";
                        OvertimePolicyService.Rate rate = policyService.resolve(attendance.getUser(), date, band);
                        captured.add(new Slice(attendance.getUser().getId(), date, anchor,
                                entry.request.getId(), attendance.getId(), start, sliceEnd, minutes,
                                rate.dayType(), band, rate.id()));
                    }
                    start = sliceEnd;
                }
            }
            if (sourceMinutes != storedMinutes) {
                throw invalid("Phút OT chấm công không khớp đơn đã duyệt ngày " + anchor);
            }
            if (segmentedMinutes != sourceMinutes) {
                throw invalid("Giờ chấm công có giây lẻ qua ranh giới OT; cần đối soát về phút trước khi khóa công ngày " + anchor);
            }
            if (carriesIntoPeriod) {
                Integer oldAnchoredMinutes = jdbc.queryForObject("""
                        SELECT COUNT(*) FROM timesheet_daily_lines
                        WHERE user_id = ? AND work_date = ? AND overtime_hours > 0
                        """, Integer.class, attendance.getUser().getId(), anchor);
                Integer priorSlices = jdbc.queryForObject("""
                        SELECT COUNT(*) FROM timesheet_overtime_segments
                        WHERE attendance_id = ? AND work_date = ?
                        """, Integer.class, attendance.getId(), anchor);
                if (oldAnchoredMinutes != null && oldAnchoredMinutes > 0
                        && (priorSlices == null || priorSlices == 0)) {
                    throw invalid("Tăng ca qua tháng đã được ghi toàn bộ vào bảng công cũ; cần đối soát trước khi khóa kỳ mới");
                }
            }
        }
        captured.sort(Comparator.comparing(Slice::userId).thenComparing(Slice::startAt));
        return captured;
    }

    public void save(Long periodId, int revision, List<Slice> slices) {
        if (slices == null || slices.isEmpty()) return;
        String sql = """
                INSERT INTO timesheet_overtime_segments
                  (period_id, revision_number, user_id, work_date, source_anchor_date,
                   leave_request_id, attendance_id, segment_start_at, segment_end_at,
                   overtime_minutes, day_type, time_band, policy_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        List<Object[]> batch = new ArrayList<>(slices.size());
        for (Slice slice : slices) {
            batch.add(new Object[]{
                    periodId, revision, slice.userId(), slice.workDate(), slice.anchorDate(),
                    slice.leaveRequestId(), slice.attendanceId(), slice.startAt(), slice.endAt(),
                    slice.minutes(), slice.dayType(), slice.timeBand(), slice.policyId()
            });
        }
        if (jdbc.getDataSource() != null) {
            jdbc.batchUpdate(sql, batch);
        } else {
            for (Object[] args : batch) {
                jdbc.update(sql, args);
            }
        }
    }

    private AppException invalid(String message) {
        return new AppException(ErrorCode.VAL_INVALID_INPUT, message);
    }
}
