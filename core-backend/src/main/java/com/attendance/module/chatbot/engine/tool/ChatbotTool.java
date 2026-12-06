package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.service.client.ToolSpec;

import java.util.Map;

/**
 * SPI chuẩn cho mỗi Tool trong vòng lặp Unified Tool Calling.
 */
public interface ChatbotTool {
    String getName();

    ToolSpec specForUser(User currentUser);

    String execute(ToolExecutionContext context, Map<String, Object> arguments);
}
