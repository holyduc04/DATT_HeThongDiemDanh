package com.attendance.module.chatbot.service;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.engine.tool.OrgGraphInspectTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.chatbot.service.client.AgentMessage;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Đọc văn bản từ tệp (.pdf, .docx, .txt) và sử dụng LLM (chatClient) kết hợp MCP-style Read-Only Tools
 * ({@link ChatbotToolRegistry} / {@code org_graph_inspect}) để đề xuất dữ liệu có cấu trúc hiển thị trên
 * màn hình Xem trước (Preview) cho người dùng kiểm tra/chỉnh sửa.
 * Không dùng bộ regex hardcode; nếu LLM không khả dụng, trả về kết quả rỗng để người dùng nhập tay.
 */
@Slf4j
@Service
public class DocumentParserService {

    private static final int MAX_MCP_TOOL_ROUNDS = 3;
    private static final Set<String> ALLOWED_READ_ONLY_TOOLS = Set.of(OrgGraphInspectTool.TOOL_NAME);

    private ChatModelClient chatClient;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private ChatbotToolRegistry toolRegistry;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    @Autowired(required = false)
    private BranchRepository branchRepository;

    public DocumentParserService() {
        this((ChatModelClient) null, new ObjectMapper());
    }

    public DocumentParserService(ChatModelClient chatClient, ObjectMapper objectMapper) {
        this.chatClient = chatClient;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    public DocumentParserService(
            GeminiChatClient geminiChatClient,
            ObjectMapper objectMapper,
            EmbeddingClient embeddingClient) {
        this((ChatModelClient) geminiChatClient, objectMapper);
    }

    @Autowired
    public DocumentParserService(
            @Autowired(required = false) GeminiChatClient geminiChatClient,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Autowired(required = false) EmbeddingClientFactory embeddingClientFactory,
            @Autowired(required = false) ChatModelClientFactory chatModelClientFactory) {
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.chatClient = chatModelClientFactory != null ? chatModelClientFactory.getClient() : geminiChatClient;
    }

    public String extractText(byte[] fileBytes, String fileName) {
        if (fileBytes == null || fileBytes.length == 0) {
            return "";
        }
        String lowerName = (fileName != null) ? fileName.toLowerCase(Locale.ROOT) : "";
        if (lowerName.endsWith(".docx")) {
            return extractTextFromDocx(fileBytes);
        } else if (lowerName.endsWith(".pdf")) {
            return extractTextFromPdf(fileBytes);
        }
        return new String(fileBytes, StandardCharsets.UTF_8).trim();
    }

    public String extractTextFromDocx(byte[] fileBytes) {
        try (InputStream is = new ByteArrayInputStream(fileBytes);
             XWPFDocument doc = new XWPFDocument(is);
             XWPFWordExtractor extractor = new XWPFWordExtractor(doc)) {
            String text = extractor.getText();
            return (text != null) ? text.trim() : "";
        } catch (Exception e) {
            log.error("Failed to extract text from DOCX file: {}", e.getMessage());
            throw new RuntimeException("Lỗi đọc nội dung file Word (.docx): " + e.getMessage(), e);
        }
    }

    public String extractTextFromPdf(byte[] fileBytes) {
        try (PDDocument document = Loader.loadPDF(fileBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(document);
            return (text != null) ? text.trim() : "";
        } catch (Exception e) {
            log.error("Failed to extract text from PDF file: {}", e.getMessage());
            throw new RuntimeException("Lỗi đọc nội dung file PDF: " + e.getMessage(), e);
        }
    }

    public record SuggestedHoliday(
            String holidayName,
            LocalDate startDate,
            LocalDate endDate,
            BigDecimal payMultiplier,
            String sourceSnippet
    ) {
        public SuggestedHoliday(String holidayName, LocalDate startDate, LocalDate endDate, BigDecimal payMultiplier) {
            this(holidayName, startDate, endDate, payMultiplier, null);
        }
    }

    public record SuggestedWorkingDayOverride(
            LocalDate workDate,
            LocalDate endDate,
            Boolean isWorkingDay,
            String reason,
            String sourceSnippet,
            Long branchId,
            Long departmentId,
            Long shiftId,
            LocalTime overrideStartTime,
            LocalTime overrideEndTime,
            Boolean countsInNominalWorkdays,
            BigDecimal excusePayRate,
            Boolean exemptAnnualLeave,
            String otDayType,
            Boolean waiveLate,
            Boolean waiveEarlyLeave,
            Boolean allowRemoteWithoutGps,
            String scopeWarning
    ) {
        public SuggestedWorkingDayOverride(LocalDate workDate, Boolean isWorkingDay, String reason) {
            this(workDate, workDate, isWorkingDay, reason, null,
                    null, null, null, null, null, null, null, null, null, null, null, null, null);
        }

        public SuggestedWorkingDayOverride(LocalDate workDate, Boolean isWorkingDay, String reason, String sourceSnippet) {
            this(workDate, workDate, isWorkingDay, reason, sourceSnippet,
                    null, null, null, null, null, null, null, null, null, null, null, null, null);
        }
    }

    public record SuggestedRoleCompensationPolicy(
            String roleCode,
            Integer roleLevel,
            String domain,
            BigDecimal minBaseSalary,
            BigDecimal referenceBaseSalary,
            BigDecimal maxBaseSalary,
            BigDecimal monthlyAllowance,
            String decisionReference,
            String notes
    ) {}

    public record SuggestedOvertimeRatePolicy(
            String dayType,
            String timeBand,
            BigDecimal multiplier
    ) {}

    public record ExtractedParameters(
            String detectedCategory,
            Integer suggestedGracePeriodMinutes,
            Long suggestedPenaltyAmount,
            Double suggestedStandardWorkHours,
            Double suggestedOtRateNormal,
            LocalDate suggestedEffectiveFrom,
            List<SuggestedHoliday> suggestedHolidays,
            List<SuggestedWorkingDayOverride> suggestedWorkingDayOverrides,
            List<SuggestedRoleCompensationPolicy> suggestedRoleCompensationPolicies,
            List<SuggestedOvertimeRatePolicy> suggestedOvertimeRatePolicies,
            boolean aiExtracted,
            List<String> warnings
    ) {
        public ExtractedParameters(
                String detectedCategory,
                Integer suggestedGracePeriodMinutes,
                Long suggestedPenaltyAmount,
                Double suggestedStandardWorkHours,
                Double suggestedOtRateNormal) {
            this(detectedCategory, suggestedGracePeriodMinutes, suggestedPenaltyAmount,
                    suggestedStandardWorkHours, suggestedOtRateNormal, null,
                    List.of(), List.of(), List.of(), List.of(), false, List.of());
        }

        public ExtractedParameters(
                String detectedCategory,
                Integer suggestedGracePeriodMinutes,
                Long suggestedPenaltyAmount,
                Double suggestedStandardWorkHours,
                Double suggestedOtRateNormal,
                LocalDate suggestedEffectiveFrom,
                List<SuggestedHoliday> suggestedHolidays,
                List<SuggestedWorkingDayOverride> suggestedWorkingDayOverrides,
                List<SuggestedRoleCompensationPolicy> suggestedRoleCompensationPolicies,
                List<SuggestedOvertimeRatePolicy> suggestedOvertimeRatePolicies) {
            this(detectedCategory, suggestedGracePeriodMinutes, suggestedPenaltyAmount,
                    suggestedStandardWorkHours, suggestedOtRateNormal, suggestedEffectiveFrom,
                    suggestedHolidays, suggestedWorkingDayOverrides,
                    suggestedRoleCompensationPolicies, suggestedOvertimeRatePolicies, true, List.of());
        }

        public ExtractedParameters(
                String detectedCategory,
                Integer suggestedGracePeriodMinutes,
                Long suggestedPenaltyAmount,
                Double suggestedStandardWorkHours,
                Double suggestedOtRateNormal,
                LocalDate suggestedEffectiveFrom,
                List<SuggestedHoliday> suggestedHolidays,
                List<SuggestedWorkingDayOverride> suggestedWorkingDayOverrides,
                List<SuggestedRoleCompensationPolicy> suggestedRoleCompensationPolicies,
                List<SuggestedOvertimeRatePolicy> suggestedOvertimeRatePolicies,
                boolean aiExtracted) {
            this(detectedCategory, suggestedGracePeriodMinutes, suggestedPenaltyAmount,
                    suggestedStandardWorkHours, suggestedOtRateNormal, suggestedEffectiveFrom,
                    suggestedHolidays, suggestedWorkingDayOverrides,
                    suggestedRoleCompensationPolicies, suggestedOvertimeRatePolicies, aiExtracted, List.of());
        }

        public static ExtractedParameters empty() {
            return new ExtractedParameters("QUY CHẾ CHUNG", null, null, null, null, null,
                    List.of(), List.of(), List.of(), List.of(), false, List.of());
        }
    }

    public ExtractedParameters extractParameters(String text) {
        if (text == null || text.isBlank()) {
            return ExtractedParameters.empty();
        }
        if (chatClient == null || !chatClient.isAvailable()) {
            log.info("LLM chatClient chưa khả dụng khi trích xuất văn bản — trả kết quả trống để người dùng nhập tay trên Preview.");
            return ExtractedParameters.empty();
        }
        try {
            ExtractedParameters llmResult = extractWithLlm(text);
            return llmResult != null ? llmResult : ExtractedParameters.empty();
        } catch (Exception e) {
            log.warn("Trích xuất tham số qua LLM thất bại: {}", e.getMessage());
            return ExtractedParameters.empty();
        }
    }

    private ExtractedParameters extractWithLlm(String text) {
        String todayStr = LocalDate.now().toString();
        String systemInstruction = """
            Bạn là bộ trích xuất dữ liệu có cấu trúc (NLU) cho văn bản Thông báo / Quy chế nhân sự.
            Ngày hiện tại: %s.
            Nguyên tắc:
            - Chỉ trích xuất đúng thông tin văn bản thực sự nêu; trường nào không nêu để null. Không bịa ngày hoặc giờ.
            - Chỉ gọi tool `org_graph_inspect` (type=BRANCH/DEPARTMENT/SHIFT) khi văn bản có nhắc tên chi nhánh, vùng miền, phòng ban hoặc ca cụ thể; không nhắc thì để null (mặc định toàn công ty).
            - "holidays": chỉ gồm kỳ nghỉ Lễ / Tết hưởng nguyên lương có ngày cụ thể (không đưa ngày đi làm lại, làm bù, nghỉ hoán đổi, sự kiện nội bộ).
            - "workingDayOverrides": gồm làm bù, nghỉ hoán đổi, ngừng việc, đổi giờ làm, miễn phạt đi muộn/về sớm, làm từ xa không cần GPS.
              * Chỉ điền overrideStartTime/overrideEndTime khi văn bản ghi rõ giờ cụ thể.
              * Điền sessionScope: "MORNING" (buổi sáng), "AFTERNOON" (buổi chiều), "HALF_DAY_UNSPECIFIED" (ghi làm 1 buổi/nửa ngày nhưng không rõ sáng hay chiều), "FULL_DAY" (cả ngày), hoặc null.
            - Chỉ trả về JSON thuần túy theo schema bên dưới, không markdown, không giải thích.
            Schema JSON:
            {
              "category": "CHẤM CÔNG" | "NGHỈ PHÉP" | "TIỀN LƯƠNG" | "VĂN HÓA DOANH NGHIỆP" | "QUY CHẾ CHUNG",
              "effectiveFrom": "<YYYY-MM-DD|null>",
              "gracePeriodMinutes": <int|null>,
              "standardWorkHours": <double|null>,
              "otRateNormal": <double|null>,
              "warnings": ["<cảnh báo phạm vi suy luận nếu có>"],
              "holidays": [
                {
                  "holidayName": "<tên kỳ nghỉ>",
                  "startDate": "<YYYY-MM-DD>",
                  "endDate": "<YYYY-MM-DD>",
                  "payMultiplier": 3.0,
                  "sourceSnippet": "<câu gốc>"
                }
              ],
              "workingDayOverrides": [
                {
                  "workDate": "<YYYY-MM-DD|null>",
                  "endDate": "<YYYY-MM-DD|null>",
                  "isWorkingDay": true,
                  "reason": "<lý do theo văn bản>",
                  "sourceSnippet": "<câu gốc>",
                  "branchId": <long|null>,
                  "branchIds": [<long>],
                  "departmentId": <long|null>,
                  "shiftId": <long|null>,
                  "sessionScope": "FULL_DAY | MORNING | AFTERNOON | HALF_DAY_UNSPECIFIED | null",
                  "overrideStartTime": "<HH:mm|null>",
                  "overrideEndTime": "<HH:mm|null>",
                  "countsInNominalWorkdays": <bool|null>,
                  "excusePayRate": <0.00..1.00|null>,
                  "exemptAnnualLeave": <bool|null>,
                  "otDayType": "WORKDAY | REST_DAY | HOLIDAY | null",
                  "waiveLate": <bool|null>,
                  "waiveEarlyLeave": <bool|null>,
                  "allowRemoteWithoutGps": <bool|null>,
                  "scopeWarning": "<cảnh báo suy luận vùng miền nếu có>"
                }
              ],
              "overtimeRatePolicies": [
                {
                  "dayType": "WORKDAY | REST_DAY | HOLIDAY",
                  "timeBand": "DAY | NIGHT",
                  "multiplier": 1.5
                }
              ]
            }
            """.formatted(todayStr);

        String sampleText = text.length() > 6000 ? text.substring(0, 6000) : text;
        String response = invokeLlmWithReadOnlyMcpTools(systemInstruction, sampleText);
        if (response == null || response.isBlank()) {
            return null;
        }
        return parseLlmJson(response);
    }

    private String invokeLlmWithReadOnlyMcpTools(String systemInstruction, String userText) {
        List<ToolSpec> readOnlySpecs = resolveReadOnlyOrgTools();
        if (readOnlySpecs.isEmpty()) {
            return chatClient.generateResponse(systemInstruction, userText);
        }
        List<AgentMessage> messages = new ArrayList<>();
        messages.add(AgentMessage.user(userText));
        ToolExecutionContext toolContext = new ToolExecutionContext(null, LocalDate.now(), Set.of(), null, userText);

        for (int round = 0; round < MAX_MCP_TOOL_ROUNDS; round++) {
            ModelTurnResult turn = chatClient.generateWithTools(systemInstruction, messages, readOnlySpecs);
            if (turn == null) {
                return null;
            }
            if (!turn.hasToolCalls()) {
                return turn.text();
            }
            messages.add(AgentMessage.assistantToolCalls(turn.toolCalls()));
            for (ToolCall call : turn.toolCalls()) {
                String toolResult;
                if (call == null || call.name() == null || !ALLOWED_READ_ONLY_TOOLS.contains(call.name())) {
                    toolResult = "TOOL_ERROR: Chỉ cho phép gọi tool đọc danh mục " + ALLOWED_READ_ONLY_TOOLS;
                } else {
                    toolResult = toolRegistry.execute(call.name(), toolContext, call.arguments());
                }
                messages.add(AgentMessage.toolResult(
                        call != null ? call.id() : null,
                        call != null ? call.name() : "unknown",
                        toolResult));
            }
        }
        ModelTurnResult finalTurn = chatClient.generateWithTools(systemInstruction, messages, List.of());
        return finalTurn != null ? finalTurn.text() : null;
    }

    private List<ToolSpec> resolveReadOnlyOrgTools() {
        if (toolRegistry == null) {
            return List.of();
        }
        return toolRegistry.getSpecsForUser(null).stream()
                .filter(spec -> spec != null && ALLOWED_READ_ONLY_TOOLS.contains(spec.name()))
                .toList();
    }

    ExtractedParameters parseLlmJson(String rawResponse) {
        try {
            String cleanJson = rawResponse.trim();
            if (cleanJson.startsWith("```")) {
                int firstNewline = cleanJson.indexOf('\n');
                if (firstNewline != -1) {
                    cleanJson = cleanJson.substring(firstNewline + 1);
                }
                if (cleanJson.endsWith("```")) {
                    cleanJson = cleanJson.substring(0, cleanJson.length() - 3);
                }
                cleanJson = cleanJson.trim();
            }

            JsonNode root = objectMapper.readTree(cleanJson);
            String category = root.hasNonNull("category") ? root.get("category").asText() : "QUY CHẾ CHUNG";
            Integer grace = root.hasNonNull("gracePeriodMinutes") ? root.get("gracePeriodMinutes").asInt() : null;
            Long penalty = root.hasNonNull("penaltyAmount") ? root.get("penaltyAmount").asLong() : null;
            Double workHours = root.hasNonNull("standardWorkHours") ? root.get("standardWorkHours").asDouble() : null;
            Double ot = root.hasNonNull("otRateNormal") ? root.get("otRateNormal").asDouble() : null;

            LocalDate effectiveFrom = null;
            if (root.hasNonNull("effectiveFrom")) {
                try {
                    effectiveFrom = LocalDate.parse(root.get("effectiveFrom").asText().trim());
                } catch (Exception ignored) {}
            }

            List<SuggestedHoliday> holidays = new ArrayList<>();
            if (root.has("holidays") && root.get("holidays").isArray()) {
                for (JsonNode hNode : root.get("holidays")) {
                    try {
                        if (!hNode.hasNonNull("startDate")) continue;
                        LocalDate s = LocalDate.parse(hNode.get("startDate").asText().trim());
                        LocalDate e = hNode.hasNonNull("endDate")
                                ? LocalDate.parse(hNode.get("endDate").asText().trim())
                                : s;
                        if (e.isBefore(s)) {
                            LocalDate tmp = s;
                            s = e;
                            e = tmp;
                        }
                        String name = hNode.hasNonNull("holidayName") && !hNode.get("holidayName").asText().isBlank()
                                ? hNode.get("holidayName").asText().trim()
                                : "Nghỉ lễ theo thông báo";
                        BigDecimal mult = hNode.hasNonNull("payMultiplier")
                                ? BigDecimal.valueOf(hNode.get("payMultiplier").asDouble())
                                : new BigDecimal("3.00");
                        String snippet = hNode.hasNonNull("sourceSnippet") && !hNode.get("sourceSnippet").asText().isBlank()
                                ? hNode.get("sourceSnippet").asText().trim()
                                : null;
                        holidays.add(new SuggestedHoliday(name, s, e, mult, snippet));
                    } catch (Exception ignored) {}
                }
            }

            List<String> warnings = new ArrayList<>();
            if (root.has("warnings") && root.get("warnings").isArray()) {
                for (JsonNode wNode : root.get("warnings")) {
                    if (wNode != null && !wNode.isNull() && !wNode.asText().isBlank()) {
                        warnings.add(wNode.asText().trim());
                    }
                }
            }

            List<SuggestedWorkingDayOverride> overrides = new ArrayList<>();
            if (root.has("workingDayOverrides") && root.get("workingDayOverrides").isArray()) {
                for (JsonNode oNode : root.get("workingDayOverrides")) {
                    try {
                        LocalDate start = parseOptionalDate(oNode, "workDate");
                        LocalDate end = parseOptionalDate(oNode, "endDate");
                        if (end == null) end = start;
                        if (start != null && end != null && end.isBefore(start)) {
                            LocalDate tmp = start;
                            start = end;
                            end = tmp;
                        }
                        boolean isWork = !oNode.hasNonNull("isWorkingDay") || oNode.get("isWorkingDay").asBoolean();
                        String reason = oNode.hasNonNull("reason") && !oNode.get("reason").asText().isBlank()
                                ? oNode.get("reason").asText().trim()
                                : (isWork ? "Ngày điều chỉnh lịch làm theo thông báo" : "Ngày nghỉ / ngừng việc theo thông báo");
                        String snippet = oNode.hasNonNull("sourceSnippet") && !oNode.get("sourceSnippet").asText().isBlank()
                                ? oNode.get("sourceSnippet").asText().trim()
                                : null;
                        Long departmentId = oNode.hasNonNull("departmentId") ? oNode.get("departmentId").asLong() : null;
                        Long shiftId = oNode.hasNonNull("shiftId") ? oNode.get("shiftId").asLong() : null;
                        LocalTime overrideStart = parseOptionalTime(oNode, "overrideStartTime");
                        LocalTime overrideEnd = parseOptionalTime(oNode, "overrideEndTime");
                        Boolean countsInNominal = oNode.hasNonNull("countsInNominalWorkdays")
                                ? oNode.get("countsInNominalWorkdays").asBoolean() : null;
                        BigDecimal excusePayRate = oNode.hasNonNull("excusePayRate")
                                ? BigDecimal.valueOf(oNode.get("excusePayRate").asDouble()).setScale(2, RoundingMode.HALF_UP)
                                : null;
                        Boolean exemptAnnualLeave = oNode.hasNonNull("exemptAnnualLeave")
                                ? oNode.get("exemptAnnualLeave").asBoolean() : null;
                        String otDayType = oNode.hasNonNull("otDayType") && !oNode.get("otDayType").asText().isBlank()
                                ? oNode.get("otDayType").asText().trim().toUpperCase(Locale.ROOT)
                                : null;
                        if (otDayType != null && !Set.of("WORKDAY", "REST_DAY", "HOLIDAY").contains(otDayType)) {
                            otDayType = null;
                        }
                        Boolean waiveLate = oNode.hasNonNull("waiveLate") ? oNode.get("waiveLate").asBoolean() : null;
                        Boolean waiveEarlyLeave = oNode.hasNonNull("waiveEarlyLeave") ? oNode.get("waiveEarlyLeave").asBoolean() : null;
                        Boolean allowRemoteWithoutGps = oNode.hasNonNull("allowRemoteWithoutGps")
                                ? oNode.get("allowRemoteWithoutGps").asBoolean() : null;
                        String scopeWarning = oNode.hasNonNull("scopeWarning") && !oNode.get("scopeWarning").asText().isBlank()
                                ? oNode.get("scopeWarning").asText().trim()
                                : null;
                        String sessionScope = oNode.hasNonNull("sessionScope") && !oNode.get("sessionScope").asText().isBlank()
                                ? oNode.get("sessionScope").asText().trim().toUpperCase(Locale.ROOT)
                                : null;

                        // Domain Resolver: map buổi sáng / buổi chiều từ cấu hình Shift thật trong DB
                        if (isWork && overrideStart == null && overrideEnd == null && sessionScope != null) {
                            if ("MORNING".equals(sessionScope) || "AFTERNOON".equals(sessionScope)) {
                                Shift refShift = resolveReferenceShift(shiftId);
                                if (refShift != null && refShift.getBreakStartTime() != null && refShift.getBreakEndTime() != null) {
                                    if ("MORNING".equals(sessionScope)) {
                                        overrideStart = refShift.getStartTime();
                                        overrideEnd = refShift.getBreakStartTime();
                                    } else {
                                        overrideStart = refShift.getBreakEndTime();
                                        overrideEnd = refShift.getEndTime();
                                    }
                                } else {
                                    String missingShiftBreakMsg = "Văn bản nêu làm "
                                            + ("MORNING".equals(sessionScope) ? "buổi sáng" : "buổi chiều")
                                            + " — vui lòng chọn Giờ vào / Giờ ra hiệu lực.";
                                    scopeWarning = appendWarning(scopeWarning, missingShiftBreakMsg);
                                }
                            } else if ("HALF_DAY_UNSPECIFIED".equals(sessionScope)) {
                                scopeWarning = appendWarning(scopeWarning,
                                        "Văn bản nêu làm 1 buổi/nửa ngày nhưng chưa rõ buổi sáng hay chiều — vui lòng chọn Giờ vào / Giờ ra hiệu lực.");
                            }
                        }

                        if (start == null) {
                            String missingDateMsg = "Quy tắc '" + reason + "' chưa có ngày áp dụng — vui lòng chọn Từ ngày / Đến ngày trước khi ban hành.";
                            scopeWarning = appendWarning(scopeWarning, missingDateMsg);
                            if (!warnings.contains(missingDateMsg)) warnings.add(missingDateMsg);
                        }

                        List<Long> targetBranchIds = new ArrayList<>();
                        if (oNode.has("branchIds") && oNode.get("branchIds").isArray()) {
                            for (JsonNode bIdNode : oNode.get("branchIds")) {
                                if (bIdNode != null && bIdNode.canConvertToLong()) {
                                    long bId = bIdNode.asLong();
                                    if (!targetBranchIds.contains(bId)) targetBranchIds.add(bId);
                                }
                            }
                        }
                        if (targetBranchIds.isEmpty() && oNode.hasNonNull("branchId") && oNode.get("branchId").canConvertToLong()) {
                            targetBranchIds.add(oNode.get("branchId").asLong());
                        }
                        // Scope Normalization: nếu danh sách branchIds phủ toàn bộ chi nhánh đang hoạt động -> gom về Toàn công ty (null)
                        if (!targetBranchIds.isEmpty() && departmentId == null && coversAllActiveBranches(targetBranchIds)) {
                            targetBranchIds.clear();
                        }

                        // Loại bỏ cảnh báo thừa dạng "không nêu rõ chi nhánh nên áp dụng toàn công ty"
                        if (targetBranchIds.isEmpty() && departmentId == null && shiftId == null
                                && isRedundantCompanyWideWarning(scopeWarning)) {
                            scopeWarning = null;
                        }
                        if (targetBranchIds.isEmpty()) {
                            overrides.add(new SuggestedWorkingDayOverride(
                                    start, end, isWork, reason, snippet,
                                    null, departmentId, shiftId, overrideStart, overrideEnd,
                                    countsInNominal, excusePayRate, exemptAnnualLeave, otDayType,
                                    waiveLate, waiveEarlyLeave, allowRemoteWithoutGps, scopeWarning));
                        } else {
                            for (Long bId : targetBranchIds) {
                                overrides.add(new SuggestedWorkingDayOverride(
                                        start, end, isWork, reason, snippet,
                                        bId, departmentId, shiftId, overrideStart, overrideEnd,
                                        countsInNominal, excusePayRate, exemptAnnualLeave, otDayType,
                                        waiveLate, waiveEarlyLeave, allowRemoteWithoutGps, scopeWarning));
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }

            List<SuggestedOvertimeRatePolicy> overtimePolicies = new ArrayList<>();
            if (root.has("overtimeRatePolicies") && root.get("overtimeRatePolicies").isArray()) {
                for (JsonNode otNode : root.get("overtimeRatePolicies")) {
                    try {
                        if (!otNode.hasNonNull("dayType") || !otNode.hasNonNull("multiplier")) continue;
                        String dt = otNode.get("dayType").asText().trim().toUpperCase(Locale.ROOT);
                        if (!Set.of("WORKDAY", "REST_DAY", "HOLIDAY").contains(dt)) continue;
                        String tb = otNode.hasNonNull("timeBand")
                                ? otNode.get("timeBand").asText().trim().toUpperCase(Locale.ROOT)
                                : "DAY";
                        if (!Set.of("DAY", "NIGHT").contains(tb)) tb = "DAY";
                        BigDecimal mult = BigDecimal.valueOf(otNode.get("multiplier").asDouble())
                                .setScale(2, RoundingMode.HALF_UP);
                        if (mult.signum() > 0) {
                            overtimePolicies.add(new SuggestedOvertimeRatePolicy(dt, tb, mult));
                        }
                    } catch (Exception ignored) {}
                }
            }

            List<String> cleanedWarnings = warnings.stream()
                    .filter(w -> w != null && !w.isBlank() && !isRedundantCompanyWideWarning(w))
                    .distinct()
                    .toList();

            return new ExtractedParameters(
                    category, grace, penalty, workHours, ot, effectiveFrom,
                    holidays, overrides, List.of(), overtimePolicies, true, cleanedWarnings);
        } catch (Exception e) {
            log.warn("Không thể parse JSON từ phản hồi LLM: {}", e.getMessage());
            return null;
        }
    }

    private boolean coversAllActiveBranches(List<Long> targetBranchIds) {
        if (branchRepository == null || targetBranchIds == null || targetBranchIds.isEmpty()) {
            return false;
        }
        List<Branch> activeBranches = branchRepository.findByStatus(AccountStatus.ACTIVE);
        if (activeBranches == null || activeBranches.isEmpty()) {
            return false;
        }
        Set<Long> activeIds = activeBranches.stream()
                .map(Branch::getId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        return !activeIds.isEmpty() && targetBranchIds.containsAll(activeIds);
    }

    private Shift resolveReferenceShift(Long shiftId) {
        if (shiftRepository == null) {
            return null;
        }
        if (shiftId != null) {
            return shiftRepository.findById(shiftId).orElse(null);
        }
        return shiftRepository.findAll().stream()
                .filter(s -> s != null
                        && s.getStatus() == AccountStatus.ACTIVE
                        && !Boolean.TRUE.equals(s.getIsOvernight())
                        && s.getBreakStartTime() != null
                        && s.getBreakEndTime() != null)
                .findFirst()
                .orElse(null);
    }

    private static String appendWarning(String existing, String addition) {
        if (addition == null || addition.isBlank()) return existing;
        if (existing == null || existing.isBlank()) return addition;
        if (existing.contains(addition)) return existing;
        return existing + " " + addition;
    }

    private static boolean isRedundantCompanyWideWarning(String warning) {
        if (warning == null || warning.isBlank()) return false;
        String lower = warning.toLowerCase(Locale.ROOT);
        boolean mentionsCompanyDefault = lower.contains("toàn công ty")
                && (lower.contains("không nêu rõ") || lower.contains("chưa nêu rõ") || lower.contains("mặc định áp dụng"));
        boolean mentionsRealIssue = lower.contains("ngày áp dụng") || lower.contains("buổi") || lower.contains("giờ");
        return mentionsCompanyDefault && !mentionsRealIssue;
    }

    private LocalDate parseOptionalDate(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) return null;
        String raw = node.get(field).asText().trim();
        if (raw.isBlank() || "null".equalsIgnoreCase(raw)) return null;
        return LocalDate.parse(raw);
    }

    private LocalTime parseOptionalTime(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) return null;
        String raw = node.get(field).asText().trim();
        if (raw.isBlank() || "null".equalsIgnoreCase(raw)) return null;
        return LocalTime.parse(raw);
    }
}
