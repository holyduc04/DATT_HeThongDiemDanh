package com.attendance.module.chatbot.engine.kg.gate;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.User;
import org.springframework.stereotype.Component;

/**
 * Chốt 1 — Kiểm tra phiên & trạng thái tài khoản người gọi trước khi vào Lõi Hexagon.
 */
@Component
public class SessionPreQueryGate implements PreQueryGate {

    public static final String GATE_NAME = "SESSION_GATE";

    @Override
    public int order() {
        return 10;
    }

    @Override
    public String name() {
        return GATE_NAME;
    }

    @Override
    public GateDecision evaluate(PreQueryContext context) {
        if (context == null || context.currentUser() == null) {
            return GateDecision.reject(
                    "UNAUTHENTICATED",
                    "Không xác định được tài khoản đang trò chuyện. Vui lòng đăng nhập lại.",
                    GATE_NAME);
        }
        User user = context.currentUser();
        if (user.getStatus() != null && user.getStatus() != AccountStatus.ACTIVE) {
            return GateDecision.reject(
                    "ACCOUNT_INACTIVE",
                    "Tài khoản của bạn hiện không ở trạng thái hoạt động nên không thể tra cứu dữ liệu hệ thống.",
                    GATE_NAME);
        }
        return GateDecision.allow();
    }
}
