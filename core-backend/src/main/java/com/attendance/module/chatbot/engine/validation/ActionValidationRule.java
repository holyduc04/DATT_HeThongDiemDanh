package com.attendance.module.chatbot.engine.validation;

/**
 * SPI kiểm tra điều kiện nghiệp vụ trước khi {@code ProposeApiActionTool} dựng thẻ xác nhận.
 */
public interface ActionValidationRule {

    boolean supports(String operationId);

    ValidationResult validate(ActionValidationContext context);
}
