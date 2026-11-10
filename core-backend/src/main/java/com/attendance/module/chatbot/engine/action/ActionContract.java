package com.attendance.module.chatbot.engine.action;

import com.attendance.module.auth.model.User;

import java.util.List;
import java.util.Map;

/**
 * Bản giao kèo chuẩn tắc (Contract) cho từng loại hành động.
 * Định nghĩa các Slot bắt buộc/tùy chọn, quy tắc làm giàu tham số mặc định và kiểm tra tính hoàn chỉnh.
 */
public interface ActionContract {

    ActionType getActionType();

    String getTitle();

    List<String> getRequiredSlots();

    default List<String> getOptionalSlots() {
        return List.of();
    }

    /**
     * Kiểm tra xem các Slot bắt buộc đã được điền đủ chưa.
     */
    default boolean isComplete(Map<String, Object> payload) {
        if (payload == null) return false;
        for (String slot : getRequiredSlots()) {
            Object val = payload.get(slot);
            if (val == null || (val instanceof String s && s.isBlank())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Bổ sung tham số mặc định từ hồ sơ người dùng.
     */
    default Map<String, Object> enrichDefaults(User user, Map<String, Object> payload) {
        return payload;
    }
}
