package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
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
                        "Tháng/năm kỳ lương cần rà soát, ví dụ 11/2026"),
                SlotDefinition.required("discrepancyType", "Khoản mục sai lệch", SlotDefinition.SlotDataType.TEXT,
                        "Loại sai lệch lương hoặc phụ cấp cần điều chỉnh"),
                SlotDefinition.optional("reason", "Chi tiết kiến nghị", SlotDefinition.SlotDataType.TEXT,
                        "Diễn giải chi tiết số liệu thực tế và số liệu mong muốn")
        );
    }

    @Override
    public String getConfirmButtonText() {
        return "Gửi đề nghị điều chỉnh";
    }
}
