package com.attendance.module.chatbot.service.synthesis;

import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.client.ChatModelClient;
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

    private final ChatModelClient chatClient;

    @Autowired
    public LlmResponseSynthesizer(@Autowired(required = false) ChatModelClient chatClient) {
        this.chatClient = chatClient;
    }

    @Override
    public boolean isAvailable() {
        return chatClient != null && chatClient.isAvailable();
    }

    @Override
    public Optional<ChatResponse> synthesize(String systemInstruction, PromptBundle bundle, PromptAssemblyContext context) {
        if (!isAvailable() || bundle == null) {
            return Optional.empty();
        }
        String replyText = chatClient.generateResponse(systemInstruction, bundle.renderedPrompt());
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
