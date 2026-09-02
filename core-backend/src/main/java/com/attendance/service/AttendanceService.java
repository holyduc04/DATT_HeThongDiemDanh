package com.attendance.service;

import com.attendance.model.Attendance;
import com.attendance.model.User;
import com.attendance.repository.AttendanceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

import com.attendance.model.Shift;
import com.attendance.model.UserShiftSchedule;
import com.attendance.repository.UserShiftScheduleRepository;

@Service
public class AttendanceService {

    @Autowired
    private AttendanceRepository attendanceRepository;
    
    @Autowired
    private UserShiftScheduleRepository userShiftScheduleRepository;

    @Autowired
    private com.attendance.repository.LeaveRequestRepository leaveRequestRepository;

    public Shift getEffectiveShift(User user, Date date) {
        Optional<UserShiftSchedule> schedule = userShiftScheduleRepository.findByUserIdAndScheduleDate(user.getId(), date);
        if (schedule.isPresent()) {
            return schedule.get().getShift();
        }
        return user.getShift();
    }

    public void saveCheckIn(User user, String snapshotPath) {
        Date today = Date.valueOf(LocalDate.now());

        Optional<Attendance> existingRecord = attendanceRepository.findByUserIdAndDate(user.getId(), today);
        if (existingRecord.isPresent()) {
            throw new RuntimeException("Bạn đã điểm danh trong ngày hôm nay rồi!");
        }

        Attendance attendance = new Attendance();
        attendance.setUser(user);
        attendance.setDate(today);

        LocalDateTime now = LocalDateTime.now();
        attendance.setCheckInTime(Timestamp.valueOf(now));
        attendance.setSnapshotPath(snapshotPath);
        
        calculateAndSetCheckInStatus(attendance, user, now, today);
        attendanceRepository.save(attendance);
    }

    public void calculateAndSetCheckInStatus(Attendance attendance, User user, LocalDateTime now, Date today) {
        LocalTime checkInTime = now.toLocalTime();
        LocalTime workingStart = LocalTime.of(8, 0);
        LocalTime workingEnd = LocalTime.of(17, 0);
        
        Shift effectiveShift = getEffectiveShift(user, today);
        if (effectiveShift != null) {
            workingStart = effectiveShift.getStartTime();
            workingEnd = effectiveShift.getEndTime();
        }

        LocalTime allowedLateTime = workingStart.plusMinutes(5);
        boolean isOvernight = workingEnd.isBefore(workingStart);

        if (!isOvernight) {
            if (checkInTime.isAfter(workingEnd)) {
                attendance.setStatus("OUT_TIME");
            } else if (checkInTime.isAfter(allowedLateTime)) {
                attendance.setStatus("LATE");
            } else {
                attendance.setStatus("ON_TIME");
            }
        } else {
            if (checkInTime.isAfter(workingEnd) && checkInTime.isBefore(workingStart)) {
                attendance.setStatus("OUT_TIME");
            } else {
                if (checkInTime.isAfter(allowedLateTime) || checkInTime.isBefore(workingEnd) || checkInTime.equals(workingEnd)) {
                    attendance.setStatus("LATE");
                } else {
                    attendance.setStatus("ON_TIME");
                }
            }
        }
    }

    public void reCheckIn(Attendance attendance, User user, String snapshotPath) {
        LocalDateTime now = LocalDateTime.now();
        attendance.setCheckInTime(Timestamp.valueOf(now));
        attendance.setSnapshotPath(snapshotPath);
        attendance.setNote("Đã check-in lại bằng camera sau khi bị từ chối đơn từ xa");
        calculateAndSetCheckInStatus(attendance, user, now, Date.valueOf(now.toLocalDate()));
        attendanceRepository.save(attendance);
    }

    public String saveCheckOut(User user, String snapshotPath) {
        Attendance attendance = attendanceRepository.findActiveCheckInForCheckOut(user.getId())
                .orElseThrow(() -> new RuntimeException("Bạn chưa Check-in cho ca làm việc mới, hoặc đơn chờ đã kết thúc!"));

        if (attendance.getCheckOutTime() != null) {
            throw new RuntimeException("Bạn chưa Check-in cho ca làm mới, hoặc đã Check-out kết thúc ca làm việc trước đó rồi!");
        }

        LocalDateTime now = LocalDateTime.now();
        attendance.setCheckOutTime(Timestamp.valueOf(now));
        attendance.setSnapshotOutPath(snapshotPath);

        // Tính toán tổng thời gian làm việc (LƯU DƯỚI DẠNG PHÚT)
        LocalDateTime checkInTime = new java.sql.Timestamp(attendance.getCheckInTime().getTime()).toLocalDateTime();
        
        Date today = Date.valueOf(now.toLocalDate());
        Shift effectiveShift = getEffectiveShift(user, today);
        
        int totalMinutes = calculateActualWorkingMinutes(checkInTime, now, effectiveShift, user, today);

        attendance.setTotalHours(totalMinutes); // Lưu số phút vào DB

        calculateAndSetCheckOutStatus(attendance, user, now, today);
        attendanceRepository.save(attendance);

        long hours = totalMinutes / 60;
        long mins = totalMinutes % 60;
        return String.format("Check-out thành công! Tổng thời gian: %d giờ %d phút.", hours, mins);
    }

    public Optional<Attendance> getTodayAttendance(User user) {
        Date today = Date.valueOf(LocalDate.now());
        return attendanceRepository.findByUserIdAndDate(user.getId(), today);
    }

    public void calculateAndSetCheckOutStatus(Attendance attendance, User user, LocalDateTime now, Date today) {
        LocalTime checkOutTime = now.toLocalTime();
        LocalTime workingEnd = LocalTime.of(17, 0);
        LocalTime workingStart = LocalTime.of(8, 0);
        
        Shift effectiveShift = getEffectiveShift(user, today);
        if (effectiveShift != null) {
            workingEnd = effectiveShift.getEndTime();
            workingStart = effectiveShift.getStartTime();
        }

        boolean isEarly = false;
        if (!workingEnd.isBefore(workingStart)) {
            if (checkOutTime.isBefore(workingEnd)) isEarly = true;
        } else {
            if (checkOutTime.isAfter(workingStart)) isEarly = true;
        }

        if (isEarly && "ON_TIME".equals(attendance.getStatus())) {
            attendance.setStatus("EARLY_LEAVE");
        } else if (isEarly && "LATE".equals(attendance.getStatus())) {
            attendance.setStatus("LATE_AND_EARLY_LEAVE");
        }
    }

    public int calculateActualWorkingMinutes(LocalDateTime inTime, LocalDateTime outTime, com.attendance.model.Shift shift, User user, Date today) {
        if (inTime == null || outTime == null || inTime.isAfter(outTime)) return 0;

        if (shift == null) {
            int minutes = (int) java.time.Duration.between(inTime, outTime).toMinutes();
            if (minutes >= 240) minutes -= 60; 
            return Math.max(minutes, 0);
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

        LocalDateTime validIn = inTime.isBefore(startCap) ? startCap : inTime;
        LocalDateTime validOut = outTime.isAfter(endCap) ? endCap : outTime;

        boolean hasApprovedOT = leaveRequestRepository.countApprovedOT(user.getId(), today) > 0;
        if (hasApprovedOT) {
            validOut = outTime.isAfter(validIn) ? outTime : validIn;
        }

        if (validIn.isAfter(validOut)) return 0;

        int totalMinutes = (int) java.time.Duration.between(validIn, validOut).toMinutes();

        if (totalMinutes >= 240) {
            totalMinutes -= 60;
        }

        return Math.max(totalMinutes, 0);
    }
}
