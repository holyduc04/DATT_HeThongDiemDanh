package com.attendance.module.attendance.service;

import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.leave.service.RequestExpirationService;
import com.attendance.module.system.service.FileStorageService;
import com.attendance.module.system.service.SystemMetadataService;

import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.AttendanceVerifyMethod;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceLog;
import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.User;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.repository.AttendanceLogRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;

@Service
@RequiredArgsConstructor
public class AttendanceService {

    private final AttendanceRepository attendanceRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final UserShiftScheduleRepository userShiftScheduleRepository;
    private final ShiftRepository shiftRepository;
    private final EmployeeRequestRepository employeeRequestRepository;
    private final OvertimePolicyService overtimePolicyService;
    private final FileStorageService fileStorageService;
    private final SystemMetadataService systemMetadataService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private EffectiveDayRuleService effectiveDayRuleService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private RequestExpirationService requestExpirationService;

    @Value("${attendance.policy.grace-period-minutes:5}")
    private int gracePeriodMinutes;

    public int getEffectiveGracePeriodMinutes() {
        if (systemMetadataService != null) {
            return systemMetadataService.getIntConfig("attendance_grace_period_late_minutes", gracePeriodMinutes);
        }
        return gracePeriodMinutes;
    }

    public Shift getEffectiveShift(User user, Date date) {
        return getScheduledShift(user, date, null);
    }

    public Shift getScheduledShift(User user, Date date, Long shiftId) {
        List<UserShiftSchedule> schedules = userShiftScheduleRepository
                .findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(user.getId(), date);
        Map<Long, Shift> eligibleShifts = new LinkedHashMap<>();
        for (UserShiftSchedule schedule : schedules) {
            if (schedule.getShift() != null && schedule.getShift().getId() != null) {
                eligibleShifts.putIfAbsent(schedule.getShift().getId(), schedule.getShift());
            }
        }
        for (Shift otShift : findApprovedOvertimeShifts(user, date)) {
            if (otShift.getId() != null) {
                eligibleShifts.putIfAbsent(otShift.getId(), otShift);
            }
        }
        if (eligibleShifts.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Bạn chưa được phân ca cho ngày này.");
        }
        if (shiftId != null) {
            Shift matched = eligibleShifts.get(shiftId);
            if (matched != null) {
                return matched;
            }
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Ca được chọn không nằm trong lịch làm việc của bạn.");
        }
        if (eligibleShifts.size() == 1) {
            return eligibleShifts.values().iterator().next();
        }
        List<Attendance> existing = attendanceRepository != null
                ? attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(user.getId(), date)
                : List.of();
        List<Shift> pendingShifts = eligibleShifts.values().stream()
                .filter(shift -> existing.stream().noneMatch(record ->
                        record.getShift() != null
                                && java.util.Objects.equals(record.getShift().getId(), shift.getId())
                                && record.getStatus() != AttendanceStatus.REJECTED))
                .toList();
        if (pendingShifts.size() == 1) {
            return pendingShifts.get(0);
        }
        LocalDateTime now = LocalDateTime.now();
        List<Shift> inWindowShifts = (pendingShifts.isEmpty() ? new ArrayList<>(eligibleShifts.values()) : pendingShifts)
                .stream()
                .filter(shift -> !isOutsideShiftCheckInWindow(shift, user, now, date))
                .toList();
        if (inWindowShifts.size() == 1) {
            return inWindowShifts.get(0);
        }
        throw new AppException(ErrorCode.VALIDATION_FAILED, "Ngày này có nhiều ca; vui lòng chọn ca cần chấm công.");
    }

    public record AttendanceApplyResult(Attendance attendance, AttendanceLog attendanceLog) {}

    public record CheckInWindowStatus(boolean outsideShiftWindow, String message, Shift referenceShift) {}

    private EffectiveDayRuleService.EffectiveDayRule resolveDayRule(User user, Date workDate, Shift shift) {
        if (effectiveDayRuleService == null || workDate == null) {
            return null;
        }
        if (user != null && user.getId() != null && shift != null && shift.getId() != null
                && userShiftScheduleRepository != null) {
            var scheduleOpt = userShiftScheduleRepository.findByUserIdAndScheduleDateAndShiftId(
                    user.getId(), workDate, shift.getId());
            if (scheduleOpt.isPresent()) {
                return effectiveDayRuleService.resolveForSchedule(user, workDate.toLocalDate(), scheduleOpt.get());
            }
        }
        return effectiveDayRuleService.resolve(user, workDate.toLocalDate(), shift);
    }

    public boolean isRemoteWithoutGpsAllowed(User user, LocalDate date, Shift shift) {
        if (effectiveDayRuleService == null || user == null || date == null) {
            return false;
        }
        return effectiveDayRuleService.resolve(user, date, shift).allowRemoteWithoutGps();
    }

    public boolean isOutsideShiftCheckInWindow(Shift shift, User user, LocalDateTime capturedAt, Date workDate) {
        if (shift == null || shift.getStartTime() == null || shift.getEndTime() == null) {
            return false;
        }
        LocalDateTime effectiveTime = capturedAt != null ? capturedAt : LocalDateTime.now();
        LocalTime checkInTime = effectiveTime.toLocalTime();
        LocalTime workingStart = shift.getStartTime();
        LocalTime workingEnd = shift.getEndTime();
        EffectiveDayRuleService.EffectiveDayRule rule = resolveDayRule(user, workDate, shift);
        if (rule != null && rule.isWorkingDay() && rule.effectiveStart() != null && rule.effectiveEnd() != null) {
            workingStart = rule.effectiveStart();
            workingEnd = rule.effectiveEnd();
        }
        boolean isOvernight = workingEnd.isBefore(workingStart);
        boolean pastShiftEnd = isOvernight
                ? (checkInTime.isAfter(workingEnd) && checkInTime.isBefore(workingStart))
                : checkInTime.isAfter(workingEnd);
        if (!pastShiftEnd) {
            return false;
        }
        if (hasActiveApprovedOvertime(shift, user, workDate, effectiveTime)) {
            return false;
        }
        return true;
    }

    public void assertWithinCheckInWindow(Shift shift, User user, LocalDateTime capturedAt, Date workDate) {
        if (isOutsideShiftCheckInWindow(shift, user, capturedAt, workDate)) {
            throw new AppException(ErrorCode.OUTSIDE_SHIFT_TIME, formatOutsideShiftMessage(shift));
        }
    }

    public CheckInWindowStatus evaluateTodayCheckInWindow(User user, LocalDateTime now) {
        if (user == null || user.getId() == null || userShiftScheduleRepository == null) {
            return new CheckInWindowStatus(false, null, null);
        }
        LocalDateTime effectiveNow = now != null ? now : LocalDateTime.now();
        Date today = Date.valueOf(effectiveNow.toLocalDate());
        List<UserShiftSchedule> schedules = userShiftScheduleRepository
                .findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(user.getId(), today);
        Map<Long, Shift> candidateShifts = new LinkedHashMap<>();
        if (schedules != null) {
            for (UserShiftSchedule schedule : schedules) {
                if (schedule.getShift() != null && schedule.getShift().getId() != null) {
                    candidateShifts.putIfAbsent(schedule.getShift().getId(), schedule.getShift());
                }
            }
        }
        for (Shift otShift : findApprovedOvertimeShifts(user, today)) {
            if (otShift.getId() != null) {
                candidateShifts.putIfAbsent(otShift.getId(), otShift);
            }
        }
        if (candidateShifts.isEmpty()) {
            return new CheckInWindowStatus(false, null, null);
        }
        List<Attendance> records = attendanceRepository != null
                ? attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(user.getId(), today)
                : List.of();
        List<Shift> pendingShifts = candidateShifts.values().stream()
                .filter(shift -> records.stream().noneMatch(record ->
                        record.getShift() != null
                                && java.util.Objects.equals(record.getShift().getId(), shift.getId())
                                && record.getStatus() != AttendanceStatus.REJECTED))
                .toList();
        if (pendingShifts.isEmpty()) {
            return new CheckInWindowStatus(false, null, null);
        }
        for (Shift shift : pendingShifts) {
            if (!isOutsideShiftCheckInWindow(shift, user, effectiveNow, today)) {
                return new CheckInWindowStatus(false, null, shift);
            }
        }
        Shift reference = pendingShifts.get(0);
        return new CheckInWindowStatus(true, formatOutsideShiftMessage(reference), reference);
    }

    public List<Shift> findApprovedOvertimeShifts(User user, Date workDate) {
        if (employeeRequestRepository == null || shiftRepository == null
                || user == null || user.getId() == null || workDate == null) {
            return List.of();
        }
        Map<Long, Shift> shifts = new LinkedHashMap<>();
        for (var request : employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                EmployeeRequestType.OVERTIME, user.getId(), workDate, ApprovalStatus.APPROVED)) {
            EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(request.getPayloadJson());
            Long otShiftId = payload.otShiftId();
            if (otShiftId != null && !shifts.containsKey(otShiftId)) {
                shiftRepository.findById(otShiftId).ifPresent(shift -> shifts.put(otShiftId, shift));
            }
        }
        return new ArrayList<>(shifts.values());
    }

    private boolean isOvertimeOnlyShift(User user, Date workDate, Shift shift) {
        if (user == null || user.getId() == null || workDate == null || shift == null || shift.getId() == null
                || userShiftScheduleRepository == null || employeeRequestRepository == null) {
            return false;
        }
        if (userShiftScheduleRepository.findByUserIdAndScheduleDateAndShiftId(
                user.getId(), workDate, shift.getId()).isPresent()) {
            return false;
        }
        return employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                        EmployeeRequestType.OVERTIME, user.getId(), workDate, ApprovalStatus.APPROVED)
                .stream()
                .map(req -> EmployeeRequestPayload.parseLeave(req.getPayloadJson()).otShiftId())
                .anyMatch(otShiftId -> shift.getId().equals(otShiftId));
    }

    private boolean hasActiveApprovedOvertime(Shift shift, User user, Date workDate, LocalDateTime capturedAt) {
        if (employeeRequestRepository == null || shift == null || user == null || user.getId() == null || workDate == null) {
            return false;
        }
        for (var request : employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                EmployeeRequestType.OVERTIME, user.getId(), workDate, ApprovalStatus.APPROVED)) {
            EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(request.getPayloadJson());
            if (!java.util.Objects.equals(shift.getId(), payload.otShiftId())) {
                continue;
            }
            LocalDateTime otEnd = payload.otEndLocalDateTime();
            if (otEnd != null && !capturedAt.isAfter(otEnd)) {
                return true;
            }
        }
        return false;
    }

    private String formatOutsideShiftMessage(Shift shift) {
        String name = shift != null && shift.getShiftName() != null ? shift.getShiftName() : "ca làm việc";
        java.time.format.DateTimeFormatter hm = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        if (shift != null && shift.getStartTime() != null && shift.getEndTime() != null) {
            return String.format(
                    "Ngoài khung giờ làm việc của %s (%s – %s). Hiện không trong thời gian điểm danh của ca làm việc nào.",
                    name, shift.getStartTime().format(hm), shift.getEndTime().format(hm));
        }
        return "Hiện không trong thời gian điểm danh của ca làm việc nào.";
    }

    @Transactional
    public Attendance saveCheckIn(User user, String snapshotPath) {
        return saveCheckIn(user, snapshotPath, null);
    }

    @Transactional
    public Attendance saveCheckIn(User user, String snapshotPath, Long shiftId) {
        return saveCheckInAt(user, shiftId, LocalDateTime.now(), null, null, snapshotPath,
                AttendanceVerifyMethod.FACE_GPS, null).attendance();
    }

    @Transactional
    public AttendanceApplyResult saveCheckInAt(User user, Long shiftId, LocalDateTime capturedAt,
                                               Double latitude, Double longitude, String snapshotPath,
                                               AttendanceVerifyMethod verifyMethod, String note) {
        LocalDateTime effectiveTime = capturedAt != null ? capturedAt : LocalDateTime.now();
        Date workDate = Date.valueOf(effectiveTime.toLocalDate());

        Shift shift = getScheduledShift(user, workDate, shiftId);
        Optional<Attendance> existingRecord = attendanceRepository.findByUserIdAndDateAndShiftId(user.getId(), workDate, shift.getId());
        if (existingRecord.isPresent()) {
            Attendance existing = existingRecord.get();
            if (existing.getStatus() == AttendanceStatus.REJECTED) {
                return reCheckInAt(existing, user, effectiveTime, latitude, longitude, snapshotPath, verifyMethod, note);
            }
            throw new AppException(ErrorCode.ATTENDANCE_ALREADY_CHECKED_IN, "Bạn đã điểm danh ca này rồi!");
        }

        Attendance attendance = Attendance.builder()
                .user(user)
                .shift(shift)
                .date(workDate)
                .checkInTime(Timestamp.valueOf(effectiveTime))
                .note(note)
                .build();

        calculateAndSetCheckInStatus(attendance, user, effectiveTime, workDate);
        Attendance saved = attendanceRepository.save(attendance);
        AttendanceLog savedLog = recordLog(saved.getId(), AttendanceLogEventType.CHECK_IN, saved.getCheckInTime(),
                verifyMethod != null ? verifyMethod : AttendanceVerifyMethod.FACE_GPS,
                user.getBranch() != null ? user.getBranch().getId() : null,
                latitude, longitude, null, snapshotPath);
        if (requestExpirationService != null) {
            requestExpirationService.expireAttendedPendingLeavesForUserDate(user.getId(), workDate.toLocalDate());
        }
        return new AttendanceApplyResult(saved, savedLog);
    }

    public void calculateAndSetCheckInStatus(Attendance attendance, User user, LocalDateTime now, Date today) {
        attendance.setStatus(evaluateCheckInStatus(attendance.getShift(), user, today, now));
    }

    /** Re-evaluates a stored check-in using the same live shift and grace-period rules as check-in. */
    public AttendanceStatus evaluateCheckInStatus(Shift effectiveShift, User user, Date workDate, LocalDateTime checkInAt) {
        if (isOvertimeOnlyShift(user, workDate, effectiveShift)) {
            return hasActiveApprovedOvertime(effectiveShift, user, workDate, checkInAt)
                    ? AttendanceStatus.ON_TIME
                    : AttendanceStatus.OUT_TIME;
        }
        EffectiveDayRuleService.EffectiveDayRule rule = resolveDayRule(user, workDate, effectiveShift);
        if (rule != null && rule.isWorkingDay() && rule.effectiveStart() != null && rule.effectiveEnd() != null) {
            LocalTime checkInTime = checkInAt.toLocalTime();
            LocalTime workingStart = rule.effectiveStart();
            LocalTime workingEnd = rule.effectiveEnd();
            boolean isOvernight = workingEnd.isBefore(workingStart);
            if (!isOvernight) {
                if (checkInTime.isAfter(workingEnd)) {
                    return AttendanceStatus.OUT_TIME;
                }
            } else {
                if (checkInTime.isAfter(workingEnd) && checkInTime.isBefore(workingStart)) {
                    return AttendanceStatus.OUT_TIME;
                }
            }
            if (rule.waiveLate()) {
                return AttendanceStatus.ON_TIME;
            }
            int lateMinutes = effectiveDayRuleService.calculateLateMinutes(
                    workDate.toLocalDate(), checkInAt, rule, getEffectiveGracePeriodMinutes());
            return lateMinutes > 0 ? AttendanceStatus.LATE : AttendanceStatus.ON_TIME;
        }
        return evaluateScheduledShiftCheckInStatus(effectiveShift, checkInAt);
    }

    /** Applies shift and grace-period rules without querying whether the shift is OT-only. */
    public AttendanceStatus evaluateScheduledShiftCheckInStatus(Shift effectiveShift, LocalDateTime checkInAt) {
        LocalTime checkInTime = checkInAt.toLocalTime();
        LocalTime workingStart = effectiveShift.getStartTime();
        LocalTime workingEnd = effectiveShift.getEndTime();

        LocalTime allowedLateTime = workingStart.plusMinutes(getEffectiveGracePeriodMinutes());
        boolean isOvernight = workingEnd.isBefore(workingStart);

        if (!isOvernight) {
            if (checkInTime.isAfter(workingEnd)) {
                return AttendanceStatus.OUT_TIME;
            }
            return checkInTime.isAfter(allowedLateTime) ? AttendanceStatus.LATE : AttendanceStatus.ON_TIME;
        } else {
            if (checkInTime.isAfter(workingEnd) && checkInTime.isBefore(workingStart)) {
                return AttendanceStatus.OUT_TIME;
            }
            return checkInTime.isAfter(allowedLateTime) || checkInTime.isBefore(workingEnd)
                    || checkInTime.equals(workingEnd) ? AttendanceStatus.LATE : AttendanceStatus.ON_TIME;
        }
    }

    @Transactional
    public Attendance reCheckIn(Attendance attendance, User user, String snapshotPath) {
        return reCheckInAt(attendance, user, LocalDateTime.now(), null, null, snapshotPath,
                AttendanceVerifyMethod.FACE_GPS, "Đã check-in lại bằng camera sau khi bị từ chối đơn từ xa").attendance();
    }

    @Transactional
    public AttendanceApplyResult reCheckInAt(Attendance attendance, User user, LocalDateTime capturedAt,
                                             Double latitude, Double longitude, String snapshotPath,
                                             AttendanceVerifyMethod verifyMethod, String note) {
        LocalDateTime effectiveTime = capturedAt != null ? capturedAt : LocalDateTime.now();
        attendance.setCheckInTime(Timestamp.valueOf(effectiveTime));
        attendance.setNote(note != null ? note : "Đã check-in lại bằng camera sau khi bị từ chối đơn từ xa");
        calculateAndSetCheckInStatus(attendance, user, effectiveTime, Date.valueOf(effectiveTime.toLocalDate()));
        Attendance saved = attendanceRepository.save(attendance);
        AttendanceLog savedLog = recordLog(saved.getId(), AttendanceLogEventType.CHECK_IN, saved.getCheckInTime(),
                verifyMethod != null ? verifyMethod : AttendanceVerifyMethod.FACE_GPS,
                user.getBranch() != null ? user.getBranch().getId() : null,
                latitude, longitude, null, snapshotPath);
        if (requestExpirationService != null) {
            requestExpirationService.expireAttendedPendingLeavesForUserDate(user.getId(), effectiveTime.toLocalDate());
        }
        return new AttendanceApplyResult(saved, savedLog);
    }

    @Transactional
    public Attendance saveCheckOutRecord(User user, String snapshotPath) {
        return saveCheckOutAt(user, null, LocalDateTime.now(), null, null, snapshotPath, null, null).attendance();
    }

    @Transactional
    public AttendanceApplyResult saveCheckOutAt(User user, Long shiftId, LocalDateTime capturedAt,
                                                Double latitude, Double longitude, String snapshotPath,
                                                AttendanceVerifyMethod overrideMethod, String note) {
        Attendance attendance = (shiftId != null
                ? attendanceRepository.findByUserIdAndDateAndShiftId(
                        user.getId(),
                        Date.valueOf((capturedAt != null ? capturedAt : LocalDateTime.now()).toLocalDate()),
                        shiftId)
                        .filter(a -> a.getCheckInTime() != null)
                : Optional.<Attendance>empty())
                .or(() -> attendanceRepository.findActiveCheckInForCheckOut(user.getId()))
                .orElseThrow(() -> new AppException(ErrorCode.ATTENDANCE_NOT_CHECKED_IN,
                        "Bạn chưa Check-in cho ca làm việc mới, hoặc đơn chờ đã kết thúc!"));

        if (attendance.getCheckOutTime() != null) {
            throw new AppException(ErrorCode.ATTENDANCE_ALREADY_CHECKED_OUT,
                    "Bạn chưa Check-in cho ca làm mới, hoặc đã Check-out kết thúc ca làm việc trước đó rồi!");
        }

        LocalDateTime effectiveTime = capturedAt != null ? capturedAt : LocalDateTime.now();
        attendance.setCheckOutTime(Timestamp.valueOf(effectiveTime));
        if (note != null && !note.isBlank()) {
            attendance.setNote(attendance.getNote() == null || attendance.getNote().isBlank()
                    ? note : attendance.getNote() + " | " + note);
        }

        LocalDateTime checkInTime = new Timestamp(attendance.getCheckInTime().getTime()).toLocalDateTime();
        Date workDate = attendance.getDate();
        Shift effectiveShift = attendance.getShift();

        int totalMinutes = calculateActualWorkingMinutes(checkInTime, effectiveTime, effectiveShift, user, workDate);
        attendance.setWorkedMinutes(totalMinutes);
        attendance.setOvertimeMinutes(calculateApprovedOvertimeMinutes(effectiveShift, user, workDate, checkInTime, effectiveTime));

        calculateAndSetCheckOutStatus(attendance, user, effectiveTime, workDate);
        Attendance saved = attendanceRepository.save(attendance);
        AttendanceVerifyMethod verifyMethod = overrideMethod != null
                ? overrideMethod
                : (attendance.getStatus() == AttendanceStatus.REMOTE
                    ? AttendanceVerifyMethod.REMOTE
                    : AttendanceVerifyMethod.FACE_GPS);
        AttendanceLog savedLog = recordLog(saved.getId(), AttendanceLogEventType.CHECK_OUT, saved.getCheckOutTime(),
                verifyMethod,
                user.getBranch() != null ? user.getBranch().getId() : null,
                latitude, longitude, null, snapshotPath);
        return new AttendanceApplyResult(saved, savedLog);
    }

    public String saveCheckOut(User user, String snapshotPath) {
        Attendance attendance = saveCheckOutRecord(user, snapshotPath);
        int totalMinutes = attendance.getWorkedMinutes() != null ? attendance.getWorkedMinutes() : 0;
        long hours = totalMinutes / 60;
        long mins = totalMinutes % 60;
        return String.format("Check-out thành công! Tổng thời gian: %d giờ %d phút.", hours, mins);
    }

    public AttendanceLog recordLog(Long attendanceId, AttendanceLogEventType eventType, Timestamp eventTime,
                                   AttendanceVerifyMethod verifyMethod, Long branchId,
                                   Double latitude, Double longitude, String ipAddress, String snapshotPath) {
        if (attendanceLogRepository == null || attendanceId == null || eventType == null || eventTime == null) {
            return null;
        }
        return attendanceLogRepository.save(AttendanceLog.builder()
                .attendanceId(attendanceId)
                .eventType(eventType)
                .eventTime(eventTime)
                .verifyMethod(verifyMethod != null ? verifyMethod : AttendanceVerifyMethod.FACE_GPS)
                .branchId(branchId)
                .latitude(latitude)
                .longitude(longitude)
                .ipAddress(ipAddress)
                .snapshotPath(snapshotPath)
                .build());
    }

    @Transactional
    public void enrichLatestLogMetadata(Long attendanceId, AttendanceLogEventType eventType,
                                        Double latitude, Double longitude, String ipAddress) {
        if (attendanceLogRepository == null || attendanceId == null || eventType == null) {
            return;
        }
        if (latitude == null && longitude == null && (ipAddress == null || ipAddress.isBlank())) {
            return;
        }
        attendanceLogRepository.findTopByAttendanceIdAndEventTypeOrderByEventTimeDescIdDesc(attendanceId, eventType)
                .ifPresent(log -> {
                    if (latitude != null) {
                        log.setLatitude(latitude);
                    }
                    if (longitude != null) {
                        log.setLongitude(longitude);
                    }
                    if (ipAddress != null && !ipAddress.isBlank()) {
                        log.setIpAddress(ipAddress);
                    }
                    attendanceLogRepository.save(log);
                });
    }

    @org.springframework.scheduling.annotation.Async("snapshotExecutor")
    public void uploadAndAttachSnapshotAsync(Long attendanceId, boolean isCheckOut, String frameBase64, Long userId) {
        if (frameBase64 == null || frameBase64.isBlank() || attendanceId == null) {
            return;
        }
        try {
            String prefix = isCheckOut ? "snapshot_out" : "checkin";
            String url = fileStorageService.saveSnapshot(frameBase64, prefix, userId);
            if (url != null && attendanceLogRepository != null) {
                AttendanceLogEventType eventType = isCheckOut ? AttendanceLogEventType.CHECK_OUT : AttendanceLogEventType.CHECK_IN;
                attendanceLogRepository.findTopByAttendanceIdAndEventTypeOrderByEventTimeDescIdDesc(attendanceId, eventType)
                        .ifPresentOrElse(
                                log -> attendanceLogRepository.updateSnapshotPath(log.getId(), url),
                                () -> attendanceLogRepository.save(AttendanceLog.builder()
                                        .attendanceId(attendanceId)
                                        .eventType(eventType)
                                        .eventTime(new Timestamp(System.currentTimeMillis()))
                                        .verifyMethod(AttendanceVerifyMethod.FACE_GPS)
                                        .snapshotPath(url)
                                        .build())
                        );
            }
        } catch (Exception e) {
            System.err.println("Async snapshot upload failed for attendance ID " + attendanceId + ": " + e.getMessage());
        }
    }

    public Optional<Attendance> getTodayAttendance(User user) {
        Date today = Date.valueOf(LocalDate.now());
        return attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(user.getId(), today).stream().findFirst();
    }

    public void calculateAndSetCheckOutStatus(Attendance attendance, User user, LocalDateTime now, Date today) {
        Shift effectiveShift = attendance.getShift();
        if (isOvertimeOnlyShift(user, today, effectiveShift)) {
            return;
        }

        boolean isEarly = false;
        EffectiveDayRuleService.EffectiveDayRule rule = resolveDayRule(user, today, effectiveShift);
        if (rule != null && rule.isWorkingDay() && rule.effectiveStart() != null && rule.effectiveEnd() != null) {
            if (!rule.waiveEarlyLeave()) {
                isEarly = effectiveDayRuleService.calculateEarlyMinutes(today.toLocalDate(), now, rule) > 0;
            }
        } else {
            LocalTime checkOutTime = now.toLocalTime();
            LocalTime workingEnd = effectiveShift.getEndTime();
            LocalTime workingStart = effectiveShift.getStartTime();

            if (!workingEnd.isBefore(workingStart)) {
                if (checkOutTime.isBefore(workingEnd)) isEarly = true;
            } else {
                if (checkOutTime.isAfter(workingStart)) isEarly = true;
            }
        }

        if (isEarly && attendance.getStatus() == AttendanceStatus.ON_TIME) {
            attendance.setStatus(AttendanceStatus.EARLY_LEAVE);
        } else if (isEarly && attendance.getStatus() == AttendanceStatus.LATE) {
            attendance.setStatus(AttendanceStatus.LATE_AND_EARLY_LEAVE);
        }
    }

    public int calculateActualWorkingMinutes(LocalDateTime inTime, LocalDateTime outTime, com.attendance.module.schedule.model.Shift shift, User user, Date today) {
        if (inTime == null || outTime == null || inTime.isAfter(outTime)) return 0;

        if (shift == null) {
            return Math.max((int) java.time.Duration.between(inTime, outTime).toMinutes(), 0);
        }

        EffectiveDayRuleService.EffectiveDayRule rule = resolveDayRule(user, today, shift);
        if (rule != null) {
            int regularMinutes = 0;
            if (rule.isWorkingDay() && !isOvertimeOnlyShift(user, today, shift)) {
                regularMinutes = effectiveDayRuleService.calculateRegularWorkedMinutes(
                        today.toLocalDate(), inTime, outTime, shift, rule);
            }
            return Math.max(regularMinutes, 0)
                    + calculateApprovedOvertimeMinutes(shift, user, today, inTime, outTime);
        }

        LocalTime shiftStart = shift.getStartTime();
        LocalTime shiftEnd = shift.getEndTime();
        boolean isOvernight = shiftEnd.isBefore(shiftStart);

        LocalDateTime startCap = inTime.toLocalDate().atTime(shiftStart);
        LocalDateTime endCap = inTime.toLocalDate().atTime(shiftEnd);
        
        if (isOvernight) {
            endCap = endCap.plusDays(1);
            if (inTime.toLocalTime().isBefore(shiftEnd)) {
                startCap = startCap.minusDays(1);
                endCap = endCap.minusDays(1);
            }
        }

        int regularMinutes = 0;
        if ("WORKDAY".equals(overtimePolicyService.dayType(today.toLocalDate()))
                && !isOvertimeOnlyShift(user, today, shift)) {
            LocalDateTime validIn = inTime.isBefore(startCap) ? startCap : inTime;
            LocalDateTime validOut = outTime.isAfter(endCap) ? endCap : outTime;
            if (validOut.isAfter(validIn)) {
                regularMinutes = (int) java.time.Duration.between(validIn, validOut).toMinutes()
                        - configuredBreakMinutes(shift, startCap, validIn, validOut);
            }
        }
        return Math.max(regularMinutes, 0)
                + calculateApprovedOvertimeMinutes(shift, user, today, inTime, outTime);
    }

    private int configuredBreakMinutes(Shift shift, LocalDateTime shiftStart,
                                       LocalDateTime validIn, LocalDateTime validOut) {
        if (shift.getBreakStartTime() != null && shift.getBreakEndTime() != null) {
            LocalDateTime breakStart = shiftStart.toLocalDate().atTime(shift.getBreakStartTime());
            if (breakStart.isBefore(shiftStart)) breakStart = breakStart.plusDays(1);
            LocalDateTime breakEnd = shiftStart.toLocalDate().atTime(shift.getBreakEndTime());
            if (!breakEnd.isAfter(breakStart)) breakEnd = breakEnd.plusDays(1);
            LocalDateTime overlapStart = validIn.isAfter(breakStart) ? validIn : breakStart;
            LocalDateTime overlapEnd = validOut.isBefore(breakEnd) ? validOut : breakEnd;
            return (int) Math.max(0, java.time.Duration.between(overlapStart, overlapEnd).toMinutes());
        }
        int configured = shift.getBreakDurationMinutes() == null ? 0 : shift.getBreakDurationMinutes();
        if (configured < 0) throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Thời gian nghỉ giữa ca không hợp lệ");
        return Math.min(configured, (int) java.time.Duration.between(validIn, validOut).toMinutes());
    }

    public int calculateApprovedOvertimeMinutes(Shift shift, User user, Date workDate,
                                                 LocalDateTime checkIn, LocalDateTime checkOut) {
        if (shift == null || checkIn == null || checkOut == null || !checkOut.isAfter(checkIn)) return 0;
        return computeApprovedOvertimeMinutes(shift, checkIn, checkOut,
                employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                        EmployeeRequestType.OVERTIME, user.getId(), workDate, ApprovalStatus.APPROVED));
    }

    /**
     * Phiên bản không phát sinh SQL cho luồng chốt bảng công khi đã nạp sẵn rule ngày, lịch phân ca và đơn OT.
     * Trả {@link java.util.OptionalInt} để tự fallback khi {@code AttendanceService} bị mock trong unit test.
     */
    public java.util.OptionalInt calculateActualWorkingMinutesPreloaded(
            LocalDateTime inTime,
            LocalDateTime outTime,
            Shift shift,
            Date workDate,
            EffectiveDayRuleService.EffectiveDayRule preloadedRule,
            boolean hasScheduledShift,
            java.util.Collection<EmployeeRequest> preloadedApprovedOtRequests
    ) {
        if (inTime == null || outTime == null || inTime.isAfter(outTime)) {
            return java.util.OptionalInt.of(0);
        }
        if (shift == null) {
            return java.util.OptionalInt.of(Math.max((int) java.time.Duration.between(inTime, outTime).toMinutes(), 0));
        }
        if (preloadedRule == null || effectiveDayRuleService == null) {
            return java.util.OptionalInt.empty();
        }
        boolean otOnlyShift = !hasScheduledShift && preloadedApprovedOtRequests != null
                && preloadedApprovedOtRequests.stream()
                        .map(req -> EmployeeRequestPayload.parseLeave(req.getPayloadJson()).otShiftId())
                        .anyMatch(otShiftId -> shift.getId() != null && shift.getId().equals(otShiftId));
        int regularMinutes = 0;
        if (preloadedRule.isWorkingDay() && !otOnlyShift) {
            regularMinutes = effectiveDayRuleService.calculateRegularWorkedMinutes(
                    workDate.toLocalDate(), inTime, outTime, shift, preloadedRule);
        }
        int approvedOt = computeApprovedOvertimeMinutes(shift, inTime, outTime, preloadedApprovedOtRequests);
        return java.util.OptionalInt.of(Math.max(regularMinutes, 0) + approvedOt);
    }

    public java.util.OptionalInt calculateApprovedOvertimeMinutesPreloaded(
            Shift shift,
            LocalDateTime checkIn,
            LocalDateTime checkOut,
            java.util.Collection<EmployeeRequest> preloadedApprovedOtRequests
    ) {
        if (shift == null || checkIn == null || checkOut == null || !checkOut.isAfter(checkIn)) {
            return java.util.OptionalInt.of(0);
        }
        return java.util.OptionalInt.of(computeApprovedOvertimeMinutes(shift, checkIn, checkOut, preloadedApprovedOtRequests));
    }

    private int computeApprovedOvertimeMinutes(
            Shift shift,
            LocalDateTime checkIn,
            LocalDateTime checkOut,
            java.util.Collection<EmployeeRequest> approvedOtRequests
    ) {
        if (approvedOtRequests == null || approvedOtRequests.isEmpty()) return 0;
        int minutes = 0;
        for (var request : approvedOtRequests) {
            if (request == null) continue;
            EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(request.getPayloadJson());
            if (!shift.getId().equals(payload.otShiftId())) continue;
            LocalDateTime otStart = payload.otStartLocalDateTime();
            LocalDateTime otEnd = payload.otEndLocalDateTime();
            if (otStart == null || otEnd == null) continue;
            LocalDateTime start = checkIn.isAfter(otStart) ? checkIn : otStart;
            LocalDateTime end = checkOut.isBefore(otEnd) ? checkOut : otEnd;
            if (end.isAfter(start)) minutes += (int) java.time.Duration.between(start, end).toMinutes();
        }
        return minutes;
    }
}
