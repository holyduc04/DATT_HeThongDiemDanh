package com.attendance.module.chatbot.service.prompt;

import java.util.Collections;
import java.util.List;

/**
 * Tập hợp đầy đủ các khối ngữ cảnh đã lọc quyền sẵn sàng đưa vào Model.
 */
public record PromptBundle(
        String userMessage,
        List<PromptSection> sections,
        String renderedPrompt
) {
    public PromptBundle {
        sections = sections != null ? List.copyOf(sections) : Collections.emptyList();
        renderedPrompt = renderedPrompt != null ? renderedPrompt : "";
    }
}
