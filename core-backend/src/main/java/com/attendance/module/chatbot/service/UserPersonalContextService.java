package com.attendance.module.chatbot.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.service.AnnualLeaveService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserPersonalContextService {

    private final AttendanceRepository attendanceRepository;
    private final AnnualLeaveService annualLeaveService;

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record UserPersonalSummary(
            Long userId,
            String fullName,
            String email,
            String departmentName,
            String managerName,
            String managerEmail,
            String todayStatus,
            String todayCheckIn,
            String todayCheckOut,
            int workingDaysThisMonth,
            int lateCountThisMonth,
            Integer annualLeaveAvailableDays,
            Integer annualLeaveReservedDays
    ) {}

    @Transactional(readOnly = true)
    public UserPersonalSummary getPersonalSummary(User user) {
        if (user == null) {
            return null;
        }

        // 1. Thông tin Phòng ban & Quản lý trực tiếp
        String departmentName = "Chưa phân bổ";
        String managerName = "Chưa cập nhật";
        String managerEmail = "Chưa cập nhật";

        if (user.getDepartmentEntity() != null) {
            Department dept = user.getDepartmentEntity();
            if (dept.getDepartmentName() != null && !dept.getDepartmentName().isBlank()) {
                departmentName = dept.getDepartmentName();
            }
            if (dept.getManager() != null) {
                User mgr = dept.getManager();
                managerName = mgr.getFullName() != null ? mgr.getFullName() : "Chưa cập nhật";
                managerEmail = mgr.getEmail() != null ? mgr.getEmail() : "Chưa cập nhật";
            }
        } else if (user.getDepartment() != null && !user.getDepartment().isBlank()) {
            departmentName = user.getDepartment();
        }

        // 2. Chấm công hôm nay
        LocalDate today = LocalDate.now();
        Date sqlToday = Date.valueOf(today);
        List<Attendance> todayAttendances = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(user.getId(), sqlToday);

        String todayStatus = "Chưa chấm công";
        String todayCheckIn = "Chưa check-in";
        String todayCheckOut = "Chưa check-out";

        if (todayAttendances != null && !todayAttendances.isEmpty()) {
            Attendance todayRecord = todayAttendances.get(0);
            if (todayRecord.getCheckInTime() != null) {
                todayCheckIn = todayRecord.getCheckInTime().toLocalDateTime().format(TIME_FORMATTER);
            }
            if (todayRecord.getCheckOutTime() != null) {
                todayCheckOut = todayRecord.getCheckOutTime().toLocalDateTime().format(TIME_FORMATTER);
            }
            todayStatus = formatAttendanceStatus(todayRecord.getStatus());
        }

        // 3. Thống kê tháng này (từ ngày 01 đến hôm nay)
        LocalDate firstDayOfMonth = today.withDayOfMonth(1);
        Date sqlStartOfMonth = Date.valueOf(firstDayOfMonth);
        List<Attendance> monthAttendances = attendanceRepository.findByDateBetweenAndUserIdIn(
                sqlStartOfMonth, sqlToday, List.of(user.getId())
        );

        int workingDaysThisMonth = 0;
        int lateCountThisMonth = 0;
        if (monthAttendances != null && !monthAttendances.isEmpty()) {
            workingDaysThisMonth = (int) monthAttendances.stream()
                    .filter(a -> a.getCheckInTime() != null
                            || a.getStatus() == AttendanceStatus.ON_TIME
                            || a.getStatus() == AttendanceStatus.LATE
                            || a.getStatus() == AttendanceStatus.REMOTE)
                    .map(Attendance::getDate)
                    .distinct()
                    .count();

            lateCountThisMonth = (int) monthAttendances.stream()
                    .filter(a -> a.getStatus() == AttendanceStatus.LATE)
                    .count();
        }

        // 4. Quỹ phép năm
        Integer annualLeaveAvailableDays = 0;
        Integer annualLeaveReservedDays = 0;
        try {
            AnnualLeaveService.Balance balance = annualLeaveService.balance(user.getId(), today.getYear());
            if (balance != null) {
                annualLeaveAvailableDays = (int) balance.availableDays();
                annualLeaveReservedDays = (int) balance.reservedDays();
            }
        } catch (Exception e) {
            log.debug("User {} chưa có kỳ phép năm {}, dùng leaveBalance mặc định: {}", user.getId(), today.getYear(), e.getMessage());
            annualLeaveAvailableDays = user.getLeaveBalance() != null ? user.getLeaveBalance() : 0;
            annualLeaveReservedDays = 0;
        }

        return new UserPersonalSummary(
                user.getId(),
                user.getFullName() != null ? user.getFullName() : "Cán bộ nhân viên",
                user.getEmail() != null ? user.getEmail() : "",
                departmentName,
                managerName,
                managerEmail,
                todayStatus,
                todayCheckIn,
                todayCheckOut,
                workingDaysThisMonth,
                lateCountThisMonth,
                annualLeaveAvailableDays,
                annualLeaveReservedDays
        );
    }

    public String formatContextForPrompt(User user) {
        if (user == null) {
            return "";
        }
        UserPersonalSummary summary = getPersonalSummary(user);
        if (summary == null) {
            return "";
        }
        LocalDate today = LocalDate.now();
        return String.format("""
                === THÔNG TIN CÁ NHÂN VÀ DỮ LIỆU HIỆN HÀNH CỦA NHÂN VIÊN ĐANG HỎI ===
                - Họ và tên: %s (Mã NV / ID: %d, Email: %s)
                - Phòng ban: %s
                - Quản lý trực tiếp (Trưởng phòng): %s (Email: %s)
                - Tình trạng chấm công hôm nay (%s): %s | Giờ vào: %s | Giờ ra: %s
                - Thống kê tháng %d/%d: Số ngày đã đi làm: %d ngày | Số lần đi muộn: %d lần
                - Quỹ phép năm %d: Số ngày phép khả dụng: %d ngày | Đã đăng ký/giữ chỗ: %d ngày
                =====================================================================
                """,
                summary.fullName(), summary.userId(), summary.email(),
                summary.departmentName(),
                summary.managerName(), summary.managerEmail(),
                today.format(DATE_FORMATTER),
                summary.todayStatus(), summary.todayCheckIn(), summary.todayCheckOut(),
                today.getMonthValue(), today.getYear(),
                summary.workingDaysThisMonth(), summary.lateCountThisMonth(),
                today.getYear(), summary.annualLeaveAvailableDays(), summary.annualLeaveReservedDays()
        );
    }

    public boolean isPersonalInquiry(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lower = message.toLowerCase();

        boolean hasPersonalPronoun = lower.contains("tôi")
                || lower.contains("của tôi")
                || lower.contains("mình")
                || lower.contains("của mình")
                || lower.contains("em")
                || lower.contains("của em");

        boolean hasPersonalTopic = lower.contains("chấm công")
                || lower.contains("check-in")
                || lower.contains("check in")
                || lower.contains("check-out")
                || lower.contains("check out")
                || lower.contains("phép")
                || lower.contains("ngày phép")
                || lower.contains("phép năm")
                || lower.contains("nghỉ phép")
                || lower.contains("đi muộn")
                || lower.contains("muộn mấy lần")
                || lower.contains("mấy lần đi muộn")
                || lower.contains("ngày làm")
                || lower.contains("đi làm")
                || lower.contains("trưởng phòng")
                || lower.contains("quản lý")
                || lower.contains("line manager")
                || lower.contains("sếp")
                || lower.contains("giờ vào")
                || lower.contains("giờ ra")
                || lower.contains("thông tin cá nhân");

        if (hasPersonalPronoun && hasPersonalTopic) {
            return true;
        }

        return lower.contains("hôm nay đã chấm công chưa")
                || lower.contains("hôm nay chấm công chưa")
                || lower.contains("đã check in chưa")
                || lower.contains("đã check-in chưa")
                || lower.contains("còn bao nhiêu ngày phép")
                || lower.contains("còn mấy ngày phép")
                || lower.contains("còn bao nhiêu phép")
                || lower.contains("tháng này đi muộn mấy lần")
                || lower.contains("trưởng phòng là ai")
                || lower.contains("quản lý là ai")
                || lower.contains("quản lý trực tiếp là ai");
    }

    public String formatAttendanceStatus(AttendanceStatus status) {
        if (status == null) {
            return "Chưa xác định";
        }
        return switch (status) {
            case ON_TIME -> "Đúng giờ";
            case LATE -> "Đi muộn";
            case EARLY_LEAVE -> "Về sớm";
            case LATE_AND_EARLY_LEAVE -> "Muộn và về sớm";
            case HALF_DAY -> "Nửa ngày";
            case FORGOT_CHECKOUT -> "Quên check-out";
            case ABSENT -> "Vắng mặt";
            case APPROVED_LEAVE -> "Nghỉ có phép";
            case REMOTE -> "Làm từ xa";
            case PENDING_REMOTE -> "Chờ duyệt làm từ xa";
            case OUT_TIME -> "Ngoài ca làm việc";
            case REJECTED -> "Từ chối";
        };
    }
}
