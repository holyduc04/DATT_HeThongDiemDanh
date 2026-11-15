package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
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
    public String getDescription() {
        return "Đặt lịch hẹn họp hoặc trao đổi công việc trực tiếp/online với quản lý hoặc đồng nghiệp.";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("targetPersonName", "appointmentDate", "startTime");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("endTime", "purpose", "location", "isOnline");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("targetPersonName", "Người cần hẹn", SlotDefinition.SlotDataType.ENTITY_USER,
                        "Họ tên hoặc chức danh người muốn hẹn gặp"),
                SlotDefinition.required("appointmentDate", "Ngày hẹn", SlotDefinition.SlotDataType.DATE,
                        "Ngày hẹn định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ)"),
                SlotDefinition.required("startTime", "Giờ bắt đầu", SlotDefinition.SlotDataType.TIME,
                        "Giờ bắt đầu cuộc hẹn định dạng HH:mm"),
                SlotDefinition.optional("endTime", "Giờ kết thúc", SlotDefinition.SlotDataType.TIME,
                        "Giờ kết thúc cuộc hẹn định dạng HH:mm"),
                SlotDefinition.optional("purpose", "Nội dung cuộc hẹn", SlotDefinition.SlotDataType.TEXT,
                        "Mục đích trao đổi trong cuộc hẹn")
        );
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận đặt lịch hẹn";
    }
}
