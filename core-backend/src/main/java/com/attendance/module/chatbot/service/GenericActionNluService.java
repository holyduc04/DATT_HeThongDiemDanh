package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.engine.action.SlotNormalizer;
import com.attendance.module.chatbot.engine.context.DialogueSession;
import com.attendance.module.chatbot.engine.context.DialogueState;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bộ NLU Tổng quát (Schema-Driven) đọc danh mục ActionContract từ ActionRegistry.
 * Trách nhiệm: Phân loại ý định lượt chat và trích xuất các Slot theo đúng Schema,
 * tuyệt đối không hardcode luật theo từng loại đơn riêng lẻ.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GenericActionNluService {

    private final ActionRegistry actionRegistry;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private ChatModelClientFactory chatModelClientFactory;

    @Autowired(required = false)
    private OrganizationGraphService organizationGraphService;

    private ChatModelClient chatClient;

    private ChatModelClient resolveChatClient() {
        if (chatClient != null) return chatClient;
        return chatModelClientFactory != null ? chatModelClientFactory.getClient() : null;
    }

    private static final Pattern ACTION_SIGNAL_PATTERN = Pattern.compile(
            "(?iu).*(?:(?:tạo|lập|làm|nộp|gửi|thu hồi|rút lại|rút|hủy|huỷ).*?đơn|(?:thu hồi|rút lại|hủy|huỷ)\\s+(?:yêu cầu|xin nghỉ|nghỉ phép|tăng ca|đổi ca|giải trình|tạm ứng|chấm công từ xa|điểm danh từ xa)|xin nghỉ|nghỉ phép|nghỉ ốm|nghỉ việc|đổi ca|chuyển ca|đăng ký|xếp ca|giải trình|quên chấm công|điều chỉnh lương|khiếu nại lương|đặt lịch|hẹn gặp|book lịch|tạo giúp|lập giúp|làm giúp|kích hoạt|muốn\\s+(?:tạo|làm|lập|nộp|gửi|đăng ký|đặt|kích hoạt|xin|thu hồi|hủy|huỷ|rút)).*"
    );

    private static final Pattern POLICY_ONLY_PATTERN = Pattern.compile(
            "(?iu).*(?:quy định|quy chế|chính sách|nội quy|thế nào|như thế nào|bao nhiêu|có được|được không|thủ tục|hỏi về|tìm hiểu|hướng dẫn|mức phạt|tiền phạt|cách tính|sao lại|là gì|cần làm những gì|liên hệ ai).*"
    );

    private static final Pattern CANCEL_PATTERN = Pattern.compile(
            "(?iu)^(?:thôi\\s+)?(?:hủy|huỷ|thôi|bỏ qua|không tạo nữa|không cần nữa|cancel|dừng lại)(?:\\s+(?:đi|nhé|ạ|nha))?\\s*[.!]?$"
    );

    private static final Pattern CONSENT_PATTERN = Pattern.compile(
            "(?iu)^(?:có|ừ|ok|đồng ý|đúng|tạo đi|xác nhận|tạo giúp tôi|gửi đi|đồng ý tạo)\\s*[.!]?$"
    );

    public NluTurnResult analyzeTurn(String userMessage, DialogueSession session) {
        if (userMessage == null || userMessage.isBlank()) {
            return NluTurnResult.query();
        }
        String trimmed = userMessage.trim();
        DialogueState currentState = session != null ? session.getState() : DialogueState.IDLE;

        // 1. Fast-path an toàn khi đang trong phiên tác vụ
        if (currentState != DialogueState.IDLE) {
            if (CANCEL_PATTERN.matcher(trimmed).matches()) {
                return NluTurnResult.cancel();
            }
            if (currentState == DialogueState.DRAFT_PROPOSED && CONSENT_PATTERN.matcher(trimmed).matches()) {
                String activeType = session.getActiveActionType() != null ? session.getActiveActionType().name() : null;
                return NluTurnResult.confirm(activeType);
            }
        } else if (session != null && session.getSuggestedActionType() != null) {
            String suggested = session.getSuggestedActionType().name();
            session.clearSuggestion();
            if (CONSENT_PATTERN.matcher(trimmed).matches()) {
                return NluTurnResult.action(suggested, java.util.Map.of());
            }
        }

        // 2. Tối ưu độ trễ: Nếu ở IDLE và câu hỏi không có tín hiệu hành động -> trả về query ngay
        boolean inActionFlow = (currentState == DialogueState.COLLECTING_SLOTS || currentState == DialogueState.DRAFT_PROPOSED);
        boolean hasActionSignal = ACTION_SIGNAL_PATTERN.matcher(trimmed).matches();
        if (!inActionFlow && !hasActionSignal) {
            return NluTurnResult.query();
        }
        // Nếu người dùng hỏi quy chế / thủ tục / hỏi liên hệ ai mà không yêu cầu thực hiện tác vụ (kể cả khi hỏi xen kẽ giữa phiên làm đơn)
        if (POLICY_ONLY_PATTERN.matcher(trimmed).matches()
                && !trimmed.matches("(?iu).*(?:(?:tạo|lập|làm|nộp|gửi).*?đơn|đặt lịch|hẹn gặp|book lịch|kích hoạt|xin nghỉ\\s+(?:ngày|hôm|từ)).*")) {
            return NluTurnResult.query();
        }

        // 3. Gọi LLM NLU với Schema Catalog động từ ActionRegistry
        ChatModelClient client = resolveChatClient();
        if (client != null && client.isAvailable()) {
            NluTurnResult llmResult = analyzeWithLlmSchema(client, trimmed, session);
            if (llmResult != null) {
                return llmResult;
            }
        }

        // 4. Fallback data-driven theo Schema khi LLM offline / mock
        return analyzeFallbackWithSchema(trimmed, session);
    }

    /**
     * Phân tích ý định & trích slot hoàn toàn tất định (KHÔNG gọi LLM).
     * Dùng cho ActionManagementTool (tránh LLM lồng nhau) và luồng Offline.
     */
    public NluTurnResult analyzeTurnDeterministic(String userMessage, DialogueSession session) {
        if (userMessage == null || userMessage.isBlank()) {
            return NluTurnResult.query();
        }
        String trimmed = userMessage.trim();
        DialogueState currentState = session != null ? session.getState() : DialogueState.IDLE;
        if (currentState != DialogueState.IDLE) {
            if (CANCEL_PATTERN.matcher(trimmed).matches()) {
                return NluTurnResult.cancel();
            }
            if (currentState == DialogueState.DRAFT_PROPOSED && CONSENT_PATTERN.matcher(trimmed).matches()) {
                String activeType = session.getActiveActionType() != null ? session.getActiveActionType().name() : null;
                return NluTurnResult.confirm(activeType);
            }
        } else if (session != null && session.getSuggestedActionType() != null) {
            String suggested = session.getSuggestedActionType().name();
            session.clearSuggestion();
            if (CONSENT_PATTERN.matcher(trimmed).matches()) {
                return NluTurnResult.action(suggested, java.util.Map.of());
            }
        }
        boolean inActionFlow = (currentState == DialogueState.COLLECTING_SLOTS || currentState == DialogueState.DRAFT_PROPOSED);
        boolean hasActionSignal = ACTION_SIGNAL_PATTERN.matcher(trimmed).matches();
        if (!inActionFlow && !hasActionSignal) {
            return NluTurnResult.query();
        }
        if (POLICY_ONLY_PATTERN.matcher(trimmed).matches()
                && !trimmed.matches("(?iu).*(?:(?:tạo|lập|làm|nộp|gửi).*?đơn|đặt lịch|hẹn gặp|book lịch|kích hoạt|xin nghỉ\\s+(?:ngày|hôm|từ)).*")) {
            return NluTurnResult.query();
        }
        return analyzeFallbackWithSchema(trimmed, session);
    }

    private NluTurnResult analyzeWithLlmSchema(ChatModelClient client, String userMessage, DialogueSession session) {
        try {
            String catalogPrompt = actionRegistry != null ? actionRegistry.buildCatalogSchemaPrompt() : "";
            String sessionStateDesc = buildSessionStateSummary(session);
            LocalDate today = LocalDate.now();

            String systemInstruction = """
                    Bạn là bộ phân loại ý định và trích xuất tham số (Structured NLU) cho hệ thống quản trị nhân sự & chấm công.
                    Nhiệm vụ của bạn là đọc DANH MỤC TÁC VỤ (Action Catalog) và TRẠNG THÁI PHIÊN HIỆN TẠI, sau đó phân tích tin nhắn của người dùng và trả về DUY NHẤT một đối tượng JSON hợp lệ (không bọc markdown, không giải thích).

                    QUY TẮC BẮT BUỘC:
                    1. "turnIntent" phải là một trong:
                       - "POLICY_OR_DATA_QUERY": Người dùng đang hỏi thông tin, quy chế, lịch làm việc, số phép, người duyệt (kể cả khi đang ở giữa phiên làm đơn mà hỏi xen kẽ).
                       - "START_OR_CONTINUE_ACTION": Người dùng muốn bắt đầu làm một đơn/tác vụ trong Catalog hoặc đang trả lời bổ sung thông tin (ngày, ca, lý do...) cho phiên đang hoạt động.
                       - "CONFIRM_ACTION": Chỉ dùng khi phiên đang ở trạng thái DRAFT_PROPOSED và người dùng đồng ý xác nhận gửi đơn.
                       - "CANCEL_ACTION": Người dùng muốn hủy bỏ, dừng tạo đơn hiện tại.
                       - "UNSUPPORTED_ACTION": Người dùng rõ ràng muốn tạo một loại đơn/tác vụ KHÔNG tồn tại trong Catalog (vd: xin tạm ứng, đăng ký xe...). TUYỆT ĐỐI KHÔNG ép sang loại đơn khác!
                    2. "actionType": Tên chính xác của ActionType trong Catalog (hoặc giữ nguyên activeActionType của phiên nếu người dùng đang bổ sung thông tin).
                    3. "extractedSlots": Map JSON chỉ chứa các cặp key-value trích xuất CHẮC CHẮN từ tin nhắn hiện tại theo đúng key trong Schema.
                       - CỰC KỲ QUAN TRỌNG: TUYỆT ĐỐI KHÔNG tự điền ngày hôm nay hoặc ngày mai vào extractedSlots nếu người dùng KHÔNG nhắc tới thời gian trong tin nhắn!
                       - Nếu người dùng nói "ngày mai", quy đổi thành %s. Nếu nói "hôm nay", quy đổi thành %s. Nếu nói "ngày 18/11", quy đổi thành YYYY-MM-DD dựa trên năm hiện tại (%d).
                    4. "unsupportedReason": Chỉ điền khi turnIntent là "UNSUPPORTED_ACTION".

                    Định dạng JSON đầu ra:
                    {"turnIntent":"...", "actionType":"...", "extractedSlots":{}, "unsupportedReason":null}
                    """.formatted(today.plusDays(1), today, today.getYear());

            String userPrompt = "NGÀY HỆ THỐNG HIỆN TẠI: " + today + "\n\n"
                    + "=== DANH MỤC TÁC VỤ HỆ THỐNG (ACTION CATALOG SCHEMA) ===\n" + catalogPrompt + "\n"
                    + "=== TRẠNG THÁI PHIÊN HIỆN TẠI ===\n" + sessionStateDesc + "\n"
                    + "=== TIN NHẮN NGƯỜI DÙNG ===\n" + userMessage;

            String raw = client.generateResponse(systemInstruction, userPrompt);
            return parseNluJson(raw);
        } catch (Exception e) {
            log.warn("Lỗi gọi LLM NLU tổng quát, chuyển sang fallback schema: {}", e.getMessage());
            return null;
        }
    }

    private NluTurnResult parseNluJson(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String cleaned = raw.trim();
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceAll("^```(?:json)?\\s*", "").replaceAll("\\s*```$", "").trim();
        }
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start < 0 || end <= start) return null;
        String json = cleaned.substring(start, end + 1);
        try {
            Map<String, Object> map = objectMapper.readValue(json, new TypeReference<>() {});
            String intentStr = map.get("turnIntent") != null ? String.valueOf(map.get("turnIntent")) : "POLICY_OR_DATA_QUERY";
            NluTurnResult.TurnIntent intent;
            try {
                intent = NluTurnResult.TurnIntent.valueOf(intentStr.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                intent = NluTurnResult.TurnIntent.POLICY_OR_DATA_QUERY;
            }
            String actionType = map.get("actionType") != null && !"null".equalsIgnoreCase(String.valueOf(map.get("actionType")))
                    ? String.valueOf(map.get("actionType"))
                    : null;
            @SuppressWarnings("unchecked")
            Map<String, Object> slots = map.get("extractedSlots") instanceof Map<?, ?> m
                    ? new LinkedHashMap<>((Map<String, Object>) m)
                    : new LinkedHashMap<>();
            String unsupported = map.get("unsupportedReason") != null ? String.valueOf(map.get("unsupportedReason")) : null;
            return new NluTurnResult(intent, actionType, slots, unsupported);
        } catch (Exception e) {
            log.warn("Không parse được JSON NLU '{}': {}", json, e.getMessage());
            return null;
        }
    }

    private String buildSessionStateSummary(DialogueSession session) {
        if (session == null || session.getState() == DialogueState.IDLE) {
            return "State: IDLE (Chưa có tác vụ nào đang mở)";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("State: ").append(session.getState().name())
          .append(" | ActiveActionType: ").append(session.getActiveActionType())
          .append(" | CollectedSlots: ").append(session.getCollectedSlots());
        if (session.getActiveActionType() != null && actionRegistry != null) {
            actionRegistry.getContract(session.getActiveActionType()).ifPresent(c -> {
                List<String> missing = c.getMissingRequiredSlots(session.getCollectedSlots()).stream()
                        .map(SlotDefinition::key).toList();
                sb.append(" | MissingRequiredSlots: ").append(missing);
            });
        }
        return sb.toString();
    }

    /**
     * Fallback data-driven khi LLM không sẵn sàng: khớp Contract theo ngữ nghĩa từ mô tả Schema
     * và trích xuất Slot theo kiểu dữ liệu (DATE, ENTITY_SHIFT, TEXT) mà không gán ngày giả định.
     */
    private NluTurnResult analyzeFallbackWithSchema(String message, DialogueSession session) {
        if (actionRegistry == null || actionRegistry.getAllContracts().isEmpty()) {
            return NluTurnResult.query();
        }
        String lower = message.toLowerCase();

        // Xác định Contract phù hợp nhất: ưu tiên session đang mở nếu không đổi ý rõ ràng
        ActionContract matchedContract = null;
        if (session != null && session.getState() == DialogueState.COLLECTING_SLOTS && session.getActiveActionType() != null) {
            matchedContract = actionRegistry.getContract(session.getActiveActionType()).orElse(null);
        }

        ActionContract bestScoreContract = findBestContractMatch(lower);
        if (bestScoreContract != null) {
            matchedContract = bestScoreContract;
        }

        if (matchedContract == null) {
            if (ACTION_SIGNAL_PATTERN.matcher(message).matches()) {
                return NluTurnResult.unsupported("Hệ thống hiện chưa có mẫu xử lý tự động cho yêu cầu này.");
            }
            return NluTurnResult.query();
        }

        Map<String, Object> extracted = extractSlotsByDataType(message, matchedContract);
        return NluTurnResult.action(matchedContract.getActionType().name(), extracted);
    }

    private ActionContract findBestContractMatch(String lower) {
        if (lower.matches("(?iu).*(?:thu hồi|rút lại|rút\\s+đơn|hủy\\s+đơn|huỷ\\s+đơn|hủy\\s+yêu\\s+cầu|huỷ\\s+yêu\\s+cầu).*")) {
            return actionRegistry.getContractByName("CANCEL_SUBMITTED_REQUEST").orElse(null);
        }
        if (lower.contains("đổi ca") || lower.contains("chuyển ca") || lower.contains("đăng ký ca") || lower.contains("xếp ca")) {
            return actionRegistry.getContractByName("CREATE_SHIFT_CHANGE_REQUEST").orElse(null);
        }
        if (lower.contains("giải trình") || lower.contains("quên chấm công") || lower.contains("quên điểm danh")) {
            return actionRegistry.getContractByName("CREATE_ATTENDANCE_EXPLANATION").orElse(null);
        }
        if (lower.contains("lương") && (lower.contains("điều chỉnh") || lower.contains("khiếu nại") || lower.contains("sai"))) {
            return actionRegistry.getContractByName("CREATE_PAYROLL_ADJUSTMENT_REQUEST").orElse(null);
        }
        if (lower.contains("đặt lịch") || lower.contains("hẹn gặp") || lower.contains("book lịch")) {
            return actionRegistry.getContractByName("BOOK_APPOINTMENT_REQUEST").orElse(null);
        }
        if (lower.contains("nghỉ phép") || lower.contains("nghỉ ốm") || lower.contains("xin nghỉ") || lower.contains("đơn nghỉ") || lower.contains("nghỉ việc riêng") || lower.contains("nghỉ không lương")) {
            return actionRegistry.getContractByName("CREATE_LEAVE_REQUEST").orElse(null);
        }
        return null;
    }

    private static final Pattern TIME_TOKEN_PATTERN = Pattern.compile(
            "(?iu)(?<!\\d)\\d{1,2}(?:\\s*(?:h|giờ|g)(?!\\p{L})\\s*(?:\\d{2})?|:\\s*\\d{2})(?:\\s*(?:phút|p)(?!\\p{L}))?(?:\\s*(?:sáng|trưa|chiều|tối|đêm|am|pm)(?!\\p{L}))?");

    private static final Pattern PERSON_AFTER_KEYWORD_PATTERN = Pattern.compile(
            "(?iu)(?:(?:với|cùng|gặp|hẹn\\s+gặp)\\s+|hẹn\\s+(?=(?:anh|chị|chi|em|bạn|ông|bà|cô|chú|sếp|mr\\.?|ms\\.?)\\s+))([^,\\.;?!\\d]+?)(?=\\s+(?:vào|ngày|lúc|từ|hôm|tuần|tháng|để|về|nội dung|mục đích|trực tiếp|online)\\b|[,.;?!\\d]|$)");

    Map<String, Object> extractSlotsByDataType(String message, ActionContract contract) {
        Map<String, Object> slots = new LinkedHashMap<>();
        if (message == null || message.isBlank() || contract == null) {
            return slots;
        }
        List<LocalDate> dates = extractExplicitDates(message);
        int dateIdx = 0;
        List<String> times = extractExplicitTimes(message);
        int timeIdx = 0;

        for (SlotDefinition def : contract.getSlotDefinitions()) {
            switch (def.dataType()) {
                case DATE -> {
                    if (dateIdx < dates.size()) {
                        slots.put(def.key(), dates.get(dateIdx).toString());
                        dateIdx++;
                    } else if (dates.size() == 1 && "endDate".equals(def.key())) {
                        slots.put(def.key(), dates.get(0).toString());
                    }
                }
                case TIME -> {
                    if (timeIdx < times.size()) {
                        slots.put(def.key(), times.get(timeIdx));
                        timeIdx++;
                    }
                }
                case ENTITY_USER -> {
                    String personName = extractPersonName(message);
                    if (personName != null && !personName.isBlank()) {
                        slots.put(def.key(), personName);
                    }
                }
                case ENTITY_SHIFT -> {
                    Matcher sm = Pattern.compile("(?iu)(?:ca\\s+(?:sáng|chiều|tối|đêm|hành chính|gãy|[a-z0-9_]+))").matcher(message);
                    if (sm.find()) {
                        slots.put(def.key(), sm.group().trim());
                    }
                }
                case TEXT -> {
                    if ("reason".equals(def.key()) && isReasonInput(message)) {
                        slots.put(def.key(), extractReason(message));
                    } else if ("targetKind".equals(def.key())) {
                        String inferredKind = inferTargetKindFromMessage(message);
                        if (inferredKind != null) {
                            slots.put(def.key(), inferredKind);
                        }
                    }
                }
                default -> { }
            }
        }
        return slots;
    }

    private List<String> extractExplicitTimes(String message) {
        List<String> result = new java.util.ArrayList<>();
        Matcher m = TIME_TOKEN_PATTERN.matcher(message);
        while (m.find()) {
            SlotNormalizer.parseTime(m.group()).ifPresent(result::add);
        }
        if (result.isEmpty()) {
            SlotNormalizer.parseTime(message).ifPresent(result::add);
        }
        return result;
    }

    private String extractPersonName(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String candidate = null;
        Matcher m = PERSON_AFTER_KEYWORD_PATTERN.matcher(message);
        if (m.find()) {
            String raw = m.group(1) != null ? m.group(1).trim() : "";
            String stripped = SlotNormalizer.stripHonorific(raw);
            if (!stripped.isBlank() && !stripped.matches("(?iu)^(?:làm việc|họp|trao đổi|phỏng vấn|online|trực tiếp|tôi|mình|em)$")) {
                candidate = stripped;
            }
        }
        if (organizationGraphService != null) {
            try {
                OrgGraphSnapshot snap = organizationGraphService.getSnapshot();
                if (snap != null) {
                    if (candidate != null) {
                        List<OrgGraphSnapshot.GraphNode> matches =
                                organizationGraphService.searchNodes(snap, OrgGraphSnapshot.TYPE_USER, candidate);
                        if (!matches.isEmpty()) {
                            return matches.get(0).label();
                        }
                    } else {
                        String strippedWhole = SlotNormalizer.stripHonorific(message.trim());
                        if (!strippedWhole.isBlank() && strippedWhole.length() <= 60) {
                            List<OrgGraphSnapshot.GraphNode> matches =
                                    organizationGraphService.searchNodes(snap, OrgGraphSnapshot.TYPE_USER, strippedWhole);
                            if (matches.size() == 1) {
                                return matches.get(0).label();
                            }
                        }
                    }
                }
            } catch (Exception e) {
                log.debug("[GENERIC_NLU] Không đối chiếu được ENTITY_USER qua OrganizationGraphService: {}", e.getMessage());
            }
        }
        return candidate;
    }

    private String inferTargetKindFromMessage(String message) {
        if (message == null || message.isBlank()) return null;
        String lower = message.toLowerCase();
        if (lower.contains("tạm ứng") || lower.contains("ứng lương")) return "SALARY_ADVANCE";
        if (lower.contains("từ xa") || lower.contains("remote")) return "REMOTE_CHECKIN";
        if (lower.contains("giải trình") || lower.contains("sửa công")) return "ATTENDANCE_CORRECTION";
        if (lower.contains("đổi ca") || lower.contains("chuyển ca") || lower.contains("đăng ký ca")) return "SHIFT_CHANGE";
        if (lower.contains("tăng ca") || lower.contains("làm thêm") || lower.matches(".*\\bot\\b.*")) return "OVERTIME";
        if (lower.contains("nghỉ")) return "LEAVE";
        return null;
    }

    private List<LocalDate> extractExplicitDates(String message) {
        List<LocalDate> result = new java.util.ArrayList<>();
        LocalDate today = LocalDate.now();
        String lower = message.toLowerCase();

        Pattern dmyPattern = Pattern.compile("(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?");
        Matcher m = dmyPattern.matcher(message);
        while (m.find()) {
            try {
                int day = Integer.parseInt(m.group(1));
                int month = Integer.parseInt(m.group(2));
                int year = m.group(3) != null ? Integer.parseInt(m.group(3)) : today.getYear();
                result.add(LocalDate.of(year, month, day));
            } catch (Exception ignored) { }
        }
        if (result.isEmpty()) {
            // [UNICODE_NORMALIZE] Chuẩn hóa không dấu để bắt mọi cách gõ có dấu lẫn không dấu (tuần sau / tuần này / ngày mai / hôm nay / hôm qua)
            String ascii = java.text.Normalizer.normalize(lower, java.text.Normalizer.Form.NFD)
                    .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                    .replace('đ', 'd');
            LocalDate weekStart = today.with(java.time.DayOfWeek.MONDAY);
            LocalDate weekEnd = today.with(java.time.DayOfWeek.SUNDAY);
            if (ascii.contains("tuan sau") || ascii.contains("tuan toi") || ascii.contains("tuan ke tiep")) {
                result.add(weekStart.plusWeeks(1));
                result.add(weekEnd.plusWeeks(1));
            } else if (ascii.contains("tuan nay")) {
                result.add(weekStart);
                result.add(weekEnd);
            } else if (ascii.contains("ngay kia") || ascii.contains("ngay mot")) {
                result.add(today.plusDays(2));
            } else if (ascii.contains("ngay mai") || ascii.matches(".*\\bmai\\b.*")) {
                result.add(today.plusDays(1));
            } else if (ascii.contains("hom nay")) {
                result.add(today);
            } else if (ascii.contains("hom qua")) {
                result.add(today.minusDays(1));
            }
        }
        return result;
    }

    public static boolean isReasonInput(String message) {
        if (message == null || message.isBlank()) return false;
        String lower = message.trim().toLowerCase();
        if (lower.matches("(?iu).*(?:quy định|quy chế|chính sách|bao nhiêu|ai là|danh sách|hướng dẫn|thế nào|tiền phạt|mức phạt).*")) {
            return false;
        }
        return lower.matches("(?iu).*(?:lý do|nghỉ vì|vì|do|khám bệnh|đi khám|khám răng|ốm|sốt|đau|bệnh|việc gia đình|việc cá nhân|việc riêng|bận việc|nhà có việc|đám cưới|đám tang).*")
                || lower.startsWith("lý do")
                || lower.startsWith("vì ")
                || lower.startsWith("do ");
    }

    public static String extractReason(String message) {
        if (message == null || message.isBlank()) return "Việc cá nhân";
        String trimmed = message.trim();
        Pattern prefix = Pattern.compile("(?iu)^(?:sửa lý do(?:\\s+thành|:)?|đổi lý do(?:\\s+thành|:)?|lý do(?:\\s+là|:)?|nghỉ vì|vì|do|để|nghỉ để|tôi bị|mình bị|em bị)\\s*");
        String cleaned = prefix.matcher(trimmed).replaceFirst("").trim();
        String[] parts = cleaned.split("(?iu)(?:[?!;]|,\\s*(?:tôi có thể|mình có thể|ai|cho mình hỏi|liên hệ|quản lý|sếp|thì liên hệ|gặp ai)|\\s+(?:nhưng|mà|tiện thể|cho hỏi|ai là|ai duyệt|liên hệ ai)).*");
        if (parts.length > 0 && !parts[0].trim().isEmpty()) {
            cleaned = parts[0].trim();
        }
        cleaned = cleaned.replaceAll("[,.;]+$", "").trim();
        if (cleaned.isEmpty()) {
            cleaned = "Việc cá nhân";
        }
        return Character.toUpperCase(cleaned.charAt(0)) + cleaned.substring(1);
    }
}
