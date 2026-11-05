package com.attendance.module.chatbot.service.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class EmbeddingClientFactory {

    private final String configuredProvider;
    private final GeminiEmbeddingClient geminiClient;
    private final OpenAiEmbeddingClient openAiClient;
    private final MockEmbeddingClient mockClient;

    public EmbeddingClientFactory(
            @Value("${attendance.chatbot.embedding.provider:auto}") String configuredProvider,
            GeminiEmbeddingClient geminiClient,
            OpenAiEmbeddingClient openAiClient,
            MockEmbeddingClient mockClient) {
        this.configuredProvider = configuredProvider != null ? configuredProvider.trim().toLowerCase() : "auto";
        this.geminiClient = geminiClient;
        this.openAiClient = openAiClient;
        this.mockClient = mockClient;
    }

    public EmbeddingClient getClient() {
        if ("gemini".equals(configuredProvider)) {
            if (geminiClient.isAvailable()) {
                return geminiClient;
            }
            log.warn("Gemini is configured as embedding provider but GEMINI_API_KEY is not set. Falling back to Mock.");
            return mockClient;
        }

        if ("openai".equals(configuredProvider)) {
            if (openAiClient.isAvailable()) {
                return openAiClient;
            }
            log.warn("OpenAI is configured as embedding provider but OPENAI_API_KEY is not set. Falling back to Mock.");
            return mockClient;
        }

        if ("mock".equals(configuredProvider)) {
            return mockClient;
        }

        // Auto mode
        if (geminiClient.isAvailable()) {
            log.info("Auto-detected Gemini API key. Using GeminiEmbeddingClient.");
            return geminiClient;
        }

        if (openAiClient.isAvailable()) {
            log.info("Auto-detected OpenAI API key. Using OpenAiEmbeddingClient.");
            return openAiClient;
        }

        log.info("No external embedding API keys detected in environment. Using MockEmbeddingClient for local dev/testing.");
        return mockClient;
    }
}
