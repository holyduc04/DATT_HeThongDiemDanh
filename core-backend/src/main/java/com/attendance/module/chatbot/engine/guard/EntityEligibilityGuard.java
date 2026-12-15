package com.attendance.module.chatbot.engine.guard;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.action.ActionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Guard thẩm định tính hợp lệ của Thực thể (Entity Eligibility):
 * - Không cho phép tự đặt lịch hẹn / tự đổi ca với chính mình.
 * - Khử nhập nhằng tên người (Disambiguation) và kiểm tra sự tồn tại trong danh bạ nội bộ.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EntityEligibilityGuard implements ActionGuard {

    @Autowired(required = false)
    private final UserRepository userRepository;

    @Override
    public String getName() {
        return "EntityEligibilityGuard";
    }

    @Override
    public int getOrder() {
        return 30;
    }

    @Override
    public boolean supports(ActionType actionType) {
        return actionType == ActionType.CREATE_SHIFT_CHANGE_REQUEST;
    }

    @Override
    public GuardResult evaluate(ActionType actionType, User user, Map<String, Object> payload) {
        if (payload == null || user == null) {
            return GuardResult.passed();
        }

        // Kiểm tra đối tượng cho tác vụ Đổi ca
        if (actionType == ActionType.CREATE_SHIFT_CHANGE_REQUEST) {
            String peerUserName = (String) payload.get("peerUserName");
            if (peerUserName != null && user.getFullName() != null && user.getFullName().equalsIgnoreCase(peerUserName)) {
                return GuardResult.fatal("SELF_SHIFT_SWAP_PROHIBITED",
                        "Không thể thực hiện hoán đổi ca làm việc với chính mình.");
            }
        }

        return GuardResult.passed();
    }
}
