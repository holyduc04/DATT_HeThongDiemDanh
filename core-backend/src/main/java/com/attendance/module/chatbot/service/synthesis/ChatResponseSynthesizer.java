package com.attendance.module.chatbot.service.synthesis;

import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.prompt.PromptAssemblyContext;
import com.attendance.module.chatbot.service.prompt.PromptBundle;

import java.util.Optional;

/**
 * Chiến lược tổng hợp câu trả lời cuối cùng từ PromptBundle và Execution Facts (LSP & DIP).
 */
public interface ChatResponseSynthesizer {

    boolean isAvailable();

    Optional<ChatResponse> synthesize(String systemInstruction, PromptBundle bundle, PromptAssemblyContext context);
}
