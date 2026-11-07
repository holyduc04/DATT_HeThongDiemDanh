package com.attendance.module.chatbot.repository;

import com.attendance.module.chatbot.model.ChatTurn;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatTurnRepository extends JpaRepository<ChatTurn, Long> {
    List<ChatTurn> findByConversationIdOrderByIdAsc(String conversationId);
}
