package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionType;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class LeaveRequestContract implements ActionContract {

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_LEAVE_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Tạo đơn xin nghỉ phép";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("startDate", "endDate", "leaveTypeName");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("reason", "acceptUnpaidExcess");
    }
}
