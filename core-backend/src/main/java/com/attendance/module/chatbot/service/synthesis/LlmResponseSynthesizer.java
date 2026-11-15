package com.attendance.module.chatbot.service.synthesis;

import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.prompt.PromptAssemblyContext;
import com.attendance.module.chatbot.service.prompt.PromptBundle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Optional;

/**
 * Tổng hợp phản hồi tự nhiên thông qua ChatModelClient (LLM) khi Model khả dụng.
 */
@Slf4j
@Component
@Order(10)
public class LlmResponseSynthesizer implements ChatResponseSynthesizer {

    private final ChatModelClient directChatClient;
    private final ChatModelClientFactory chatModelClientFactory;

    public LlmResponseSynthesizer(ChatModelClient chatClient) {
        this.directChatClient = chatClient;
        this.chatModelClientFactory = null;
    }

    @Autowired
    public LlmResponseSynthesizer(@Autowired(required = false) ChatModelClientFactory chatModelClientFactory) {
        this.directChatClient = null;
        this.chatModelClientFactory = chatModelClientFactory;
    }

    private ChatModelClient resolveClient() {
        if (directChatClient != null) {
            return directChatClient;
        }
        return chatModelClientFactory != null ? chatModelClientFactory.getClient() : null;
    }

    @Override
    public boolean isAvailable() {
        ChatModelClient client = resolveClient();
        return client != null && client.isAvailable();
    }

    @Override
    public Optional<ChatResponse> synthesize(String systemInstruction, PromptBundle bundle, PromptAssemblyContext context) {
        ChatModelClient client = resolveClient();
        if (client == null || !client.isAvailable() || bundle == null) {
            return Optional.empty();
        }
        String replyText = client.generateResponse(systemInstruction, bundle.renderedPrompt());
        if (replyText == null || replyText.isBlank()) {
            return Optional.empty();
        }
        ChatResponse.ActionDraft draft = context.actionEnvelope() != null ? context.actionEnvelope().draft() : null;
        return Optional.of(ChatResponse.builder()
                .reply(replyText.trim())
                .fallback(false)
                .actionDraft(draft)
                .contactAdvice(context.contactAdvice())
                .sources(context.policySources() != null ? context.policySources() : Collections.emptyList())
                .build());
    }
}
