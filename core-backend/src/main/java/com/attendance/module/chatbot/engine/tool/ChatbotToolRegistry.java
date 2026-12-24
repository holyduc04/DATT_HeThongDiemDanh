package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.service.client.ToolSpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry trung tâm quản lý toàn bộ ChatbotTool (tự động nạp qua Spring DI).
 */
@Slf4j
@Component
public class ChatbotToolRegistry {

    private final Map<String, ChatbotTool> tools = new ConcurrentHashMap<>();

    public ChatbotToolRegistry(List<ChatbotTool> registeredTools) {
        if (registeredTools != null) {
            for (ChatbotTool tool : registeredTools) {
                tools.put(tool.getName(), tool);
                log.info("Đã đăng ký ChatbotTool: {}", tool.getName());
            }
        }
    }

    public List<ToolSpec> getSpecsForUser(User user) {
        return tools.values().stream()
                .map(t -> t.specForUser(user))
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(ToolSpec::name))
                .toList();
    }

    /**
     * Danh sách tool MCP dành riêng cho ReAct Chat Agent (đã lọc các tool đọc phân mảnh
     * được hợp nhất sau trục {@code query_domain_graph}).
     */
    public List<ToolSpec> getSpecsForChatAgent(User user) {
        return tools.values().stream()
                .filter(ChatbotTool::exposeToChatAgent)
                .map(t -> t.specForUser(user))
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(ToolSpec::name))
                .toList();
    }

    public String execute(String toolName, ToolExecutionContext context, Map<String, Object> arguments) {
        if (toolName == null || !tools.containsKey(toolName)) {
            return "TOOL_ERROR: Công cụ '" + toolName + "' không tồn tại trên hệ thống.";
        }
        try {
            return tools.get(toolName).execute(context, arguments != null ? arguments : Map.of());
        } catch (Exception e) {
            log.warn("Lỗi thực thi tool [{}]: {}", toolName, e.getMessage());
            return "TOOL_ERROR: " + e.getMessage();
        }
    }
}
