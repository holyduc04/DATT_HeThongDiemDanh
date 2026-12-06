package com.attendance.module.chatbot.service.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatModelClientFactoryTest {
    private final GeminiChatClient gemini = mock(GeminiChatClient.class);
    private final OpenAiChatClient openAi = mock(OpenAiChatClient.class);
    private final AnthropicChatClient anthropic = mock(AnthropicChatClient.class);

    @Test
    void explicitlySelectsOpenAiAndClaude() {
        when(openAi.isAvailable()).thenReturn(true);
        when(anthropic.isAvailable()).thenReturn(true);
        assertSame(openAi, new ChatModelClientFactory("openai", gemini, openAi, anthropic).getClient());
        assertSame(anthropic, new ChatModelClientFactory("anthropic", gemini, openAi, anthropic).getClient());
        assertSame(anthropic, new ChatModelClientFactory("claude", gemini, openAi, anthropic).getClient());
    }

    @Test
    void autoSelectsFirstAvailableProvider() {
        when(openAi.isAvailable()).thenReturn(true);
        when(anthropic.isAvailable()).thenReturn(true);
        assertSame(openAi, new ChatModelClientFactory("auto", gemini, openAi, anthropic).getClient());
        when(gemini.isAvailable()).thenReturn(true);
        assertSame(gemini, new ChatModelClientFactory("auto", gemini, openAi, anthropic).getClient());
    }

    @Test
    void explicitUnavailableProviderDoesNotSilentlySwitchModels() {
        when(gemini.isAvailable()).thenReturn(true);
        assertNull(new ChatModelClientFactory("openai", gemini, openAi, anthropic).getClient());
        assertThrows(IllegalArgumentException.class,
                () -> new ChatModelClientFactory("unknown", gemini, openAi, anthropic).getClient());
    }
}
