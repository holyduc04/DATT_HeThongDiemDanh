package com.attendance.module.chatbot.engine.guard;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionType;

import java.util.Map;

/**
 * Giao diện Parametric Guard kiểm tra điều kiện an toàn trước khi soạn thảo hoặc thực thi Action.
 */
public interface ActionGuard {

    /**
     * Tên nhận diện của Guard.
     */
    String getName();

    /**
     * Thứ tự ưu tiên chạy Guard (số nhỏ chạy trước).
     */
    default int getOrder() {
        return 100;
    }

    /**
     * Kiểm tra xem Guard có áp dụng cho loại hành động này không.
     */
    boolean supports(ActionType actionType);

    /**
     * Thẩm định tính an toàn của tham số tác vụ.
     *
     * @param actionType loại hành động
     * @param user người thực hiện
     * @param payload tham số bóc tách được
     * @return GuardResult kết quả thẩm định
     */
    GuardResult evaluate(ActionType actionType, User user, Map<String, Object> payload);
}
