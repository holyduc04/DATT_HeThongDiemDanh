package com.attendance.module.chatbot.service.client;

import java.util.List;

/** Text generation and tool-calling boundary shared by the chatbot's NLU and answer paths. */
public interface ChatModelClient {
    boolean isAvailable();

    String generateResponse(String systemInstruction, String userPrompt);

    default ModelTurnResult generateWithTools(
            String systemInstruction,
            List<AgentMessage> messages,
            List<ToolSpec> tools) {
        String lastUser = messages == null ? "" : messages.stream()
                .filter(m -> m.role() == AgentMessage.Role.USER && m.text() != null)
                .reduce((first, second) -> second)
                .map(AgentMessage::text)
                .orElse("");
        return new ModelTurnResult(generateResponse(systemInstruction, lastUser), List.of());
    }

    String getProviderName();
}
