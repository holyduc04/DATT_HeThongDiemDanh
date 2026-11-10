package com.attendance.module.chatbot.engine.action;

import com.attendance.module.auth.model.User;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Động cơ thẩm định điều kiện tiên quyết và các yếu tố phụ thuộc (Precondition Dependency Evaluator)
 * trước khi khởi tạo hoặc đề xuất tác vụ nghỉ phép / đổi ca.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActionDependencyEvaluator {

    @Autowired(required = false)
    private final UserShiftScheduleRepository scheduleRepository;

    @Autowired(required = false)
    private final AnnualLeaveService annualLeaveService;

    @Autowired(required = false)
    private final LeaveRequestRepository leaveRequestRepository;

    @Autowired(required = false)
    private final AtomicScheduleSegmenter atomicScheduleSegmenter;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Data
    @Builder
    public static class DependencyCheckReport {
        private boolean eligible;
        private boolean hasShiftAssigned;
        private String shiftName;
        private String shiftTime;
        private long availableLeaveDays;
        private int deductibleWorkingDays;
        private boolean isOutOfBalance;
        private String recommendedLeaveType;
        private double advanceNoticeHours;
        private boolean isShortNotice;
        private String managerName;
        private String managerEmail;
        private long overlappingRequestsCount;
        private String holePunchingExplanation;
        private boolean isAllHoles;
        private String formattedAdvisoryText;
    }

    public DependencyCheckReport evaluateLeaveDependencies(User user, LocalDate startDate, LocalDate endDate, String originalReason) {
        if (user == null || startDate == null || endDate == null) {
            return DependencyCheckReport.builder().eligible(false).build();
        }

        LocalDateTime now = LocalDateTime.now();
        int currentYear = startDate.getYear();

        // 1. Kiểm tra Lịch ca làm việc thực tế (Shift Schedule Dependency)
        boolean hasShift = false;
        String shiftName = "Chưa có ca phân bổ";
        String shiftTime = "08:00 - 17:00 (Dự kiến)";
        if (scheduleRepository != null && user.getId() != null) {
            try {
                List<UserShiftSchedule> schedules = scheduleRepository.findByUserIdAndScheduleDateBetween(
                        user.getId(), Date.valueOf(startDate), Date.valueOf(endDate));
                if (!schedules.isEmpty()) {
                    hasShift = true;
                    UserShiftSchedule primary = schedules.get(0);
                    if (primary.getShift() != null) {
                        shiftName = primary.getShift().getShiftName();
                        if (primary.getShift().getStartTime() != null && primary.getShift().getEndTime() != null) {
                            shiftTime = primary.getShift().getStartTime() + " - " + primary.getShift().getEndTime();
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Lỗi kiểm tra ca làm việc: {}", e.getMessage());
            }
        }

        // 2. Phân đoạn nguyên tử và phát hiện đục lỗ
        SlicingResult slicing = null;
        if (atomicScheduleSegmenter != null && user.getId() != null) {
            try {
                slicing = atomicScheduleSegmenter.slice(user.getId(), startDate, endDate);
            } catch (Exception e) {
                log.warn("Lỗi phân đoạn ca: {}", e.getMessage());
            }
        }

        int deductibleDays = slicing != null ? slicing.getActualDeductibleDays() : 1;
        boolean allHoles = slicing != null && slicing.isAllHoles();
        String holeNote = slicing != null ? slicing.getExemptExplanation() : null;

        // 3. Kiểm tra Quỹ phép năm & Chính sách hưởng lương
        long availableDays = 0;
        if (annualLeaveService != null && user.getId() != null) {
            try {
                var balance = annualLeaveService.balance(user.getId(), currentYear);
                if (balance != null) {
                    availableDays = balance.availableDays();
                }
            } catch (Exception e) {
                log.warn("Lỗi tra cứu phép năm: {}", e.getMessage());
            }
        }

        boolean outOfBalance = deductibleDays > availableDays;
        String recommendedType = outOfBalance ? "Nghỉ không hưởng lương" : "Nghỉ phép năm";

        // 4. Kiểm tra Thời hạn báo trước (Lead-time Policy)
        LocalDateTime shiftStartDateTime = startDate.atTime(8, 0); // Giả định 08:00 sáng
        double noticeHours = Duration.between(now, shiftStartDateTime).toMinutes() / 60.0;
        boolean shortNotice = noticeHours < 24.0;

        // 5. Kiểm tra Xung đột dòng thời gian (Overlapping Requests)
        long overlapCount = 0;
        if (leaveRequestRepository != null && user.getId() != null) {
            try {
                overlapCount = leaveRequestRepository.countOverlappingRequests(
                        user.getId(), Date.valueOf(startDate), Date.valueOf(endDate));
            } catch (Exception e) {
                log.warn("Lỗi kiểm tra đơn trùng: {}", e.getMessage());
            }
        }

        // 6. Xác định Người duyệt tiếp nhận (Approval Hierarchy)
        String managerName = "Trưởng phòng phụ trách";
        String managerEmail = "manager@congty.com";
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getManager() != null) {
            managerName = user.getDepartmentEntity().getManager().getFullName();
            managerEmail = user.getDepartmentEntity().getManager().getEmail();
        } else if (user.getBranch() != null && user.getBranch().getManager() != null) {
            managerName = user.getBranch().getManager().getFullName();
            managerEmail = user.getBranch().getManager().getEmail();
        }

        // 7. Soạn bài tư vấn mạch lạc đầy đủ 5 phụ thuộc
        StringBuilder advisory = new StringBuilder();

        if (allHoles) {
            advisory.append(String.format("Chào bạn, hệ thống đã kiểm tra lịch ca của bạn trong khoảng ngày **%s đến %s**:\n\n",
                    startDate.format(DATE_FMT), endDate.format(DATE_FMT)));
            advisory.append(String.format("🎉 **Bạn không cần phải nộp đơn xin nghỉ!**\n"));
            advisory.append(String.format("Lý do: Toàn bộ thời gian này là **ngày nghỉ ca xoay tua / ngày lễ** của bạn (%s). Bạn được nghỉ tự nhiên mà không bị trừ bất kỳ ngày phép năm nào.",
                    holeNote != null ? holeNote : "Lịch nghỉ theo ca"));
            return DependencyCheckReport.builder()
                    .eligible(false)
                    .isAllHoles(true)
                    .holePunchingExplanation(holeNote)
                    .formattedAdvisoryText(advisory.toString())
                    .build();
        }

        advisory.append(String.format("Chào bạn, hệ thống đã rà soát **5 điều kiện phụ thuộc trước khi tạo đơn** cho ngày **%s**:\n\n",
                startDate.format(DATE_FMT)));

        // Mục 1: Lịch ca
        if (hasShift) {
            advisory.append(String.format("📋 **1. Lịch ca làm việc:** Ngày mai bạn có lịch làm việc: **%s (%s)**.\n", shiftName, shiftTime));
        } else {
            advisory.append("📋 **1. Lịch ca làm việc:** Chưa ghi nhận ca phân bổ chính thức trên hệ thống (tính theo ngày công chuẩn).\n");
        }

        // Mục 2: Quỹ phép
        if (outOfBalance) {
            advisory.append(String.format("💰 **2. Quỹ phép năm:** Số dư phép năm khả dụng của bạn hiện còn **%d ngày** (cần nghỉ %d ngày). Theo quy chế công ty, đơn này sẽ được tự động chuyển sang diện **%s**.\n",
                    availableDays, deductibleDays, recommendedType));
        } else {
            advisory.append(String.format("💰 **2. Quỹ phép năm:** Bạn còn **%d ngày phép năm** khả dụng (đủ để trừ %d ngày nghỉ theo đơn).\n",
                    availableDays, deductibleDays));
        }

        // Mục 3: Lead-time
        if (shortNotice) {
            advisory.append(String.format("⏳ **3. Thời hạn báo trước (Lead-time):** Bạn đang gửi yêu cầu trước khoảng **%.1f giờ** (dưới 24h quy định cho nghỉ thông thường). Đơn sẽ cần nêu rõ lý do đột xuất để quản lý dễ dàng phê duyệt.\n",
                    Math.max(0, noticeHours)));
        } else {
            advisory.append(String.format("⏳ **3. Thời hạn báo trước:** Đảm bảo thời gian báo trước (trước %.1f giờ).\n", noticeHours));
        }

        // Mục 4: Đơn trùng
        if (overlapCount > 0) {
            advisory.append(String.format("⚠️ **4. Đơn trùng lặp:** Hệ thống phát hiện bạn đã có **%d đơn khác** đang chờ duyệt hoặc đã duyệt trong khoảng thời gian này.\n", overlapCount));
        } else {
            advisory.append("🛡️ **4. Kiểm tra trùng lặp:** Không có xung đột lịch ca hoặc đơn trùng lặp nào khác.\n");
        }

        // Mục 5: Người duyệt
        advisory.append(String.format("👤 **5. Người tiếp nhận duyệt:** Đơn sẽ được gửi trực tiếp đến Quản lý: **%s** (%s).\n\n", managerName, managerEmail));

        // Hướng dẫn & Đề xuất hỗ trợ
        advisory.append("💡 **Các cách giải quyết bạn có thể lựa chọn:**\n");
        advisory.append("• **Cách 1 (Chủ động):** Bạn có thể tự nộp đơn trên giao diện tại mục **Nghỉ phép** hoặc gọi điện/nhắn tin trực tiếp cho Quản lý **").append(managerName).append("**.\n");
        advisory.append(String.format("• **Cách 2 (Trợ lý hỗ trợ):** Nếu bạn muốn xử lý nhanh, mình có thể **tạo sẵn dự thảo %s** với đầy đủ thông số đã rà soát ở trên.\n\n", recommendedType));
        advisory.append("👉 **Bạn có muốn mình tạo đơn giúp bạn không?** *(Trả lời **'Có'** hoặc **'Tạo giúp tôi'** để mở biểu mẫu xác nhận)*.");

        return DependencyCheckReport.builder()
                .eligible(overlapCount == 0)
                .hasShiftAssigned(hasShift)
                .shiftName(shiftName)
                .shiftTime(shiftTime)
                .availableLeaveDays(availableDays)
                .deductibleWorkingDays(deductibleDays)
                .isOutOfBalance(outOfBalance)
                .recommendedLeaveType(recommendedType)
                .advanceNoticeHours(noticeHours)
                .isShortNotice(shortNotice)
                .managerName(managerName)
                .managerEmail(managerEmail)
                .overlappingRequestsCount(overlapCount)
                .holePunchingExplanation(holeNote)
                .isAllHoles(allHoles)
                .formattedAdvisoryText(advisory.toString())
                .build();
    }
}
