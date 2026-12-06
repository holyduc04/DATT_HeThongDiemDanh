package com.attendance.module.chatbot.service.contract;

import com.attendance.module.auth.model.User;

import java.util.Optional;

/**
 * Port điều phối vòng đời tác vụ (ISP/DIP).
 */
public interface ActionLifecyclePort {

    Optional<ActionStateEnvelope> evaluateTurn(String userMessage, User currentUser, String contactAdvice);
}
