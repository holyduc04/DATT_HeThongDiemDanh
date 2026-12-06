package com.attendance.module.chatbot.repository;

import com.attendance.module.chatbot.model.ChatConversation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ChatConversationRepository extends JpaRepository<ChatConversation, String> {
    Optional<ChatConversation> findByIdAndOwnerUserId(String id, Long ownerUserId);
}
