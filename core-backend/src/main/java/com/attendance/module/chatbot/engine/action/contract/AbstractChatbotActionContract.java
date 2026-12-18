package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionExecutionPort;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.Map;

/**
 * Lớp nền dùng chung (Template Method) cho các {@link ActionContract} thực thi qua Chatbot.
 * <p>
 * Gom toàn bộ bước tiền kiểm lặp lại về một chỗ:
 * 1. Xác thực phiên đăng nhập {@code actor} và nạp bản ghi {@link User} mới nhất.
 * 2. Chuẩn hóa {@code slots} qua {@link #enrichDefaults(User, Map)}.
 * 3. Cung cấp cổng kiểm tra khóa kỳ công ({@link #checkTimesheetGate}) và các helper parse chuẩn.
 */
public abstract class AbstractChatbotActionContract implements ActionContract, ActionExecutionPort {

    @Autowired(required = false)
    protected UserRepository userRepository;

    @Autowired(required = false)
    protected TimesheetRequestGateService timesheetRequestGateService;

    @Override
    public final ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        if (user == null || user.getId() == null) {
            return ActionEvaluationResult.rejected("Không xác định được tài khoản đang đăng nhập.");
        }
        User freshUser = resolveFreshUser(user);
        Map<String, Object> enriched = enrichDefaults(freshUser, slots);
        try {
            return evaluateBusinessRules(freshUser, enriched);
        } catch (AppException ex) {
            return ActionEvaluationResult.rejected(ex.getMessage());
        }
    }

    @Override
    public final Long execute(User actor, Map<String, Object> payload) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người thực hiện.");
        }
        User freshActor = resolveFreshUser(actor);
        Map<String, Object> safePayload = payload != null ? payload : Map.of();
        return executeBusinessAction(freshActor, safePayload);
    }

    protected abstract ActionEvaluationResult evaluateBusinessRules(User actor, Map<String, Object> enrichedSlots);

    protected abstract Long executeBusinessAction(User actor, Map<String, Object> payload);

    /**
     * Cổng kiểm tra khóa kỳ công dùng chung cho mọi tác vụ đụng đến ngày công
     * (Nghỉ phép, OT, Đổi ca, Giải trình, Thu hồi đơn). Trả về thông báo lỗi nếu kỳ công đã chốt, null nếu hợp lệ.
     */
    protected String checkTimesheetGate(User actor, LocalDate startDate, LocalDate endDate) {
        if (timesheetRequestGateService == null || actor == null || startDate == null) {
            return null;
        }
        LocalDate effectiveEnd = endDate != null ? endDate : startDate;
        try {
            timesheetRequestGateService.assertOpenForRequest(startDate, effectiveEnd, actor.getDepartmentId());
            return null;
        } catch (AppException ex) {
            return ex.getMessage();
        }
    }

    protected User resolveFreshUser(User user) {
        if (user == null || user.getId() == null || userRepository == null) {
            return user;
        }
        return userRepository.findById(user.getId()).orElse(user);
    }

    protected String trimStr(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
