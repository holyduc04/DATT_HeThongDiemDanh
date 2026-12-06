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
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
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
    public List<AttributeDescriptor> getDescriptors() {
        return List.of(
                new AttributeDescriptor(
                        AttributeKey.CHECKIN_STATUS,
                        domain(),
                        "Trạng thái check-in",
                        List.of("checkin", "check in", "điểm danh", "trạng thái chấm công", "chấm công"),
                        "Trạng thái check-in hoặc chấm công trong ngày của nhân viên",
                        List.of(AttributeKey.ASSIGNED_SHIFT, AttributeKey.LEAVE_REQUESTS),
                        List.of(),
                        (userId, window) -> (window != null && window.isRange()) ? resolveRangeStatus(userId, window) : resolveTodayStatus(userId, extractDate(window))
                ),
                new AttributeDescriptor(
                        AttributeKey.TODAY_CHECKIN_STATUS,
                        domain(),
                        "Trạng thái check-in hôm nay",
                        List.of("checkin hôm nay", "chấm công hôm nay"),
                        "Trạng thái check-in hôm nay",
                        List.of(AttributeKey.ASSIGNED_SHIFT, AttributeKey.LEAVE_REQUESTS),
                        List.of(),
                        (userId, window) -> (window != null && window.isRange()) ? resolveRangeStatus(userId, window) : resolveTodayStatus(userId, extractDate(window))
                ),
                new AttributeDescriptor(
                        AttributeKey.CHECKIN_TIME,
                        domain(),
                        "Giờ check-in",
                        List.of("giờ checkin", "giờ vào ca", "thời gian checkin"),
                        "Thời điểm ghi nhận check-in thực tế của nhân viên",
                        List.of(AttributeKey.ASSIGNED_SHIFT, AttributeKey.LEAVE_REQUESTS),
                        List.of(),
                        (userId, window) -> resolveCheckInTime(userId, extractDate(window))
                ),
                new AttributeDescriptor(
                        AttributeKey.CHECKOUT_TIME,
                        domain(),
                        "Giờ check-out",
                        List.of("giờ checkout", "giờ về", "thời gian checkout"),
                        "Thời điểm ghi nhận check-out thực tế của nhân viên",
                        List.of(AttributeKey.ASSIGNED_SHIFT, AttributeKey.LEAVE_REQUESTS),
                        List.of(),
                        (userId, window) -> resolveCheckOutTime(userId, extractDate(window))
                ),
                new AttributeDescriptor(
                        AttributeKey.WORKING_DAYS,
                        domain(),
                        "Số ngày đi làm",
                        List.of("ngày công", "số ngày làm việc", "tổng công"),
                        "Tổng số ngày công thực tế đã đi làm trong khoảng thời gian khảo sát",
                        (userId, window) -> resolveWorkingDays(userId, window)
                ),
                new AttributeDescriptor(
                        AttributeKey.MONTHLY_WORKING_DAYS,
                        domain(),
                        "Số ngày công tháng",
                        List.of("công tháng", "ngày công trong tháng"),
                        "Tổng số ngày công trong tháng",
                        (userId, window) -> resolveWorkingDays(userId, window)
                ),
                new AttributeDescriptor(
                        AttributeKey.LATE_COUNT,
                        domain(),
                        "Số lần đi muộn",
                        List.of("đi muộn", "đi trễ", "số lần muộn"),
                        "Số lần đi làm muộn ghi nhận trong khoảng thời gian khảo sát",
                        List.of(),
                        List.of(AttributeKey.ADJUSTMENT_REQUESTS),
                        (userId, window) -> resolveLateCount(userId, window)
                ),
                new AttributeDescriptor(
                        AttributeKey.MONTHLY_LATE_COUNT,
                        domain(),
                        "Số lần đi muộn trong tháng",
                        List.of("muộn tháng này", "trễ tháng này"),
                        "Số lần đi làm muộn trong tháng",
                        List.of(),
                        List.of(AttributeKey.ADJUSTMENT_REQUESTS),
                        (userId, window) -> resolveLateCount(userId, window)
                )
        );
    }

    private LocalDate extractDate(TimeWindow window) {
        return (window != null && window.date() != null) ? window.date() : LocalDate.now();
    }

    @Override
    public Set<AttributeKey> supportedAttributes() {
        return SUPPORTED;
    }

    @Override
    public Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window) {
        return DomainAttributeProvider.super.resolveAttribute(userId, attribute, window);
    }

    private AttendanceStatus resolveTodayStatus(Long userId, LocalDate date) {
        if (attendanceRepository == null) return null;
        List<Attendance> list = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(userId, Date.valueOf(date));
        if (list == null || list.isEmpty()) {
            return null;
        }
        return list.get(0).getStatus();
    }

    private String resolveRangeStatus(Long userId, TimeWindow window) {
        if (attendanceRepository == null || window == null || !window.isRange()) return null;
        List<Attendance> attendances = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(window.startDate()), Date.valueOf(window.endDate()), List.of(userId)
        );
        java.util.Map<LocalDate, Attendance> byDate = new java.util.HashMap<>();
        if (attendances != null) {
            for (Attendance a : attendances) {
                if (a.getDate() != null) {
                    byDate.put(a.getDate().toLocalDate(), a);
                }
            }
        }

        DateTimeFormatter dayFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("HH:mm");
        StringBuilder sb = new StringBuilder();
        LocalDate cur = window.startDate();
        LocalDate today = LocalDate.now();

        while (!cur.isAfter(window.endDate())) {
            if (!sb.isEmpty()) sb.append("\n");
            String dayName = formatDayOfWeek(cur.getDayOfWeek());
            sb.append(String.format("- **%s (%s):** ", dayName, cur.format(dayFmt)));

            if (cur.isAfter(today)) {
                sb.append("Chưa diễn ra");
            } else {
                Attendance a = byDate.get(cur);
                if (a != null) {
                    String stDesc = formatAttendanceStatus(a.getStatus());
                    String inTime = a.getCheckInTime() != null ? a.getCheckInTime().toLocalDateTime().toLocalTime().format(timeFmt) : "Chưa có";
                    String outTime = a.getCheckOutTime() != null ? a.getCheckOutTime().toLocalDateTime().toLocalTime().format(timeFmt) : "Chưa có";
                    sb.append(String.format("%s (Vào: %s - Ra: %s)", stDesc, inTime, outTime));
                } else {
                    sb.append("Chưa có dữ liệu điểm danh");
                }
            }
            cur = cur.plusDays(1);
        }
        return sb.toString();
    }

    private String formatAttendanceStatus(AttendanceStatus status) {
        if (status == null) return "Chưa chấm công";
        return switch (status) {
            case ON_TIME -> "Đúng giờ";
            case LATE -> "Đi muộn";
            case EARLY_LEAVE -> "Về sớm";
            case LATE_AND_EARLY_LEAVE -> "Muộn & về sớm";
            case HALF_DAY -> "Nửa ngày";
            case FORGOT_CHECKOUT -> "Quên check-out";
            case ABSENT -> "Vắng mặt";
            case APPROVED_LEAVE -> "Có phép";
            case REMOTE -> "Làm từ xa";
            case PENDING_REMOTE -> "Chờ duyệt từ xa";
            case OUT_TIME -> "Ngoài giờ";
            case REJECTED -> "Từ chối";
            default -> status.getDescription() != null ? status.getDescription() : status.name();
        };
    }

    private String formatDayOfWeek(DayOfWeek dow) {
        return switch (dow) {
            case MONDAY -> "Thứ Hai";
            case TUESDAY -> "Thứ Ba";
            case WEDNESDAY -> "Thứ Tư";
            case THURSDAY -> "Thứ Năm";
            case FRIDAY -> "Thứ Sáu";
            case SATURDAY -> "Thứ Bảy";
            case SUNDAY -> "Chủ Nhật";
        };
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

    private int resolveWorkingDays(Long userId, TimeWindow window) {
        if (attendanceRepository == null) return 0;
        LocalDate end = (window != null && window.isRange() && window.endDate() != null)
                ? window.endDate()
                : extractDate(window);
        LocalDate start = (window != null && window.isRange() && window.startDate() != null)
                ? window.startDate()
                : end.withDayOfMonth(1);
        List<Attendance> list = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(start), Date.valueOf(end), List.of(userId)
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

    private int resolveLateCount(Long userId, TimeWindow window) {
        if (attendanceRepository == null) return 0;
        LocalDate end = (window != null && window.isRange() && window.endDate() != null)
                ? window.endDate()
                : extractDate(window);
        LocalDate start = (window != null && window.isRange() && window.startDate() != null)
                ? window.startDate()
                : end.withDayOfMonth(1);
        List<Attendance> list = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(start), Date.valueOf(end), List.of(userId)
        );
        if (list == null || list.isEmpty()) return 0;

        return (int) list.stream()
                .filter(a -> a.getStatus() == AttendanceStatus.LATE)
                .count();
    }
}
