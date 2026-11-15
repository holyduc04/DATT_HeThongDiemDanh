package com.attendance.module.chatbot.service.synthesis;

import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.ConversationReplyComposer;
import com.attendance.module.chatbot.service.prompt.PromptAssemblyContext;
import com.attendance.module.chatbot.service.prompt.PromptBundle;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Optional;

/**
 * Offline fallback synthesizer khi Model không khả dụng (local dev không có API key hoặc unit test offline).
 */
@Component
@Order(100)
public class OfflineFallbackSynthesizer implements ChatResponseSynthesizer {

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public Optional<ChatResponse> synthesize(String systemInstruction, PromptBundle bundle, PromptAssemblyContext context) {
        if (context == null) {
            return Optional.empty();
        }
        String reply = null;
        ChatResponse.ActionDraft draft = null;

        if (context.actionEnvelope() != null) {
            draft = context.actionEnvelope().draft();
            if (context.actionEnvelope().offlineFallbackText() != null
                    && !context.actionEnvelope().offlineFallbackText().isBlank()) {
                reply = context.actionEnvelope().offlineFallbackText();
            }
        }
        if ((reply == null || reply.isBlank()) && context.factEnvelope() != null
                && context.factEnvelope().offlineFallbackText() != null
                && !context.factEnvelope().offlineFallbackText().isBlank()) {
            reply = context.factEnvelope().offlineFallbackText();
        }
        if ((reply == null || reply.isBlank()) && context.rawExecutionResult() != null
                && context.rawExecutionResult().renderedAnswer() != null
                && !context.rawExecutionResult().renderedAnswer().isBlank()) {
            reply = ConversationReplyComposer.compose(context.rawExecutionResult());
        }
        if (reply == null || reply.isBlank()) {
            return Optional.empty();
        }

        return Optional.of(ChatResponse.builder()
                .reply(reply)
                .fallback(false)
                .actionDraft(draft)
                .contactAdvice(context.contactAdvice())
                .sources(context.policySources() != null ? context.policySources() : Collections.emptyList())
                .build());
    }
}
