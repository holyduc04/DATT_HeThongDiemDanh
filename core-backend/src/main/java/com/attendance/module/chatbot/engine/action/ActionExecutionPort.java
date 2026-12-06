package com.attendance.module.chatbot.engine.action;

import com.attendance.module.auth.model.User;

import java.util.Map;

/**
 * Port thực thi nghiệp vụ cho ActionContract.
 * Adapter của từng module nghiệp vụ implement Port này để gọi Service nghiệp vụ gốc.
 */
public interface ActionExecutionPort {
    Long execute(User actor, Map<String, Object> payload);
}
