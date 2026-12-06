package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.model.ChatConversation;
import com.attendance.module.chatbot.model.ChatTurn;
import com.attendance.module.chatbot.repository.ChatConversationRepository;
import com.attendance.module.chatbot.repository.ChatTurnRepository;
import lombok.RequiredArgsConstructor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChatConversationService {
    private final ChatConversationRepository conversations;
    private final ChatTurnRepository turns;
    private final ObjectMapper objectMapper;

    @Transactional
    public String open(String requestedId, Long ownerUserId) {
        if (requestedId != null && !requestedId.isBlank()) {
            requireOwner(requestedId, ownerUserId);
            return requestedId;
        }
        ChatConversation conversation = new ChatConversation();
        conversation.setId(UUID.randomUUID().toString());
        conversation.setOwnerUserId(ownerUserId);
        conversation.setCreatedAt(Instant.now());
        conversation.setUpdatedAt(conversation.getCreatedAt());
        return conversations.save(conversation).getId();
    }

    @Transactional
    public void append(String conversationId, Long ownerUserId, String question, String answer) {
        ChatConversation conversation = requireOwner(conversationId, ownerUserId);
        ChatTurn turn = new ChatTurn();
        turn.setConversationId(conversationId);
        turn.setUserMessage(question);
        turn.setBotReply(answer);
        turn.setCreatedAt(Instant.now());
        turns.save(turn);
        conversation.setUpdatedAt(turn.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<ChatTurnItem> history(String conversationId, Long ownerUserId) {
        requireOwner(conversationId, ownerUserId);
        return turns.findByConversationIdOrderByIdAsc(conversationId).stream()
                .map(turn -> new ChatTurnItem(turn.getUserMessage(), turn.getBotReply(), turn.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ConversationEntityMemory.TurnSnapshot loadFocus(String conversationId, Long ownerUserId) {
        String json = requireOwner(conversationId, ownerUserId).getFocusJson();
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, ConversationEntityMemory.TurnSnapshot.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    @Transactional
    public void saveFocus(String conversationId, Long ownerUserId, ConversationEntityMemory.TurnSnapshot focus) {
        if (focus == null) return;
        try {
            requireOwner(conversationId, ownerUserId).setFocusJson(objectMapper.writeValueAsString(focus));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Không thể lưu ngữ cảnh cuộc trò chuyện.", e);
        }
    }

    private ChatConversation requireOwner(String conversationId, Long ownerUserId) {
        if (conversationId == null || ownerUserId == null) throw new AccessDeniedException("Không thể truy cập cuộc trò chuyện.");
        return conversations.findByIdAndOwnerUserId(conversationId, ownerUserId)
                .orElseThrow(() -> new AccessDeniedException("Không thể truy cập cuộc trò chuyện."));
    }
}
