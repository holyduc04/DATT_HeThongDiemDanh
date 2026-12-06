package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.model.ChatConversation;
import com.attendance.module.chatbot.repository.ChatConversationRepository;
import com.attendance.module.chatbot.repository.ChatTurnRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ChatConversationServiceTest {
    @Test
    void rejectsConversationOwnedByAnotherUser() {
        ChatConversationRepository conversations = mock(ChatConversationRepository.class);
        ChatConversationService service = new ChatConversationService(conversations, mock(ChatTurnRepository.class), new ObjectMapper());
        when(conversations.findByIdAndOwnerUserId("other", 1L)).thenReturn(Optional.empty());

        assertThrows(AccessDeniedException.class, () -> service.open("other", 1L));
        assertThrows(AccessDeniedException.class, () -> service.history("other", 1L));
        verify(conversations, never()).save(any());
    }

    @Test
    void keepsEntityFocusSeparateBetweenConversations() {
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("first");
        memory.recordTurn(1L, List.of(EntityRef.user(20L, "CEO")), null, null, List.of());
        memory.useConversation("second");
        assertTrue(memory.getSnapshot(1L).isEmpty());
        memory.recordTurn(1L, List.of(EntityRef.user(30L, "HR")), null, null, List.of());
        memory.useConversation("first");
        assertEquals(20L, memory.getSnapshot(1L).orElseThrow().resolvedUsers().get(0).id());
        memory.useConversation(null);
    }

    @Test
    void persistsAndRestoresOnlyStructuredFocus() {
        ChatConversationRepository conversations = mock(ChatConversationRepository.class);
        ChatConversation row = new ChatConversation();
        row.setId("first");
        row.setOwnerUserId(1L);
        when(conversations.findByIdAndOwnerUserId("first", 1L)).thenReturn(Optional.of(row));
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        ChatConversationService service = new ChatConversationService(conversations, mock(ChatTurnRepository.class), mapper);
        var focus = new ConversationEntityMemory.TurnSnapshot(
                List.of(EntityRef.user(20L, "CEO")), null, null, List.of(), Instant.now());

        service.saveFocus("first", 1L, focus);
        assertNotNull(row.getFocusJson());
        assertEquals(20L, service.loadFocus("first", 1L).resolvedUsers().get(0).id());
    }
}
