package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionType;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class AppointmentBookingContract implements ActionContract {

    @Override
    public ActionType getActionType() {
        return ActionType.BOOK_APPOINTMENT_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Đặt lịch hẹn làm việc";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("targetPersonName", "appointmentDate", "startTime", "endTime");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("purpose", "location", "isOnline");
    }
}
