package com.attendance.module.chatbot.dto;

import java.time.Instant;

public record ChatTurnItem(String userMessage, String botReply, Instant createdAt) {}
