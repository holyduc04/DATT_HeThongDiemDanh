package com.attendance.module.chatbot.service.client;

/** Text generation boundary shared by the chatbot's NLU and answer paths. */
public interface ChatModelClient {
    boolean isAvailable();

    String generateResponse(String systemInstruction, String userPrompt);

    String getProviderName();
}
