package com.attendance.module.chatbot.engine.validation;

import com.attendance.module.auth.model.User;

import java.time.LocalDate;
import java.util.Map;

/**
 * Ngữ cảnh đầu vào duy nhất truyền cho mọi {@link ActionValidationRule}.
 */
public record ActionValidationContext(
        User currentUser,
        String operationId,
        Map<String, Object> pathParams,
        Map<String, Object> payload,
        LocalDate today
) {
    public ActionValidationContext {
        pathParams = pathParams != null ? pathParams : Map.of();
        payload = payload != null ? payload : Map.of();
        today = today != null ? today : LocalDate.now();
    }
}
