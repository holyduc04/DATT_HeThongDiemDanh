package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class ShiftChangeRequestContract implements ActionContract {

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_SHIFT_CHANGE_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Đơn xin đổi ca làm việc";
    }

    @Override
    public String getDescription() {
        return "Tạo yêu cầu đổi ca làm việc với đồng nghiệp hoặc chuyển ca đã phân cho một ngày cụ thể (không dùng cho đăng ký lịch làm việc mới).";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("targetDate", "requestedShift");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("sourceDate", "peerUserName", "reason");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("targetDate", "Ngày làm việc mong muốn", SlotDefinition.SlotDataType.DATE,
                        "Ngày muốn đổi hoặc đăng ký ca định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ ngày)"),
                SlotDefinition.required("requestedShift", "Ca làm việc mong muốn", SlotDefinition.SlotDataType.ENTITY_SHIFT,
                        "Tên hoặc khung giờ ca làm việc muốn chuyển sang hoặc đăng ký (vd: Ca sáng, Ca chiều, Ca hành chính)"),
                SlotDefinition.optional("peerUserName", "Đồng nghiệp đổi ca cùng", SlotDefinition.SlotDataType.ENTITY_USER,
                        "Họ tên đồng nghiệp đổi ca chéo nếu có"),
                SlotDefinition.optional("reason", "Lý do", SlotDefinition.SlotDataType.TEXT,
                        "Lý do đổi hoặc đăng ký ca")
        );
    }

    @Override
    public Map<String, Object> enrichDefaults(User user, Map<String, Object> payload) {
        Map<String, Object> enriched = ActionContract.super.enrichDefaults(user, payload);
        if (enriched.get("targetDate") != null && !enriched.containsKey("sourceDate")) {
            enriched.put("sourceDate", enriched.get("targetDate"));
        }
        enriched.putIfAbsent("reason", "Đổi / đăng ký ca theo nhu cầu công việc");
        return enriched;
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        String targetDate = String.valueOf(enriched.get("targetDate"));
        String requestedShift = String.valueOf(enriched.get("requestedShift"));
        boolean hasPeer = enriched.get("peerUserName") != null && !String.valueOf(enriched.get("peerUserName")).isBlank();

        String status = hasPeer ? "AWAITING_PEER_CONFIRMATION" : "READY_TO_SUBMIT";
        String note = String.format("Yêu cầu ca %s ngày %s%s.",
                requestedShift, targetDate,
                hasPeer ? " (chờ xác nhận đồng nghiệp " + enriched.get("peerUserName") + ")" : "");

        return new ActionEvaluationResult(
                true, false, status, getTitle(), note, note, enriched, buildDefaultDisplayFields(enriched)
        );
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/schedule/shift-change";
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận gửi yêu cầu ca";
    }
}
