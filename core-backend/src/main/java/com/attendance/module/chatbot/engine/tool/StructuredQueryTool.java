package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.ast.StructuredQueryPlan;
import com.attendance.module.chatbot.engine.compiler.StructuredQueryPlanDecoder;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.service.ConversationReplyComposer;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tool #1: Truy vấn dữ liệu nhân sự, lịch làm việc, chấm công, nghỉ phép, lương, danh bạ công vụ (Read-Only + RBAC).
 * Trả về đúng chuỗi fact chuẩn {@link ConversationReplyComposer#compose(QueryPlanExecutor.ExecutionResult)} giống hệt luồng Offline.
 */
@Component
@RequiredArgsConstructor
public class StructuredQueryTool implements ChatbotTool {

    public static final String TOOL_NAME = "execute_structured_query";

    @Autowired(required = false)
    private QueryPlanExecutor queryPlanExecutor;

    @Autowired(required = false)
    private StructuredQueryPlanDecoder planDecoder;

    private final ObjectMapper objectMapper;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("question", Map.of(
                "type", "string",
                "description", "Câu hỏi cụ thể cần tra cứu dữ liệu từ CSDL (vd: 'lịch làm việc hôm nay của tôi', 'lương cơ bản của tôi có phải 20 triệu không', 'danh sách phòng ban thuộc Trụ sở chính')."
        ));
        props.put("plan", Map.of(
                "type", "object",
                "description", "Tùy chọn: JSON StructuredQueryPlan nếu muốn chỉ định trực tiếp truy vấn có cấu trúc."
        ));
        return new ToolSpec(
                TOOL_NAME,
                "Truy vấn CSDL nội bộ (lịch ca, chấm công, nghỉ phép, lương, danh bạ công vụ, phòng ban/chi nhánh, kiểm chứng số liệu cá nhân/nhóm) có kiểm quyền RBAC.",
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("question")
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (queryPlanExecutor == null) {
            return "NO_DATA: Bộ thực thi truy vấn CSDL chưa sẵn sàng.";
        }
        Map<String, Object> safeArgs = arguments != null ? arguments : Map.of();
        String question = safeArgs.get("question") != null ? String.valueOf(safeArgs.get("question")) : "";
        QueryPlanExecutor.ExecutionResult result = null;

        if (safeArgs.get("plan") instanceof Map<?, ?> planMap && planDecoder != null) {
            try {
                String json = objectMapper.writeValueAsString(planMap);
                StructuredQueryPlan decoded = planDecoder.decode(json, question);
                if (decoded != null) {
                    result = queryPlanExecutor.execute(decoded, context.getCurrentUser());
                }
            } catch (Exception ignored) {
            }
        }

        if (result == null && !question.isBlank()) {
            // Chạy deterministic trong Core — cấm gọi LLM lồng nhau bên trong Tool Calling
            result = queryPlanExecutor.executeDeterministic(question, context.getCurrentUser());
            if (result == null) {
                result = queryPlanExecutor.execute(question, context.getCurrentUser());
            }
        }

        String composed = ConversationReplyComposer.compose(result);
        if (composed == null || composed.isBlank()) {
            return "NO_DATA: Không có dữ liệu phù hợp trong phạm vi quyền hạn của bạn.";
        }
        context.addDatabaseFact(composed);
        return composed;
    }
}
