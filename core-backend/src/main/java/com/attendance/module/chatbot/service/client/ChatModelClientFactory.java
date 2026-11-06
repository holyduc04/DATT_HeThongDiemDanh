package com.attendance.module.chatbot.service.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class ChatModelClientFactory {
    private final String provider;
    private final GeminiChatClient gemini;
    private final OpenAiChatClient openAi;
    private final AnthropicChatClient anthropic;

    public ChatModelClientFactory(
            @Value("${attendance.chatbot.chat.provider:auto}") String provider,
            GeminiChatClient gemini,
            OpenAiChatClient openAi,
            AnthropicChatClient anthropic) {
        this.provider = provider == null ? "auto" : provider.trim().toLowerCase();
        this.gemini = gemini;
        this.openAi = openAi;
        this.anthropic = anthropic;
    }

    public ChatModelClient getClient() {
        ChatModelClient selected = switch (provider) {
            case "gemini" -> gemini;
            case "openai" -> openAi;
            case "anthropic", "claude" -> anthropic;
            case "auto" -> firstAvailable();
            default -> throw new IllegalArgumentException("Unsupported chatbot chat provider: " + provider);
        };
        if (selected != null && selected.isAvailable()) {
            return selected;
        }
        if (!"auto".equals(provider)) {
            log.warn("Chat provider {} is unavailable; chatbot will use the offline path", provider);
        }
        return null;
    }

    private ChatModelClient firstAvailable() {
        if (gemini.isAvailable()) return gemini;
        if (openAi.isAvailable()) return openAi;
        if (anthropic.isAvailable()) return anthropic;
        return null;
    }
}
