package com.attendance.module.chatbot.service.prompt;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.chatbot.service.contract.CoreFactEnvelope;

import java.util.Collections;
import java.util.List;

/**
 * Ngữ cảnh đầu vào bất biến truyền qua các PromptContextContributor (ISP).
 */
public record PromptAssemblyContext(
        String userMessage,
        User currentUser,
        UserInquiryContext inquiryContext,
        List<ChatTurnItem> conversationHistory,
        ConversationEntityMemory.TurnSnapshot activeTurnSnapshot,
        ConversationEntityMemory.PendingDisambiguation pendingDisambiguation,
        CoreFactEnvelope factEnvelope,
        QueryPlanExecutor.ExecutionResult rawExecutionResult,
        ActionStateEnvelope actionEnvelope,
        String policyContextText,
        List<ChatResponse.SourceItem> policySources,
        String contactAdvice
) {
    public PromptAssemblyContext {
        conversationHistory = conversationHistory != null ? List.copyOf(conversationHistory) : Collections.emptyList();
        policySources = policySources != null ? List.copyOf(policySources) : Collections.emptyList();
    }
}
