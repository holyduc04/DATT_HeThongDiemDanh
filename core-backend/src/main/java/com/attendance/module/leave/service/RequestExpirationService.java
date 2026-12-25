package com.attendance.module.leave.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.system.recovery.RecoveryTask;
import com.attendance.module.system.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Tự động chuyển trạng thái EXPIRED cho các đơn PENDING không còn hiệu lực:
 * - SHIFT_CHANGE: quá giờ bắt đầu ca nguồn (hoặc hết ngày startDate nếu không có giờ ca).
 * - OVERTIME: quá giờ kết thúc khung OT (otEndAt, hoặc hết ngày endDate).
 * - LEAVE: toàn bộ các ngày xin nghỉ trong đơn đã có chấm công đi làm thực tế (tránh treo đơn xung đột không thể duyệt và chặn khóa kỳ công).
 * Không tự động hủy đơn LEAVE khi chưa có chấm công đi làm, và không tự động hủy ATTENDANCE_CORRECTION.
 */
@Slf4j
@Service
@Order(55)
@RequiredArgsConstructor
public class RequestExpirationService implements RecoveryTask {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String SHIFT_EXPIRED_REASON =
            "Hệ thống tự động hết hạn do đã quá giờ bắt đầu ca đổi nhưng đơn chưa được phê duyệt.";
    private static final String OT_EXPIRED_REASON =
            "Hệ thống tự động hết hạn do đã quá khung giờ làm thêm (OT) nhưng đơn chưa được phê duyệt.";

    private final EmployeeRequestRepository employeeRequestRepository;
    private final ShiftRepository shiftRepository;
    private final AuditLogService auditLogService;

    @Autowired(required = false)
    private AttendanceRepository attendanceRepository;

    @Override
    public String taskName() {
        return "request-auto-expiration";
    }

    @Override
    @Transactional
    public void recover() {
        int expired = expireOverdueRequests(LocalDateTime.now());
        if (expired > 0) {
            log.info("[REQUEST_EXPIRATION] Recovery đã chuyển {} đơn quá hạn/xung đột công sang EXPIRED.", expired);
        }
    }

    @Scheduled(fixedDelayString = "${attendance.request.expiration-check-ms:900000}")
    @Transactional
    public void scheduledExpire() {
        int expired = expireOverdueRequests(LocalDateTime.now());
        if (expired > 0) {
            log.info("[REQUEST_EXPIRATION] Scheduled job đã chuyển {} đơn quá hạn/xung đột công sang EXPIRED.", expired);
        }
    }

    @Transactional
    public int expireOverdueRequests(LocalDateTime now) {
        LocalDateTime referenceTime = now != null ? now : LocalDateTime.now();
        int count = 0;

        List<EmployeeRequest> pendingShiftChanges = employeeRequestRepository
                .findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING);
        for (EmployeeRequest req : pendingShiftChanges) {
            LocalDateTime deadline = resolveShiftChangeDeadline(req);
            if (deadline != null && !referenceTime.isBefore(deadline)) {
                EmployeeRequestPayload.ShiftChangePayload payload =
                        EmployeeRequestPayload.parseShiftChange(req.getPayloadJson());
                req.setStatus(ApprovalStatus.EXPIRED);
                req.setPayloadJson(EmployeeRequestPayload.toJson(payload.withRejection(null, SHIFT_EXPIRED_REASON)));
                employeeRequestRepository.save(req);

                if (auditLogService != null) {
                    auditLogService.record("AUTO_EXPIRE_SHIFT_CHANGE", "ShiftChangeRequest", req.getId(),
                            "SYSTEM", ApprovalStatus.PENDING.value(), ApprovalStatus.EXPIRED.value());
                }
                count++;
            }
        }

        List<EmployeeRequest> pendingOvertimes = employeeRequestRepository
                .findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING);
        for (EmployeeRequest req : pendingOvertimes) {
            LocalDateTime deadline = resolveOvertimeDeadline(req);
            if (deadline != null && !referenceTime.isBefore(deadline)) {
                EmployeeRequestPayload.LeavePayload payload =
                        EmployeeRequestPayload.parseLeave(req.getPayloadJson());
                req.setStatus(ApprovalStatus.EXPIRED);
                req.setPayloadJson(EmployeeRequestPayload.toJson(payload.withApprovalDecision(false, OT_EXPIRED_REASON)));
                employeeRequestRepository.save(req);

                if (auditLogService != null) {
                    auditLogService.record("AUTO_EXPIRE_OVERTIME", "LeaveRequest", req.getId(),
                            "SYSTEM", ApprovalStatus.PENDING.value(), ApprovalStatus.EXPIRED.value());
                }
                count++;
            }
        }

        count += expireAttendedPendingLeaves();

        return count;
    }

    /**
     * Quét tất cả đơn xin nghỉ PENDING mà toàn bộ ngày xin nghỉ đã có chấm công đi làm thực tế.
     */
    @Transactional
    public int expireAttendedPendingLeaves() {
        if (attendanceRepository == null) {
            return 0;
        }
        List<EmployeeRequest> pendingLeaves = employeeRequestRepository
                .findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType.LEAVE, ApprovalStatus.PENDING);
        int count = 0;
        for (EmployeeRequest req : pendingLeaves) {
            if (tryExpireIfAllDaysAttended(req)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Kích hoạt ngay khi nhân viên chấm công vào ca (hoặc được duyệt check-in từ xa):
     * nếu có đơn xin nghỉ PENDING bao phủ ngày làm việc này và toàn bộ ngày trong đơn đã có công thực tế,
     * tự động chuyển đơn sang EXPIRED và ghi chú rõ không cho duyệt/hủy.
     */
    @Transactional
    public int expireAttendedPendingLeavesForUserDate(Long userId, LocalDate workDate) {
        if (userId == null || workDate == null || attendanceRepository == null) {
            return 0;
        }
        Date sqlDate = Date.valueOf(workDate);
        List<EmployeeRequest> overlapping = employeeRequestRepository
                .findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        EmployeeRequestType.LEAVE, userId, List.of(ApprovalStatus.PENDING), sqlDate, sqlDate);
        int count = 0;
        for (EmployeeRequest req : overlapping) {
            if (tryExpireIfAllDaysAttended(req)) {
                count++;
            }
        }
        return count;
    }

    private boolean tryExpireIfAllDaysAttended(EmployeeRequest req) {
        if (req == null
                || req.getRequestType() != EmployeeRequestType.LEAVE
                || req.getStatus() != ApprovalStatus.PENDING
                || req.getUser() == null
                || req.getUser().getId() == null
                || attendanceRepository == null) {
            return false;
        }
        List<LocalDate> coveredDates = resolveLeaveCoveredDates(req);
        if (coveredDates.isEmpty()) {
            return false;
        }
        Long userId = req.getUser().getId();
        for (LocalDate day : coveredDates) {
            List<Attendance> dayAttendances = attendanceRepository.findByDateAndUserId(Date.valueOf(day), userId);
            boolean hasRealAttendance = dayAttendances != null && dayAttendances.stream()
                    .anyMatch(this::isConfirmedWorkAttendance);
            if (!hasRealAttendance) {
                return false;
            }
        }

        String formattedDates = coveredDates.stream()
                .map(d -> d.format(DATE_FMT))
                .collect(Collectors.joining(", "));
        String note = "Đơn hết hiệu lực do nhân viên đã chấm công đi làm ngày " + formattedDates
                + ". Không thể duyệt hoặc hủy; công và lương được tính theo dữ liệu chấm công thực tế.";

        EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(req.getPayloadJson());
        req.setStatus(ApprovalStatus.EXPIRED);
        req.setPayloadJson(EmployeeRequestPayload.toJson(payload.withApprovalDecision(false, note)));
        employeeRequestRepository.save(req);

        if (auditLogService != null) {
            auditLogService.record("AUTO_EXPIRE_ATTENDED_LEAVE", "LeaveRequest", req.getId(),
                    "SYSTEM", ApprovalStatus.PENDING.value(), ApprovalStatus.EXPIRED.value());
        }
        log.info("[REQUEST_EXPIRATION] Tự động chuyển đơn nghỉ #{} (userId={}) sang EXPIRED do đã chấm công ngày {}.",
                req.getId(), userId, formattedDates);
        return true;
    }

    private List<LocalDate> resolveLeaveCoveredDates(EmployeeRequest req) {
        List<LeaveRequestDay> days = req.getDays();
        if (days != null && !days.isEmpty()) {
            List<LocalDate> counted = days.stream()
                    .filter(d -> d.getLeaveDate() != null && !Boolean.FALSE.equals(d.getCountsAgainstPeriod()))
                    .map(LeaveRequestDay::getLeaveDate)
                    .distinct()
                    .sorted(Comparator.naturalOrder())
                    .toList();
            if (!counted.isEmpty()) {
                return counted;
            }
            return days.stream()
                    .filter(d -> d.getLeaveDate() != null)
                    .map(LeaveRequestDay::getLeaveDate)
                    .distinct()
                    .sorted(Comparator.naturalOrder())
                    .toList();
        }
        if (req.getStartDate() == null) {
            return List.of();
        }
        LocalDate start = req.getStartDate().toLocalDate();
        LocalDate end = req.getEndDate() != null ? req.getEndDate().toLocalDate() : start;
        if (end.isBefore(start)) {
            return List.of(start);
        }
        List<LocalDate> dates = new ArrayList<>();
        LocalDate cur = start;
        while (!cur.isAfter(end)) {
            dates.add(cur);
            cur = cur.plusDays(1);
        }
        return dates;
    }

    private boolean isConfirmedWorkAttendance(Attendance att) {
        if (att == null || att.getCheckInTime() == null || att.getStatus() == null) {
            return false;
        }
        AttendanceStatus st = att.getStatus();
        return st != AttendanceStatus.ABSENT
                && st != AttendanceStatus.REJECTED
                && st != AttendanceStatus.APPROVED_LEAVE
                && st != AttendanceStatus.PENDING_REMOTE;
    }

    public LocalDateTime resolveShiftChangeDeadline(EmployeeRequest req) {
        if (req == null || req.getStartDate() == null) {
            return null;
        }
        LocalDate targetDate = req.getStartDate().toLocalDate();
        EmployeeRequestPayload.ShiftChangePayload payload =
                EmployeeRequestPayload.parseShiftChange(req.getPayloadJson());
        Long shiftId = payload.currentShiftId() != null ? payload.currentShiftId() : payload.requestedShiftId();
        if (shiftId != null && shiftRepository != null) {
            Shift shift = shiftRepository.findById(shiftId).orElse(null);
            if (shift != null && shift.getStartTime() != null) {
                return LocalDateTime.of(targetDate, shift.getStartTime());
            }
        }
        return LocalDateTime.of(targetDate, LocalTime.of(23, 59, 59));
    }

    public LocalDateTime resolveOvertimeDeadline(EmployeeRequest req) {
        if (req == null) {
            return null;
        }
        EmployeeRequestPayload.LeavePayload payload =
                EmployeeRequestPayload.parseLeave(req.getPayloadJson());
        LocalDateTime otEnd = payload.otEndLocalDateTime();
        if (otEnd != null) {
            return otEnd;
        }
        LocalDate endDate = req.getEndDate() != null
                ? req.getEndDate().toLocalDate()
                : (req.getStartDate() != null ? req.getStartDate().toLocalDate() : null);
        return endDate != null ? LocalDateTime.of(endDate, LocalTime.of(23, 59, 59)) : null;
    }
}
