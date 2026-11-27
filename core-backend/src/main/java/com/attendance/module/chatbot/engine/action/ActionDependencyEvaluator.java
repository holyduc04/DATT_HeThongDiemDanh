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
        private boolean isAwaitingReason;
        private String formattedAdvisoryText;
    }

    public DependencyCheckReport evaluateLeaveDependencies(User user, LocalDate startDate, LocalDate endDate, String originalReason) {
        boolean hasExplicit = (originalReason != null && !originalReason.isBlank() && !originalReason.equalsIgnoreCase("Việc cá nhân"));
        return evaluateLeaveDependencies(user, startDate, endDate, originalReason, hasExplicit);
    }

    public DependencyCheckReport evaluateLeaveDependencies(User user, LocalDate startDate, LocalDate endDate, String originalReason, boolean hasExplicitReason) {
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

        int deductibleDays = slicing != null ? slicing.getActualDeductibleDays() : (hasShift ? 1 : 0);
        boolean allHoles = slicing != null ? slicing.isAllHoles() : !hasShift;
        String holeNote = slicing != null ? slicing.getExemptExplanation() : null;

        // Nếu không có ca phân bổ trong toàn bộ khoảng ngày yêu cầu -> Đánh dấu không có ca phân bổ (không bị trừ phép)
        if (!hasShift) {
            allHoles = true;
            deductibleDays = 0;
            holeNote = "Chưa có ca làm việc phân bổ trên hệ thống (ngày nghỉ theo lịch)";
        }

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

        boolean outOfBalance = (deductibleDays > 0) && (deductibleDays > availableDays);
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

        // 7. Soạn bài tư vấn súc tích, tự nhiên và đúng sự thật cho cả 1 ngày lẫn khoảng nhiều ngày (startDate..endDate)
        StringBuilder advisory = new StringBuilder();
        boolean isRange = !startDate.equals(endDate);
        String periodLabel = isRange
                ? String.format("trong toàn bộ khoảng thời gian từ ngày **%s** đến ngày **%s**",
                        startDate.format(DATE_FMT), endDate.format(DATE_FMT))
                : String.format("vào ngày **%s**", startDate.format(DATE_FMT));

        if (allHoles || !hasShift) {
            advisory.append(String.format(
                    "Chào bạn, hệ thống đã kiểm tra toàn bộ lịch phân ca %s và thấy rằng bạn **chưa có bất kỳ ca làm việc nào được phân công** trong suốt khoảng thời gian này.\n\n",
                    periodLabel));
            advisory.append(String.format(
                    "🎉 **Bạn không cần phải nộp đơn xin nghỉ** cho bất kỳ ngày nào %s, và sẽ không bị trừ ngày phép hay tính nghỉ không hưởng lương.\n\n",
                    isRange ? String.format("từ **%s** đến **%s**", startDate.format(DATE_FMT), endDate.format(DATE_FMT)) : "vào ngày này"));
            advisory.append(String.format("Nếu cần trao đổi thêm về lịch phân ca với quản lý, bạn có thể liên hệ trực tiếp **%s** (%s).",
                    managerName, managerEmail));
            return DependencyCheckReport.builder()
                    .eligible(false)
                    .hasShiftAssigned(false)
                    .shiftName(shiftName)
                    .shiftTime(shiftTime)
                    .availableLeaveDays(availableDays)
                    .deductibleWorkingDays(0)
                    .isOutOfBalance(false)
                    .recommendedLeaveType("Nghỉ phép")
                    .advanceNoticeHours(noticeHours)
                    .isShortNotice(shortNotice)
                    .managerName(managerName)
                    .managerEmail(managerEmail)
                    .overlappingRequestsCount(overlapCount)
                    .holePunchingExplanation(holeNote)
                    .isAllHoles(true)
                    .isAwaitingReason(false)
                    .formattedAdvisoryText(advisory.toString())
                    .build();
        }

        advisory.append(String.format("Chào bạn, %s bạn có lịch làm việc theo ca **%s** (%s) với **%d ngày làm việc thực tế**.\n",
                periodLabel, shiftName, shiftTime, deductibleDays));
        if (holeNote != null && !holeNote.isBlank()) {
            advisory.append(String.format("• **Các ngày không có ca (được miễn trừ không tính nghỉ):** %s.\n", holeNote));
        }

        if (outOfBalance) {
            advisory.append(String.format("• **Số dư phép năm:** Hiện còn **%d ngày**, nên theo quy chế đơn này sẽ tính là **%s**.\n",
                    availableDays, recommendedType));
        } else {
            advisory.append(String.format("• **Số dư phép năm:** Bạn còn **%d ngày** khả dụng (đủ để trừ %d ngày nghỉ).\n",
                    availableDays, deductibleDays));
        }

        if (shortNotice) {
            advisory.append(String.format("• **Thời gian báo trước:** Còn khoảng **%.1f giờ** (dưới 24h quy định), do đó cần nêu rõ lý do để Quản lý (**%s**) phê duyệt nhé.\n",
                    Math.max(0, noticeHours), managerName));
        } else {
            advisory.append(String.format("• **Người duyệt:** Đơn sẽ gửi trực tiếp tới Quản lý **%s**.\n", managerName));
        }

        if (overlapCount > 0) {
            advisory.append(String.format("⚠️ *Lưu ý: Bạn đã có %d đơn khác trong khoảng thời gian này.*\n", overlapCount));
        }

        if (!hasExplicitReason) {
            advisory.append(String.format("\n👉 **Bạn dự kiến nghỉ vì lý do gì** (ví dụ: việc gia đình, đi khám bệnh...) để mình hỗ trợ chuẩn bị đơn %s giúp bạn nhé?",
                    recommendedType.toLowerCase()));
        } else {
            advisory.append(String.format("\n👉 Mình đã ghi nhận lý do: **%s**. Bạn có muốn mình tạo dự thảo đơn **%s** gửi Quản lý **%s** không? *(Trả lời 'Có' hoặc 'Tạo giúp tôi' để mở biểu mẫu)*.",
                    originalReason, recommendedType, managerName));
        }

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
                .isAwaitingReason(!hasExplicitReason)
                .formattedAdvisoryText(advisory.toString())
                .build();
    }
}
