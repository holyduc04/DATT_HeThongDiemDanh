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

    /**
     * Có hiển thị tool này cho ReAct Chat Agent (MCP) hay không.
     * Các tool đọc chuyên biệt nội bộ (đã hợp nhất sau {@code query_domain_graph}) có thể trả {@code false}
     * để tránh trùng lặp schema với LLM trong khi vẫn hoạt động như bean nội bộ / cho parser.
     */
    default boolean exposeToChatAgent() {
        return true;
    }
}
