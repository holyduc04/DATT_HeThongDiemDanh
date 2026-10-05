package com.attendance.scheduler;

import com.attendance.model.Attendance;
import com.attendance.model.User;
import com.attendance.model.UserRole;
import com.attendance.model.AccountStatus;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.UserRepository;
import com.attendance.service.EmailService;
import com.attendance.service.WorkingDayService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.attendance.model.Shift;
import com.attendance.service.AttendanceService;

@Component
@RequiredArgsConstructor
public class AttendanceScheduler {

    private final UserRepository userRepository;
    private final AttendanceRepository attendanceRepository;
    private final EmailService emailService;
    private final WorkingDayService workingDayService;
    private final AttendanceService attendanceService;

    // Tự động quét vào lúc 23:00 hàng ngày
    @Scheduled(cron = "${attendance.scheduler.cron:0 0 23 * * *}")
    @Transactional
    public void autoCheckDailyAttendance() {
        System.out.println("\n=== [CRON JOB] BẮT ĐẦU QUÉT TỰ ĐỘNG CHỐT CÔNG CUỐI NGÀY ===");

        LocalDate todayLocalDate = LocalDate.now();

        if (!workingDayService.isWorkingDay(todayLocalDate)) {
            System.out.println("-> Hôm nay là ngày nghỉ, bỏ qua chốt công.");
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
            // Bỏ qua Quản trị viên, Ban Lãnh Đạo và những nhân viên đã nghỉ việc (INACTIVE)
            UserRole role = UserRole.fromValue(user.getRole());
            if (role == UserRole.ADMIN || role == UserRole.EXECUTIVE
                    || AccountStatus.fromValue(user.getStatus()) != AccountStatus.ACTIVE) {
                continue;
            }

            Shift effectiveShift = attendanceService.getEffectiveShift(user, today);
            boolean isOvernight = effectiveShift != null && effectiveShift.getEndTime().isBefore(effectiveShift.getStartTime());

            // Lọc tìm bản ghi điểm danh của User hiện tại trên RAM
            Optional<Attendance> todayRecord = todayAttendances.stream()
                    .filter(a -> a.getUser().getId().equals(user.getId()))
                    .findFirst();

            if (!isOvernight) {
                if (todayRecord.isEmpty()) {
                    // KHÔNG ĐI LÀM TRONG NGÀY (CHỐT VẮNG MẶT) - Chỉ áp dụng ca ngày
                    Attendance absentRecord = Attendance.builder()
                            .user(user)
                            .date(today)
                            .status(com.attendance.model.AttendanceStatus.ABSENT)
                            .note("Hệ thống tự động ghi nhận vắng mặt (Không check-in trong ngày).")
                            .build();

                    recordsToSave.add(absentRecord);

                    try {
                        emailService.sendAbsenceWarningEmail(user.getEmail(), user.getFullName(), dateStr);
                        System.out.println("-> [VẮNG MẶT] Đã chốt và gửi Email cho: " + user.getFullName() + " [" + user.getEmployeeCode() + "]");
                    } catch (Exception e) {
                        System.out.println("-> [LỖI MAIL] Đã chốt VẮNG MẶT nhưng lỗi gửi email: " + user.getFullName());
                    }
                }
            }

            // =======================================================
            // XỬ LÝ QUÊN CHECK-OUT
            // =======================================================
            // Lấy ca đang mở (có thể là hôm nay của ca ngày, hoặc hôm qua của ca đêm)
            Optional<Attendance> activeCheckIn = attendanceRepository.findActiveCheckInForCheckOut(user.getId());
            if (activeCheckIn.isPresent()) {
                Attendance active = activeCheckIn.get();
                // Nếu ca mở là của hôm nay VÀ là ca đêm -> Chưa hết ca, bỏ qua
                if (active.getDate().equals(today) && isOvernight) {
                    continue;
                }

                // Nếu không phải ca phép thì chốt Quên Check-out
                if (active.getStatus() != com.attendance.model.AttendanceStatus.APPROVED_LEAVE) {
                    active.setStatus(com.attendance.model.AttendanceStatus.FORGOT_CHECKOUT);
                    active.setNote("Hệ thống tự động chốt ca do nhân viên quên Check-out cuối ca.");
                    recordsToSave.add(active);

                    try {
                        emailService.sendForgotCheckOutEmail(user.getEmail(), user.getFullName(), sdf.format(active.getDate()));
                        System.out.println("-> [QUÊN CHECK-OUT] Đã chốt và gửi Email nhắc nhở cho: "
                                + user.getFullName() + " [" + user.getEmployeeCode() + "]");
                    } catch (Exception e) {
                        System.out.println("-> [LỖI MAIL] Đã chốt QUÊN CHECK-OUT nhưng lỗi gửi email: " + user.getFullName());
                    }
                }
            }
        }

        // Thực thi cập nhật/thêm mới đồng loạt xuống Database đúng 1 lần duy nhất
        if (!recordsToSave.isEmpty()) {
            attendanceRepository.saveAll(recordsToSave);
            System.out
                    .println("\n-> Đã xử lý và đồng bộ thành công " + recordsToSave.size() + " bản ghi vào hệ thống.");
        } else {
            System.out.println("\n-> Tuyệt vời! Hôm nay không có nhân sự nào vi phạm quy trình điểm danh.");
        }

        System.out.println("=== [CRON JOB] KẾT THÚC QUÉT DỮ LIỆU THÀNH CÔNG ===\n");
    }
}
