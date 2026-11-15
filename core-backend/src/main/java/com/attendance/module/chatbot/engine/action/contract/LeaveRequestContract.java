package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionDependencyEvaluator;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
@NoArgsConstructor
public class LeaveRequestContract implements ActionContract {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired(required = false)
    private ActionDependencyEvaluator actionDependencyEvaluator;

    public LeaveRequestContract(ActionDependencyEvaluator actionDependencyEvaluator) {
        this.actionDependencyEvaluator = actionDependencyEvaluator;
    }

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_LEAVE_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Đơn xin nghỉ phép";
    }

    @Override
    public String getDescription() {
        return "Tạo đơn xin nghỉ phép năm, nghỉ ốm, nghỉ việc riêng hoặc nghỉ không hưởng lương theo khoảng ngày cụ thể.";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("startDate", "endDate");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("leaveTypeName", "reason", "acceptUnpaidExcess");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("startDate", "Ngày bắt đầu nghỉ", SlotDefinition.SlotDataType.DATE,
                        "Ngày bắt đầu nghỉ định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ ngày, tuyệt đối không tự đoán)"),
                SlotDefinition.required("endDate", "Ngày kết thúc nghỉ", SlotDefinition.SlotDataType.DATE,
                        "Ngày kết thúc nghỉ định dạng YYYY-MM-DD (nếu nghỉ 1 ngày thì bằng startDate; chỉ điền khi người dùng nêu rõ ngày)"),
                SlotDefinition.optional("leaveTypeName", "Loại hình nghỉ", SlotDefinition.SlotDataType.TEXT,
                        "Nghỉ phép năm | Nghỉ ốm | Nghỉ việc riêng | Nghỉ không hưởng lương"),
                SlotDefinition.optional("reason", "Lý do xin nghỉ", SlotDefinition.SlotDataType.TEXT,
                        "Lý do xin nghỉ cụ thể do nhân viên cung cấp")
        );
    }

    @Override
    public Map<String, Object> enrichDefaults(User user, Map<String, Object> payload) {
        Map<String, Object> enriched = ActionContract.super.enrichDefaults(user, payload);
        if (enriched.get("startDate") != null && (enriched.get("endDate") == null || String.valueOf(enriched.get("endDate")).isBlank())) {
            enriched.put("endDate", enriched.get("startDate"));
        }
        enriched.putIfAbsent("leaveTypeName", "Nghỉ phép năm");
        enriched.putIfAbsent("reason", "Việc cá nhân");
        return enriched;
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(String.valueOf(enriched.get("startDate")));
            end = LocalDate.parse(String.valueOf(enriched.get("endDate")));
        } catch (Exception e) {
            return ActionEvaluationResult.rejected("Định dạng ngày nghỉ không hợp lệ. Vui lòng cung cấp lại ngày bắt đầu và ngày kết thúc.");
        }
        if (end.isBefore(start)) {
            LocalDate tmp = start;
            start = end;
            end = tmp;
            enriched.put("startDate", start.toString());
            enriched.put("endDate", end.toString());
        }

        String rawReason = String.valueOf(enriched.getOrDefault("reason", "Việc cá nhân"));
        boolean hasExplicitReason = rawReason != null && !rawReason.isBlank() && !"Việc cá nhân".equalsIgnoreCase(rawReason);

        String titleOverride = getTitle();
        String summaryNote = String.format("Dự kiến nghỉ từ %s đến %s.", start.format(DATE_FMT), end.format(DATE_FMT));
        String draftStatus = "READY_TO_SUBMIT";

        if (actionDependencyEvaluator != null && user != null) {
            var report = actionDependencyEvaluator.evaluateLeaveDependencies(user, start, end, rawReason, hasExplicitReason);
            enriched.put("managerName", report.getManagerName());
            enriched.put("managerEmail", report.getManagerEmail());
            enriched.put("availableLeaveDays", report.getAvailableLeaveDays());
            enriched.put("workingDays", report.getDeductibleWorkingDays());
            enriched.put("hasShiftAssigned", report.isHasShiftAssigned());
            enriched.put("shortNotice", report.isShortNotice());
            enriched.put("advanceNoticeHours", report.getAdvanceNoticeHours());

            if (report.isAllHoles()) {
                return ActionEvaluationResult.noActionNeeded(report.getFormattedAdvisoryText(), enriched);
            }

            if (report.isOutOfBalance()) {
                enriched.put("leaveTypeName", report.getRecommendedLeaveType());
                titleOverride = "Đơn xin " + report.getRecommendedLeaveType().toLowerCase();
                summaryNote = String.format(
                        "Đã tự động chuyển sang diện %s do số dư phép năm khả dụng (%d ngày) không đủ để trừ %d ngày làm việc.",
                        report.getRecommendedLeaveType(), report.getAvailableLeaveDays(), report.getDeductibleWorkingDays());
            } else {
                summaryNote = String.format("Nghỉ %d ngày làm việc thực tế (Quỹ phép khả dụng: %d ngày).",
                        report.getDeductibleWorkingDays(), report.getAvailableLeaveDays());
            }
        }

        List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
        fields.add(new ActionEvaluationResult.DisplayField("Thời gian",
                start.equals(end) ? start.format(DATE_FMT) : start.format(DATE_FMT) + " -> " + end.format(DATE_FMT)));
        if (enriched.get("workingDays") != null) {
            fields.add(new ActionEvaluationResult.DisplayField("Số ngày tính trừ", enriched.get("workingDays") + " ngày"));
        }
        fields.add(new ActionEvaluationResult.DisplayField("Loại nghỉ", String.valueOf(enriched.get("leaveTypeName"))));
        fields.add(new ActionEvaluationResult.DisplayField("Lý do", rawReason));
        if (enriched.get("managerName") != null) {
            fields.add(new ActionEvaluationResult.DisplayField("Người tiếp nhận duyệt", String.valueOf(enriched.get("managerName"))));
        }

        return new ActionEvaluationResult(true, false, draftStatus, titleOverride, summaryNote, summaryNote, enriched, fields);
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/employee/leaves";
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận gửi đơn";
    }
}
