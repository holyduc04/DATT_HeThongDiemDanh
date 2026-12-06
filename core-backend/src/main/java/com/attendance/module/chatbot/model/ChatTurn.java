package com.attendance.module.chatbot.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "chat_turns")
@Getter
@Setter
public class ChatTurn {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false, length = 36)
    private String conversationId;

    @Column(name = "user_message", nullable = false, columnDefinition = "TEXT")
    private String userMessage;

    @Column(name = "bot_reply", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String botReply;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
