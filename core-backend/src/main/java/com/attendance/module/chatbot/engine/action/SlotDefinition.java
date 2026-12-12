package com.attendance.module.chatbot.engine.action;

import java.util.List;

/**
 * Định nghĩa siêu dữ liệu (Schema) cho một tham số đầu vào (Slot) của ActionContract.
 * Dùng chung cho cả Engine kiểm tra tính đầy đủ, LLM NLU trích xuất và UI render thẻ động.
 * {@code aliases}: các tên khóa đồng nghĩa mà LLM hay dùng sai, được chuẩn hóa về {@code key} (IL-128).
 */
public record SlotDefinition(
        String key,
        String label,
        SlotDataType dataType,
        boolean required,
        String llmHint,
        List<String> aliases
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

    public SlotDefinition {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }

    public SlotDefinition(String key, String label, SlotDataType dataType, boolean required, String llmHint) {
        this(key, label, dataType, required, llmHint, List.of());
    }

    public static SlotDefinition required(String key, String label, SlotDataType dataType, String llmHint) {
        return new SlotDefinition(key, label, dataType, true, llmHint, List.of());
    }

    public static SlotDefinition optional(String key, String label, SlotDataType dataType, String llmHint) {
        return new SlotDefinition(key, label, dataType, false, llmHint, List.of());
    }

    public SlotDefinition withAliases(String... names) {
        return new SlotDefinition(key, label, dataType, required, llmHint, List.of(names));
    }
}
