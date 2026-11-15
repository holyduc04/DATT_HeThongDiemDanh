package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class AttendanceExplanationContract implements ActionContract {

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_ATTENDANCE_EXPLANATION;
    }

    @Override
    public String getTitle() {
        return "Đơn giải trình chấm công";
    }

    @Override
    public String getDescription() {
        return "Tạo đơn giải trình chấm công khi nhân viên quên chấm công, lỗi thiết bị hoặc đi muộn/về sớm có lý do chính đáng.";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("attendanceDate", "reason");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("explanationType", "shiftName");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("attendanceDate", "Ngày cần giải trình", SlotDefinition.SlotDataType.DATE,
                        "Ngày phát sinh sự cố chấm công định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ)"),
                SlotDefinition.required("reason", "Lý do giải trình", SlotDefinition.SlotDataType.TEXT,
                        "Nguyên nhân cụ thể dẫn đến thiếu hoặc sai dữ liệu chấm công"),
                SlotDefinition.optional("explanationType", "Loại giải trình", SlotDefinition.SlotDataType.TEXT,
                        "QUÊN_CHẤM_CÔNG | SỰ_CỐ_THIẾT_BỊ | ĐI_MUỘN_CÓ_LÝ_DO"),
                SlotDefinition.optional("shiftName", "Ca làm việc", SlotDefinition.SlotDataType.ENTITY_SHIFT,
                        "Tên ca làm việc cần giải trình nếu có")
        );
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/attendance/explanations";
    }

    @Override
    public String getConfirmButtonText() {
        return "Gửi đơn giải trình";
    }
}
