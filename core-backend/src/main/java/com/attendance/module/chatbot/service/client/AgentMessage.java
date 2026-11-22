package com.attendance.module.chatbot.service.client;

import java.util.Collections;
import java.util.List;

/**
 * Thông điệp chuẩn hóa độc lập hãng trong vòng lặp Agent Tool Calling.
 */
public record AgentMessage(
        Role role,
        String text,
        List<ToolCall> toolCalls,
        String toolCallId,
        String toolName
) {
    public enum Role {
        USER,
        ASSISTANT,
        TOOL
    }

    public AgentMessage {
        toolCalls = toolCalls != null ? toolCalls : Collections.emptyList();
    }

    public static AgentMessage user(String text) {
        return new AgentMessage(Role.USER, text, List.of(), null, null);
    }

    public static AgentMessage assistantText(String text) {
        return new AgentMessage(Role.ASSISTANT, text, List.of(), null, null);
    }

    public static AgentMessage assistantToolCalls(List<ToolCall> calls) {
        return new AgentMessage(Role.ASSISTANT, null, calls, null, null);
    }

    public static AgentMessage toolResult(String toolCallId, String toolName, String content) {
        return new AgentMessage(Role.TOOL, content, List.of(), toolCallId, toolName);
    }
}
