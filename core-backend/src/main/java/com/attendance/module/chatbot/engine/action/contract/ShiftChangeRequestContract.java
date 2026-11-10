package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionType;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ShiftChangeRequestContract implements ActionContract {

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_SHIFT_CHANGE_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Tạo yêu cầu đổi ca làm việc";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("sourceDate", "targetDate");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("peerUserName", "sourceShiftId", "targetShiftId", "reason");
    }
}
