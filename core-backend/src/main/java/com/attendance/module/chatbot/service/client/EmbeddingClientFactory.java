package com.attendance.module.chatbot.service.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class EmbeddingClientFactory {

    private final String configuredProvider;
    private final LocalHttpEmbeddingClient localClient;
    private final GeminiEmbeddingClient geminiClient;
    private final OpenAiEmbeddingClient openAiClient;
    private final MockEmbeddingClient mockClient;

    public EmbeddingClientFactory(
            String configuredProvider,
            GeminiEmbeddingClient geminiClient,
            OpenAiEmbeddingClient openAiClient,
            MockEmbeddingClient mockClient) {
        this(configuredProvider, null, geminiClient, openAiClient, mockClient);
    }

    @Autowired
    public EmbeddingClientFactory(
            @Value("${attendance.chatbot.embedding.provider:auto}") String configuredProvider,
            @Autowired(required = false) LocalHttpEmbeddingClient localClient,
            GeminiEmbeddingClient geminiClient,
            OpenAiEmbeddingClient openAiClient,
            MockEmbeddingClient mockClient) {
        this.configuredProvider = configuredProvider != null ? configuredProvider.trim().toLowerCase() : "auto";
        this.localClient = localClient;
        this.geminiClient = geminiClient;
        this.openAiClient = openAiClient;
        this.mockClient = mockClient;
    }

    public EmbeddingClient getClient() {
        if ("local".equals(configuredProvider)) {
            if (localClient != null && localClient.isAvailable()) {
                return localClient;
            }
            if (geminiClient != null && geminiClient.isAvailable()) {
                log.warn("Local embedding service is unavailable. Falling back to GeminiEmbeddingClient.");
                return geminiClient;
            }
            log.warn("Local embedding service is unavailable. Falling back to Mock.");
            return mockClient;
        }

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

        // Auto mode: ưu tiên Local ONNX Embedding Service (< 30ms nội bộ, 0 quota) trước Remote API
        if (localClient != null && localClient.isAvailable()) {
            return localClient;
        }

        if (geminiClient.isAvailable()) {
            return geminiClient;
        }

        if (openAiClient.isAvailable()) {
            return openAiClient;
        }

        return mockClient;
    }
}
