package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
public class AttendanceDomainAttributeProvider implements DomainAttributeProvider {

    private final AttendanceRepository attendanceRepository;

    private static final Set<AttributeKey> SUPPORTED = Set.of(
            AttributeKey.CHECKIN_STATUS,
            AttributeKey.TODAY_CHECKIN_STATUS,
            AttributeKey.CHECKIN_TIME,
            AttributeKey.CHECKOUT_TIME,
            AttributeKey.WORKING_DAYS,
            AttributeKey.MONTHLY_WORKING_DAYS,
            AttributeKey.LATE_COUNT,
            AttributeKey.MONTHLY_LATE_COUNT
    );

    @Autowired
    public AttendanceDomainAttributeProvider(AttendanceRepository attendanceRepository) {
        this.attendanceRepository = attendanceRepository;
    }

    @Override
    public BusinessDomain domain() {
        return BusinessDomain.ATTENDANCE;
    }

    @Override
    public Set<AttributeKey> supportedAttributes() {
        return SUPPORTED;
    }

    @Override
    public Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window) {
        if (userId == null) {
            return null;
        }

        LocalDate refDate = (window != null && window.date() != null) ? window.date() : LocalDate.now();

        return switch (attribute) {
            case CHECKIN_STATUS, TODAY_CHECKIN_STATUS -> resolveTodayStatus(userId, refDate);
            case CHECKIN_TIME -> resolveCheckInTime(userId, refDate);
            case CHECKOUT_TIME -> resolveCheckOutTime(userId, refDate);
            case WORKING_DAYS, MONTHLY_WORKING_DAYS -> resolveMonthlyWorkingDays(userId, refDate);
            case LATE_COUNT, MONTHLY_LATE_COUNT -> resolveMonthlyLateCount(userId, refDate);
            default -> null;
        };
    }

    private AttendanceStatus resolveTodayStatus(Long userId, LocalDate date) {
        if (attendanceRepository == null) return null;
        List<Attendance> list = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(userId, Date.valueOf(date));
        if (list == null || list.isEmpty()) {
            return null;
        }
        return list.get(0).getStatus();
    }

    private LocalTime resolveCheckInTime(Long userId, LocalDate date) {
        if (attendanceRepository == null) return null;
        List<Attendance> list = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(userId, Date.valueOf(date));
        if (list == null || list.isEmpty()) return null;
        Attendance first = list.get(0);
        return first.getCheckInTime() != null ? first.getCheckInTime().toLocalDateTime().toLocalTime() : null;
    }

    private LocalTime resolveCheckOutTime(Long userId, LocalDate date) {
        if (attendanceRepository == null) return null;
        List<Attendance> list = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(userId, Date.valueOf(date));
        if (list == null || list.isEmpty()) return null;
        Attendance first = list.get(0);
        return first.getCheckOutTime() != null ? first.getCheckOutTime().toLocalDateTime().toLocalTime() : null;
    }

    private int resolveMonthlyWorkingDays(Long userId, LocalDate date) {
        if (attendanceRepository == null) return 0;
        LocalDate startOfMonth = date.withDayOfMonth(1);
        List<Attendance> list = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(startOfMonth), Date.valueOf(date), List.of(userId)
        );
        if (list == null || list.isEmpty()) return 0;

        return (int) list.stream()
                .filter(a -> a.getCheckInTime() != null
                        || a.getStatus() == AttendanceStatus.ON_TIME
                        || a.getStatus() == AttendanceStatus.LATE
                        || a.getStatus() == AttendanceStatus.REMOTE)
                .map(Attendance::getDate)
                .distinct()
                .count();
    }

    private int resolveMonthlyLateCount(Long userId, LocalDate date) {
        if (attendanceRepository == null) return 0;
        LocalDate startOfMonth = date.withDayOfMonth(1);
        List<Attendance> list = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(startOfMonth), Date.valueOf(date), List.of(userId)
        );
        if (list == null || list.isEmpty()) return 0;

        return (int) list.stream()
                .filter(a -> a.getStatus() == AttendanceStatus.LATE)
                .count();
    }
}
