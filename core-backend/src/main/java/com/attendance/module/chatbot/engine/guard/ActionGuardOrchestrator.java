package com.attendance.module.chatbot.engine.guard;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Bộ điều phối thực thi chuỗi Guard an toàn cho Action.
 * Tự động ngắt mạch (short-circuit) khi gặp lỗi FATAL và gom góp các WARNING thông tin.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ActionGuardOrchestrator {

    private final List<ActionGuard> guards;

    public List<GuardResult> evaluateGuards(ActionType actionType, User user, Map<String, Object> payload) {
        List<GuardResult> results = new ArrayList<>();
        if (guards == null || guards.isEmpty()) {
            return results;
        }

        List<ActionGuard> sortedGuards = guards.stream()
                .filter(g -> g.supports(actionType))
                .sorted(Comparator.comparingInt(ActionGuard::getOrder))
                .toList();

        for (ActionGuard guard : sortedGuards) {
            try {
                GuardResult result = guard.evaluate(actionType, user, payload);
                if (result != null) {
                    results.add(result);
                    if (result.isFatal()) {
                        log.warn("Action Guard [{}] ngắt mạch FATAL cho action {}: {}",
                                guard.getName(), actionType, result.getMessage());
                        break; // Short-circuit on FATAL
                    }
                }
            } catch (Exception e) {
                log.error("Lỗi ngoại lệ khi chạy Guard [{}]: {}", guard.getName(), e.getMessage(), e);
                results.add(GuardResult.warning("GUARD_EXEC_ERROR",
                        "Không thể hoàn tất thẩm định an toàn từ " + guard.getName() + ": " + e.getMessage()));
            }
        }

        return results;
    }

    public boolean hasFatal(List<GuardResult> results) {
        return results != null && results.stream().anyMatch(GuardResult::isFatal);
    }

    public boolean hasWarning(List<GuardResult> results) {
        return results != null && results.stream().anyMatch(GuardResult::isWarning);
    }
}
