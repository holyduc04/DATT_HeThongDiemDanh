package com.attendance.module.attendance.scheduler;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.auth.model.User;
import com.attendance.enums.UserRole;
import com.attendance.enums.AccountStatus;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.EmailService;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.WorkingDayService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.attendance.module.schedule.model.Shift;
import com.attendance.module.attendance.service.AttendanceService;

@Component
@RequiredArgsConstructor
public class AttendanceScheduler {

    private final UserRepository userRepository;
    private final AttendanceRepository attendanceRepository;
    private final EmailService emailService;
    private final WorkingDayService workingDayService;
    private final AttendanceService attendanceService;
    private final com.attendance.module.schedule.repository.UserShiftScheduleRepository scheduleRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private EffectiveDayRuleService effectiveDayRuleService;

    /**
     * Quét bù ngay khi ứng dụng khởi động xong để chốt mọi ca mở quá hạn từ các ngày trước
     * (tránh treo ca cũ khi server/Docker tắt qua đêm hoặc qua cuối tuần).
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void sweepOverdueForgotCheckoutsOnStartup() {
        int closed = sweepOverdueForgotCheckouts(false);
        if (closed > 0) {
            System.out.println("=== [STARTUP SWEEP] Đã tự động chốt " + closed + " ca quên Check-out từ các ngày trước ===");
        }
    }

    /**
     * Quét và chốt FORGOT_CHECKOUT cho TẤT CẢ nhân sự (bao gồm cả Admin & Giám đốc) đang có ca mở quá hạn.
     * @param includeTodayDayShifts true khi chạy cron 23:00 cuối ngày để chốt luôn ca ngày hôm nay.
     */
    @Transactional
    public int sweepOverdueForgotCheckouts(boolean includeTodayDayShifts) {
        LocalDate todayLocal = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();
        Date today = Date.valueOf(todayLocal);
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd/MM/yyyy");

        List<User> allUsers = userRepository.findAll();
        List<Attendance> toClose = new ArrayList<>();

        for (User user : allUsers) {
            Optional<Attendance> activeCheckIn = attendanceRepository.findActiveCheckInForCheckOut(user.getId());
            if (activeCheckIn.isEmpty()) {
                continue;
            }
            Attendance active = activeCheckIn.get();
            if (active.getStatus() == AttendanceStatus.APPROVED_LEAVE || active.getDate() == null) {
                continue;
            }
            LocalDate activeDate = active.getDate().toLocalDate();
            Shift shift = active.getShift();
            boolean isOvernight = shift != null && shift.getStartTime() != null && shift.getEndTime() != null
                    && shift.getEndTime().isBefore(shift.getStartTime());

            if (activeDate.equals(todayLocal)) {
                // Trong ngày hôm nay: chỉ chốt ca ngày khi chạy cron cuối ngày (23:00), luôn bỏ qua ca đêm đang chạy
                if (!includeTodayDayShifts || isOvernight) {
                    continue;
                }
            } else if (activeDate.equals(todayLocal.minusDays(1)) && isOvernight) {
                // Ca đêm bắt đầu từ hôm qua: chỉ chốt nếu đã quá giờ kết thúc ca đêm + 2 giờ ân hạn
                LocalDateTime overnightCutoff = LocalDateTime.of(todayLocal, shift.getEndTime()).plusHours(2);
                if (now.isBefore(overnightCutoff)) {
                    continue;
                }
            } else if (activeDate.isAfter(todayLocal)) {
                continue;
            }

            active.setStatus(AttendanceStatus.FORGOT_CHECKOUT);
            active.setNote("Hệ thống tự động chốt ca do nhân viên quên Check-out cuối ca.");
            toClose.add(active);

            try {
                emailService.sendForgotCheckOutEmail(user.getEmail(), user.getFullName(), sdf.format(active.getDate()));
            } catch (Exception e) {
                System.out.println("-> [LỖI MAIL] Đã chốt QUÊN CHECK-OUT nhưng lỗi gửi email: " + user.getFullName());
            }
        }

        if (!toClose.isEmpty()) {
            attendanceRepository.saveAll(toClose);
        }
        return toClose.size();
    }

    // Tự động quét vào lúc 23:00 hàng ngày
    @Scheduled(cron = "${attendance.scheduler.cron:0 0 23 * * *}")
    @Transactional
    public void autoCheckDailyAttendance() {
        System.out.println("\n=== [CRON JOB] BẮT ĐẦU QUÉT TỰ ĐỘNG CHỐT CÔNG CUỐI NGÀY ===");

        LocalDate todayLocalDate = LocalDate.now();

        if (effectiveDayRuleService == null && !workingDayService.isEffectiveWorkingDay(todayLocalDate)) {
            int closed = sweepOverdueForgotCheckouts(true);
            System.out.println("-> Hôm nay là ngày nghỉ, bỏ qua sinh vắng mặt; đã chốt " + closed + " ca quên Check-out.");
            System.out.println("=== [CRON JOB] KẾT THÚC QUÉT DỮ LIỆU ===\n");
            return;
        }

        Date today = Date.valueOf(todayLocalDate);

        // Tối ưu hiệu năng: Lấy dữ liệu 1 lần lên RAM xử lý
        List<User> allUsers = userRepository.findAll();
        List<Attendance> todayAttendances = attendanceRepository.findByDate(today);

        List<Attendance> recordsToSave = new ArrayList<>();
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd/MM/yyyy");
        String dateStr = sdf.format(today);

        for (User user : allUsers) {
            // Chỉ bỏ qua Quản trị viên, Ban Lãnh Đạo và nhân sự nghỉ việc ở bước tự sinh ABSENT
            UserRole role = UserRole.fromValue(user.getRole());
            if (role == UserRole.ADMIN || role == UserRole.EXECUTIVE
                    || user.getStatus() != AccountStatus.ACTIVE) {
                continue;
            }

            var schedules = scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(user.getId(), today);
            for (var schedule : schedules) {
                Shift shift = schedule.getShift();
                if (shift.getEndTime().isBefore(shift.getStartTime())) continue;
                boolean isWorkingForUserShift = effectiveDayRuleService != null
                        ? effectiveDayRuleService.resolve(user, todayLocalDate, shift).isWorkingDay()
                        : workingDayService.isEffectiveWorkingDay(todayLocalDate);
                if (!isWorkingForUserShift) {
                    continue;
                }
                boolean present = todayAttendances.stream().anyMatch(a -> a.getUser().getId().equals(user.getId())
                        && a.getShift() != null && a.getShift().getId().equals(shift.getId()));
                if (!present) {
                    recordsToSave.add(Attendance.builder().user(user).shift(shift)
                            .date(today).status(com.attendance.enums.AttendanceStatus.ABSENT)
                            .note("Hệ thống ghi nhận vắng mặt cho ca đã phân công.").build());
                    try {
                        emailService.sendAbsenceWarningEmail(user.getEmail(), user.getFullName(), dateStr);
                    } catch (Exception e) {
                        System.out.println("Cannot send absence email: " + e.getMessage());
                    }
                }
            }
        }

        // Thực thi cập nhật/thêm mới đồng loạt xuống Database
        if (!recordsToSave.isEmpty()) {
            attendanceRepository.saveAll(recordsToSave);
        }

        // Chốt QUÊN CHECK-OUT cho TẤT CẢ nhân sự (không loại trừ ADMIN / EXECUTIVE)
        int closedForgot = sweepOverdueForgotCheckouts(true);
        System.out.println("\n-> Đã sinh " + recordsToSave.size() + " bản ghi vắng mặt và chốt " + closedForgot + " ca quên Check-out.");
        System.out.println("=== [CRON JOB] KẾT THÚC QUÉT DỮ LIỆU THÀNH CÔNG ===\n");
    }
}
