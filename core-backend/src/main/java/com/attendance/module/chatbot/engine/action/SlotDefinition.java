package com.attendance.module.chatbot.engine.action;

/**
 * Định nghĩa siêu dữ liệu (Schema) cho một tham số đầu vào (Slot) của ActionContract.
 * Dùng chung cho cả Engine kiểm tra tính đầy đủ, LLM NLU trích xuất và UI render thẻ động.
 */
public record SlotDefinition(
        String key,
        String label,
        SlotDataType dataType,
        boolean required,
        String llmHint
) {
    public enum SlotDataType {
        DATE,
        DATE_RANGE,
        TIME,
        TEXT,
        NUMBER,
        BOOLEAN,
        ENTITY_USER,
        ENTITY_SHIFT
    }

    public static SlotDefinition required(String key, String label, SlotDataType dataType, String llmHint) {
        return new SlotDefinition(key, label, dataType, true, llmHint);
    }

    public static SlotDefinition optional(String key, String label, SlotDataType dataType, String llmHint) {
        return new SlotDefinition(key, label, dataType, false, llmHint);
    }
}
