package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.engine.tool.DomainContextCoordinator;
import com.attendance.module.chatbot.engine.tool.DomainContextRequest;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@NoArgsConstructor
public class PayrollAdjustmentContract implements ActionContract {

    public static final String DOMAIN = "PAYROLL";
    private static final Pattern PERIOD_PATTERN = Pattern.compile("(\\d{1,2})\\s*[/\\-]\\s*(\\d{4})");

    @Autowired(required = false)
    private DomainContextCoordinator domainContextCoordinator;

    public PayrollAdjustmentContract(DomainContextCoordinator domainContextCoordinator) {
        this.domainContextCoordinator = domainContextCoordinator;
    }

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_PAYROLL_ADJUSTMENT_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Đơn đề nghị điều chỉnh lương";
    }

    @Override
    public String getDescription() {
        return "Tạo đơn khiếu nại hoặc đề nghị rà soát, điều chỉnh bảng lương / phụ cấp / ngày công tính lương.";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("payPeriod", "discrepancyType");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("reason", "reportedAmount", "claimedAmount");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("payPeriod", "Kỳ lương", SlotDefinition.SlotDataType.TEXT,
                        "Tháng/năm kỳ lương cần rà soát, ví dụ 11/2026")
                        .withAliases("period", "month", "payrollPeriod"),
                SlotDefinition.required("discrepancyType", "Khoản mục sai lệch", SlotDefinition.SlotDataType.TEXT,
                        "Loại sai lệch lương hoặc phụ cấp cần điều chỉnh"),
                SlotDefinition.optional("reason", "Chi tiết kiến nghị", SlotDefinition.SlotDataType.TEXT,
                        "Diễn giải chi tiết số liệu thực tế và số liệu mong muốn")
        );
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        String payPeriodStr = String.valueOf(enriched.getOrDefault("payPeriod", "")).trim();
        YearMonth parsedYm = parseYearMonth(payPeriodStr);

        LocalDate today = LocalDate.now();
        if (parsedYm != null && parsedYm.isAfter(YearMonth.from(today))) {
            return ActionEvaluationResult.rejected(
                    "Kỳ lương " + payPeriodStr + " nằm ở tương lai nên chưa phát sinh dữ liệu công hay bảng lương để lập đơn đề nghị điều chỉnh.");
        }

        if (parsedYm != null && domainContextCoordinator != null && user != null && user.getId() != null) {
            ToolExecutionContext ctx = new ToolExecutionContext(user, today, Set.of(), null);
            Map<String, Object> board = domainContextCoordinator.resolveCausalChainIncludingSelf(
                    ctx,
                    DOMAIN,
                    Map.of(
                            DomainContextRequest.KEY_USER_ID, user.getId(),
                            DomainContextRequest.KEY_MONTH, parsedYm.getMonthValue(),
                            DomainContextRequest.KEY_YEAR, parsedYm.getYear()
                    ));

            Integer shiftDays = null;
            Integer workingDays = null;
            Boolean payslipIssued = null;

            if (board.get("SCHEDULE") instanceof Map<?, ?> sched && sched.get("scheduledShiftDays") instanceof Number n) {
                shiftDays = n.intValue();
            }
            if (board.get("ATTENDANCE") instanceof Map<?, ?> att && att.get("workingDays") instanceof Number n) {
                workingDays = n.intValue();
                enriched.put("recordedWorkingDays", workingDays);
            }
            if (board.get("PAYROLL") instanceof Map<?, ?> pay && pay.get("payslipIssued") instanceof Boolean b) {
                payslipIssued = b;
                enriched.put("payslipIssued", b);
            }

            if (shiftDays != null && shiftDays == 0
                    && (workingDays == null || workingDays == 0)
                    && Boolean.FALSE.equals(payslipIssued)) {
                return ActionEvaluationResult.noActionNeeded(
                        "Trong kỳ lương " + payPeriodStr + " bạn chưa phát sinh lịch phân ca, ngày công thực tế cũng như phiếu lương trên hệ thống nên không cần lập đơn đề nghị điều chỉnh lương.",
                        enriched);
            }
        }

        List<ActionEvaluationResult.DisplayField> fields = buildDefaultDisplayFields(enriched);
        if (enriched.get("recordedWorkingDays") != null) {
            fields.add(new ActionEvaluationResult.DisplayField("Số ngày công ghi nhận", enriched.get("recordedWorkingDays") + " ngày"));
        }
        String note = "Dự thảo đơn đề nghị điều chỉnh lương kỳ " + payPeriodStr + " đã sẵn sàng gửi phê duyệt.";
        return ActionEvaluationResult.ready(getTitle(), note, enriched, fields);
    }

    private static YearMonth parseYearMonth(String text) {
        if (text == null || text.isBlank()) return null;
        Matcher m = PERIOD_PATTERN.matcher(text);
        if (m.find()) {
            try {
                int month = Integer.parseInt(m.group(1));
                int year = Integer.parseInt(m.group(2));
                if (month >= 1 && month <= 12 && year >= 2000 && year <= 2100) {
                    return YearMonth.of(year, month);
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    @Override
    public String getConfirmButtonText() {
        return "Gửi đề nghị điều chỉnh";
    }
}
