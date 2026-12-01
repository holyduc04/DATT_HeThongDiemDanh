package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.model.ChatTurn;
import com.attendance.module.chatbot.repository.ChatTurnRepository;
import com.attendance.module.chatbot.service.client.ToolSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Tool Agentic Memory cho phép LLM chủ động tra cứu lại lịch sử hội thoại cũ của CHÍNH người đang chat
 * khi người dùng nhắc đến nội dung đã trao đổi ở ngày trước/phiên trước (thay vì nhồi lịch sử cũ vào prompt gây nhiễu).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatHistoryQueryTool implements ChatbotTool {

    public static final String TOOL_NAME = "search_chat_history";
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final int MAX_RESULTS = 8;
    private static final int MAX_SNIPPET_CHARS = 350;

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private ChatTurnRepository chatTurnRepository;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("keyword", Map.of(
                "type", "string",
                "description", "Từ khóa cần tìm trong các cuộc trò chuyện trước đây của người dùng (vd: 'làm bù', 'nghỉ lễ', '3/12'). Có thể bỏ trống nếu lọc theo ngày."
        ));
        props.put("startDate", Map.of(
                "type", "string",
                "description", "Ngày bắt đầu tìm kiếm lịch sử chat, định dạng YYYY-MM-DD (vd: hôm qua)."
        ));
        props.put("endDate", Map.of(
                "type", "string",
                "description", "Ngày kết thúc tìm kiếm lịch sử chat, định dạng YYYY-MM-DD."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Tra cứu lại các lượt trò chuyện trước đây của chính người dùng (hôm qua, tuần trước...) khi người dùng nhắc đến chủ đề hoặc câu hỏi đã trao đổi trước đó. LƯU Ý: Chỉ dùng để nhớ ngữ cảnh hội thoại cũ; mọi số liệu chấm công/lịch làm việc/chính sách hiện hành vẫn PHẢI kiểm tra lại bằng tool dữ liệu tương ứng.",
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of()
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (chatTurnRepository == null || context.getCurrentUser() == null || context.getCurrentUser().getId() == null) {
            return support.toJson(Map.of("status", "UNAVAILABLE"));
        }
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        Long ownerUserId = context.getCurrentUser().getId();
        String keyword = support.asString(args.get("keyword"));
        if (keyword != null && keyword.isBlank()) {
            keyword = null;
        }
        ZoneId zone = ZoneId.systemDefault();
        LocalDate start = support.parseDate(args.get("startDate"), null);
        LocalDate end = support.parseDate(args.get("endDate"), start);
        if (start != null && end != null && end.isBefore(start)) {
            LocalDate tmp = start;
            start = end;
            end = tmp;
        }
        Instant fromInstant = start != null ? start.atStartOfDay(zone).toInstant() : null;
        Instant toInstant = end != null ? end.plusDays(1).atStartOfDay(zone).toInstant() : null;

        log.info("[TOOL:search_chat_history] userId={} range={}..{} keyword={}", ownerUserId, start, end, keyword);

        List<ChatTurn> turns = chatTurnRepository.searchUserHistory(
                ownerUserId, fromInstant, toInstant, keyword, PageRequest.of(0, MAX_RESULTS));

        List<Map<String, Object>> items = new ArrayList<>();
        if (turns != null) {
            for (ChatTurn turn : turns) {
                Map<String, Object> row = new LinkedHashMap<>();
                String ts = turn.getCreatedAt() != null
                        ? turn.getCreatedAt().atZone(zone).format(TS_FMT)
                        : "Không rõ thời gian";
                row.put("timestamp", ts);
                row.put("userMessage", truncate(turn.getUserMessage()));
                row.put("botReply", truncate(turn.getBotReply()));
                items.add(row);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", items.isEmpty() ? "EMPTY" : "OK");
        out.put("count", items.size());
        out.put("note", "Đây chỉ là lịch sử hội thoại cũ để đối chiếu ngữ cảnh. Nếu cần số liệu/trạng thái hiện hành (chấm công, lịch ca, chính sách), phải gọi tool dữ liệu tương ứng.");
        out.put("turns", items);
        return support.toJson(out);
    }

    private String truncate(String text) {
        if (text == null) return "";
        String cleaned = text.trim();
        if (cleaned.length() <= MAX_SNIPPET_CHARS) return cleaned;
        return cleaned.substring(0, MAX_SNIPPET_CHARS) + "...";
    }
}
