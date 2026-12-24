package com.attendance.module.chatbot.engine.validation;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Bộ điều phối chạy lần lượt các {@link ActionValidationRule} theo {@code @Order}.
 */
@Component
@RequiredArgsConstructor
public class ActionValidator {

    private final List<ActionValidationRule> rules;

    public ValidationResult validate(ActionValidationContext context) {
        if (rules == null || rules.isEmpty() || context == null
                || context.operationId() == null || context.operationId().isBlank()) {
            return ValidationResult.ok();
        }
        for (ActionValidationRule rule : rules) {
            if (rule == null || !rule.supports(context.operationId())) {
                continue;
            }
            ValidationResult result = rule.validate(context);
            if (result != null && !result.allowed()) {
                return result;
            }
        }
        return ValidationResult.ok();
    }
}
