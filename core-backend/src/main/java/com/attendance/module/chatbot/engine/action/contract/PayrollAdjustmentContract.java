package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionType;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class PayrollAdjustmentContract implements ActionContract {

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_PAYROLL_ADJUSTMENT_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Tạo đơn đề nghị điều chỉnh lương";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("payPeriod", "discrepancyType");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("reason", "reportedAmount", "claimedAmount");
    }
}
