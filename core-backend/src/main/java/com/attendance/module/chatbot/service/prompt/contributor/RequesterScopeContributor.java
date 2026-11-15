package com.attendance.module.chatbot.service.prompt.contributor;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.AttendanceSummaryContext;
import com.attendance.module.chatbot.context.LeaveSummaryContext;
import com.attendance.module.chatbot.context.PayrollSummaryContext;
import com.attendance.module.chatbot.context.ShiftScheduleContext;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.service.UserPersonalContextService;
import com.attendance.module.chatbot.service.prompt.PromptAssemblyContext;
import com.attendance.module.chatbot.service.prompt.PromptContextContributor;
import com.attendance.module.chatbot.service.prompt.PromptSection;
import com.attendance.module.schedule.model.Shift;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Đóng góp hồ sơ cá nhân & phạm vi vai trò hợp lệ của người đang hỏi (order = 30).
 */
@Component
public class RequesterScopeContributor implements PromptContextContributor {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final UserPersonalContextService userPersonalContextService;

    @Autowired
    public RequesterScopeContributor(@Autowired(required = false) UserPersonalContextService userPersonalContextService) {
        this.userPersonalContextService = userPersonalContextService;
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public Optional<PromptSection> contribute(PromptAssemblyContext context) {
        User user = context.currentUser();
        UserInquiryContext ctx = context.inquiryContext();
        if (user == null && ctx == null) {
            return Optional.empty();
        }
        StringBuilder sb = new StringBuilder();
        if (user != null) {
            String fullName = user.getFullName() != null ? user.getFullName() : "Cán bộ nhân viên";
            String email = user.getEmail() != null ? user.getEmail() : "";
            String role = user.getRole() != null ? user.getRole() : "ROLE_EMPLOYEE";
            sb.append(String.format("Người đang hỏi: %s (Email: %s | Vai trò hệ thống: %s)\n", fullName, email, role));
        }

        if (user != null && userPersonalContextService != null) {
            String personalContext = userPersonalContextService.formatContextForPrompt(user);
            if (personalContext != null && !personalContext.isBlank()) {
                sb.append(personalContext.trim()).append("\n");
            }
        }

        if (ctx != null) {
            if (ctx.temporal() != null && ctx.temporal().systemNow() != null) {
                sb.append(String.format("Thời gian hệ thống: %s\n",
                        ctx.temporal().systemNow().format(DateTimeFormatter.ofPattern("HH:mm:ss dd/MM/yyyy"))));
            }
            if (ctx.directory() != null) {
                sb.append(String.format("Quản lý trực tiếp: %s (Email: %s) | Phòng ban: %s\n",
                        ctx.directory().managerName(), ctx.directory().managerEmail(), ctx.directory().userDepartmentName()));
            }
            if (ctx.shift() != null && ctx.shift().hasShift() && ctx.shift().shift() != null) {
                Shift shift = ctx.shift().shift();
                sb.append(String.format("Ca hôm nay (%s): %s (%s - %s, linh hoạt %d phút)\n",
                        LocalDate.now().format(DATE_FMT), shift.getShiftName(),
                        shift.getStartTime().format(TIME_FMT), shift.getEndTime().format(TIME_FMT),
                        ctx.shift().gracePeriodMinutes()));
            } else {
                sb.append(String.format("Ca hôm nay (%s): Không có ca làm việc (ngày nghỉ theo lịch)\n",
                        LocalDate.now().format(DATE_FMT)));
            }
            if (ctx.metadata() != null) {
                Object tmShiftObj = ctx.metadata().get("tomorrowShift");
                if (tmShiftObj instanceof ShiftScheduleContext tmShift && tmShift.hasShift() && tmShift.shift() != null) {
                    Shift s = tmShift.shift();
                    sb.append(String.format("Ca ngày mai (%s): %s (%s - %s)\n",
                            LocalDate.now().plusDays(1).format(DATE_FMT), s.getShiftName(),
                            s.getStartTime().format(TIME_FMT), s.getEndTime().format(TIME_FMT)));
                }
                Object weekly = ctx.metadata().get("weeklySchedule");
                if (weekly != null) {
                    sb.append("Lịch tuần này:\n").append(weekly).append("\n");
                }
            }
            if (ctx.attendance() != null) {
                AttendanceSummaryContext att = ctx.attendance();
                sb.append(String.format("Chấm công cá nhân: Hôm nay: %s | Check-in: %s | Check-out: %s. Tháng này: %d ngày, muộn %d lần.\n",
                        att.todayStatus(), att.todayCheckIn(), att.todayCheckOut(),
                        att.monthWorkingDays(), att.monthLateCount()));
            }
            if (ctx.leave() != null) {
                LeaveSummaryContext leave = ctx.leave();
                sb.append(String.format("Nghỉ phép & đơn từ: Quỹ phép năm khả dụng: %d ngày (đang giữ chỗ: %d ngày). Số đơn gần đây: %d đơn.\n",
                        leave.availableDays(), leave.reservedDays(), leave.recentRequests().size()));
            }
            if (ctx.payroll() != null && (ctx.payroll().baseSalary().isPresent() || ctx.payroll().standardWorkingDays() > 0)) {
                PayrollSummaryContext pay = ctx.payroll();
                String salaryStr = pay.baseSalary().isPresent()
                        ? String.format("%,.0f VNĐ", pay.baseSalary().get())
                        : "Chưa cấu hình";
                sb.append(String.format("Lương & công chuẩn: Lương cơ bản: %s | Công chuẩn tháng %d/%d: %.1f ngày (thực tế: %.1f ngày) | Trạng thái: %s.\n",
                        salaryStr, pay.month(), pay.year(), pay.standardWorkingDays(), pay.actualWorkingDays(), pay.status()));
            }
            if (ctx.privacyViolationDetected()) {
                sb.append(String.format("[CẢNH BÁO BẢO MẬT PHÂN QUYỀN RBAC]: %s\n", ctx.privacyViolationMessage()));
            }
        }

        String text = sb.toString().trim();
        return Optional.of(new PromptSection("REQUESTER_SCOPE",
                "HỒ SƠ & PHẠM VI QUYỀN CỦA NGƯỜI ĐANG HỎI", text, order()));
    }
}
