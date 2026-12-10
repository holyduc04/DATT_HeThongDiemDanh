package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.client.MockEmbeddingClient;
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
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class DocumentParserService {

    public static final String ANCHOR_ATTENDANCE = "Quy định thời gian làm việc, vào ca, ra ca, điểm danh, thời gian linh hoạt đầu giờ, đi muộn, đến muộn, về sớm, chế tài xử lý, phạt, vi phạm, làm thêm giờ OT, ca kíp";
    public static final String ANCHOR_LEAVE = "Quy định nghỉ phép năm, nghỉ việc riêng, nghỉ ốm đau, thai sản, nghỉ không hưởng lương, chế độ nghỉ lễ tết";
    public static final String ANCHOR_PAYROLL = "Quy định tiền lương, thang bảng lương, phụ cấp, tiền thưởng, tạm ứng lương, khấu trừ thuế thu nhập cá nhân, đóng bảo hiểm xã hội";
    public static final String ANCHOR_CULTURE = "Quy định trang phục, tác phong công sở, bảo mật thông tin nội bộ, quy tắc ứng xử, văn hóa doanh nghiệp";

    public static final String QUERY_GRACE_PERIOD = "thời gian linh hoạt đầu giờ, cho phép đến muộn tối đa đầu ca, vào ca trễ, đi muộn, ân hạn số phút";
    public static final String QUERY_PENALTY = "mức tiền phạt hoặc số tiền khấu trừ chế tài khi nhân viên vi phạm đi muộn về sớm, bị phạt, phạt tiền, trừ tiền, mức phạt";
    public static final String QUERY_WORK_HOURS = "thời gian hoặc số giờ làm việc tiêu chuẩn trong một ngày, số tiếng làm việc mỗi ngày";
    public static final String QUERY_OT_RATE = "hệ số nhân tiền lương khi làm thêm giờ hoặc tăng ca ngày làm việc bình thường, tính tiền ot";

    public static final double DEFAULT_CATEGORY_THRESHOLD = 0.40;
    public static final double DEFAULT_PARAMETER_LOCATOR_THRESHOLD = 0.50;

    private ChatModelClient chatClient;
    private final ObjectMapper objectMapper;
    private final EmbeddingClient embeddingClient;

    public DocumentParserService() {
        this(null, new ObjectMapper(), new MockEmbeddingClient());
    }

    public DocumentParserService(
            @Autowired(required = false) GeminiChatClient geminiChatClient,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Autowired(required = false) EmbeddingClientFactory embeddingClientFactory) {
        this.chatClient = geminiChatClient;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.embeddingClient = embeddingClientFactory != null ? embeddingClientFactory.getClient() : new MockEmbeddingClient();
    }

    public DocumentParserService(
            GeminiChatClient geminiChatClient,
            ObjectMapper objectMapper,
            EmbeddingClient embeddingClient) {
        this.chatClient = geminiChatClient;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.embeddingClient = embeddingClient != null ? embeddingClient : new MockEmbeddingClient();
    }

    @Autowired
    public DocumentParserService(
            GeminiChatClient geminiChatClient,
            ObjectMapper objectMapper,
            @Autowired(required = false) EmbeddingClientFactory embeddingClientFactory,
            ChatModelClientFactory chatModelClientFactory) {
        this(geminiChatClient, objectMapper, embeddingClientFactory);
        this.chatClient = chatModelClientFactory.getClient();
    }

    private double getCategoryThreshold() {
        if (embeddingClient != null && "MOCK".equalsIgnoreCase(embeddingClient.getProviderName())) {
            return 0.15;
        }
        return DEFAULT_CATEGORY_THRESHOLD;
    }

    private double getParameterLocatorThreshold() {
        if (embeddingClient != null && "MOCK".equalsIgnoreCase(embeddingClient.getProviderName())) {
            return 0.05;
        }
        return DEFAULT_PARAMETER_LOCATOR_THRESHOLD;
    }

    /**
     * Extract plain text from PDF, DOCX, or TXT file bytes.
     */
    public String extractText(byte[] fileBytes, String fileName) {
        if (fileBytes == null || fileBytes.length == 0) {
            return "";
        }

        String lowerName = (fileName != null) ? fileName.toLowerCase() : "";

        if (lowerName.endsWith(".docx")) {
            return extractTextFromDocx(fileBytes);
        } else if (lowerName.endsWith(".pdf")) {
            return extractTextFromPdf(fileBytes);
        } else {
            // Default to plain UTF-8 text/markdown
            return new String(fileBytes, StandardCharsets.UTF_8).trim();
        }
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
            java.math.BigDecimal payMultiplier
    ) {}

    public record SuggestedWorkingDayOverride(
            LocalDate workDate,
            Boolean isWorkingDay,
            String reason
    ) {}

    public record SuggestedRoleCompensationPolicy(
            String roleCode,
            Integer roleLevel,
            String domain,
            java.math.BigDecimal minBaseSalary,
            java.math.BigDecimal referenceBaseSalary,
            java.math.BigDecimal maxBaseSalary,
            java.math.BigDecimal monthlyAllowance,
            String decisionReference,
            String notes
    ) {}

    public record SuggestedOvertimeRatePolicy(
            String dayType,
            String timeBand,
            java.math.BigDecimal multiplier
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
            List<SuggestedOvertimeRatePolicy> suggestedOvertimeRatePolicies
    ) {
        public ExtractedParameters(
                String detectedCategory,
                Integer suggestedGracePeriodMinutes,
                Long suggestedPenaltyAmount,
                Double suggestedStandardWorkHours,
                Double suggestedOtRateNormal) {
            this(detectedCategory, suggestedGracePeriodMinutes, suggestedPenaltyAmount,
                    suggestedStandardWorkHours, suggestedOtRateNormal, null, List.of(), List.of(), List.of(), List.of());
        }

        public ExtractedParameters(
                String detectedCategory,
                Integer suggestedGracePeriodMinutes,
                Long suggestedPenaltyAmount,
                Double suggestedStandardWorkHours,
                Double suggestedOtRateNormal,
                LocalDate suggestedEffectiveFrom) {
            this(detectedCategory, suggestedGracePeriodMinutes, suggestedPenaltyAmount,
                    suggestedStandardWorkHours, suggestedOtRateNormal, suggestedEffectiveFrom, List.of(), List.of(), List.of(), List.of());
        }

        public ExtractedParameters(
                String detectedCategory,
                Integer suggestedGracePeriodMinutes,
                Long suggestedPenaltyAmount,
                Double suggestedStandardWorkHours,
                Double suggestedOtRateNormal,
                LocalDate suggestedEffectiveFrom,
                List<SuggestedHoliday> suggestedHolidays,
                List<SuggestedWorkingDayOverride> suggestedWorkingDayOverrides) {
            this(detectedCategory, suggestedGracePeriodMinutes, suggestedPenaltyAmount,
                    suggestedStandardWorkHours, suggestedOtRateNormal, suggestedEffectiveFrom,
                    suggestedHolidays, suggestedWorkingDayOverrides, List.of(), List.of());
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
                List<SuggestedRoleCompensationPolicy> suggestedRoleCompensationPolicies) {
            this(detectedCategory, suggestedGracePeriodMinutes, suggestedPenaltyAmount,
                    suggestedStandardWorkHours, suggestedOtRateNormal, suggestedEffectiveFrom,
                    suggestedHolidays, suggestedWorkingDayOverrides, suggestedRoleCompensationPolicies, List.of());
        }
    }

    public ExtractedParameters extractParameters(String text) {
        if (text == null || text.isBlank()) {
            return new ExtractedParameters("QUY CHẾ CHUNG", null, null, null, null);
        }

        // 1. Ưu tiên chat model đã cấu hình nếu có sẵn (LLM-first, không hardcode regex)
        if (chatClient != null && chatClient.isAvailable()) {
            try {
                ExtractedParameters llmResult = extractWithLlm(text);
                if (llmResult != null) {
                    return llmResult;
                }
            } catch (Exception e) {
                log.warn("Trích xuất tham số qua LLM gặp sự cố, chuyển sang bộ phân tích semantic theo từng câu: {}", e.getMessage());
            }
        }

        // 2. Vector Semantic Evaluation & Sentence-level Fallback
        return extractWithVectorSearch(text);
    }

    private ExtractedParameters extractWithLlm(String text) {
        String todayStr = LocalDate.now().toString();
        String systemInstruction = """
            Bạn là chuyên gia phân tích chính sách nhân sự, lịch nghỉ lễ và chấm công doanh nghiệp.
            Ngày hiện tại: %s.
            Nhiệm vụ: Phân loại và bóc tách chính xác dữ liệu từ văn bản Thông báo / Quy chế thành JSON để lưu vào đúng bảng CSDL (HR sẽ xem review và chỉnh sửa trước khi lưu):
            1. Tham số vận hành (lưu bảng system_metadata): gracePeriodMinutes, penaltyAmount, standardWorkHours, otRateNormal.
            2. Lịch nghỉ Lễ / Tết hưởng nguyên lương (lưu bảng public_holidays): mảng "holidays".
               - CHỈ đưa các ngày thực sự được NGHỈ LỄ / NGHỈ TẾT hưởng nguyên lương có ngày cụ thể.
               - TUYỆT ĐỐI KHÔNG đưa ngày "đi làm trở lại / làm việc lại bình thường" vào "holidays".
               - TUYỆT ĐỐI KHÔNG đưa ngày "đi làm bù" vào "holidays".
               - TUYỆT ĐỐI KHÔNG đưa quy định OT chung (vd "làm ngày lễ 300%%") vào "holidays".
            3. Lịch đi làm bù / làm việc Thứ 7 HOẶC nghỉ hoán đổi ngày thường (lưu bảng working_day_overrides): mảng "workingDayOverrides".
               - Ngày Thứ 7 / Chủ Nhật được thông báo ĐI LÀM BÙ hoặc LÀM VIỆC: isWorkingDay = true.
               - Ngày Thứ 2..Thứ 6 được thông báo NGHỈ HOÁN ĐỔI / NGHỈ BÙ (không phải ngày lễ luật định 300%%): isWorkingDay = false.
            4. Chính sách khung lương cơ bản tham khảo & phụ cấp cố định theo Vai trò hệ thống (lưu bảng role_compensation_policies): mảng "roleCompensationPolicies".
               - roleCode: mã vai trò tương ứng nếu có trong văn bản (ví dụ ROLE_INTERN, ROLE_STAFF, ROLE_EMPLOYEE, ROLE_MANAGER, ROLE_DIRECTOR, ROLE_ADMIN hoặc tên vai trò).
               - domain hợp lệ: "ALL", "GENERAL", "HR", "PAYROLL", "BUSINESS", "TECH".
            Chỉ trả về chuỗi JSON thuần túy, KHÔNG dùng markdown ```json, KHÔNG giải thích.
            Schema JSON:
            {
              "category": "CHẤM CÔNG" | "NGHỈ PHÉP" | "TIỀN LƯƠNG" | "VĂN HÓA DOANH NGHIỆP" | "QUY CHẾ CHUNG",
              "effectiveFrom": "<YYYY-MM-DD hoặc null>",
              "gracePeriodMinutes": <số nguyên phút đi muộn tối đa, hoặc null>,
              "penaltyAmount": <số tiền phạt VNĐ, hoặc null>,
              "standardWorkHours": <số giờ làm chuẩn/ngày, hoặc null>,
              "otRateNormal": <hệ số OT ngày thường, hoặc null>,
              "holidays": [
                {
                  "holidayName": "<tên kỳ nghỉ lễ>",
                  "startDate": "<YYYY-MM-DD>",
                  "endDate": "<YYYY-MM-DD>",
                  "payMultiplier": 3.0
                }
              ],
              "workingDayOverrides": [
                {
                  "workDate": "<YYYY-MM-DD>",
                  "isWorkingDay": true,
                  "reason": "<lý do làm bù / lịch làm Thứ 7>"
                }
              ],
              "roleCompensationPolicies": [
                {
                  "roleCode": "ROLE_STAFF",
                  "roleLevel": 0,
                  "domain": "ALL",
                  "minBaseSalary": 8000000,
                  "referenceBaseSalary": 10000000,
                  "maxBaseSalary": 18000000,
                  "monthlyAllowance": 0,
                  "decisionReference": "<số quyết định nếu có>",
                  "notes": "<ghi chú nếu có>"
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
        String sampleText = text.length() > 4000 ? text.substring(0, 4000) : text;
        String response = chatClient.generateResponse(systemInstruction, sampleText);
        if (response == null || response.isBlank()) {
            return null;
        }

        try {
            String cleanJson = response.trim();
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
            if (effectiveFrom == null) {
                effectiveFrom = extractEffectiveDateFromText(text);
            }

            List<SuggestedHoliday> holidays = new ArrayList<>();
            if (root.has("holidays") && root.get("holidays").isArray()) {
                for (JsonNode hNode : root.get("holidays")) {
                    try {
                        if (!hNode.hasNonNull("startDate")) continue;
                        LocalDate s = LocalDate.parse(hNode.get("startDate").asText().trim());
                        LocalDate e = hNode.hasNonNull("endDate") ? LocalDate.parse(hNode.get("endDate").asText().trim()) : s;
                        if (e.isBefore(s)) { LocalDate tmp = s; s = e; e = tmp; }
                        String name = hNode.hasNonNull("holidayName") && !hNode.get("holidayName").asText().isBlank()
                                ? hNode.get("holidayName").asText().trim()
                                : "Nghỉ lễ theo thông báo";
                        java.math.BigDecimal mult = hNode.hasNonNull("payMultiplier")
                                ? java.math.BigDecimal.valueOf(hNode.get("payMultiplier").asDouble())
                                : new java.math.BigDecimal("3.00");
                        holidays.add(new SuggestedHoliday(name, s, e, mult));
                    } catch (Exception ignored) {}
                }
            }

            List<SuggestedWorkingDayOverride> overrides = new ArrayList<>();
            if (root.has("workingDayOverrides") && root.get("workingDayOverrides").isArray()) {
                for (JsonNode oNode : root.get("workingDayOverrides")) {
                    try {
                        if (!oNode.hasNonNull("workDate")) continue;
                        LocalDate d = LocalDate.parse(oNode.get("workDate").asText().trim());
                        boolean isWork = !oNode.hasNonNull("isWorkingDay") || oNode.get("isWorkingDay").asBoolean();
                        String reason = oNode.hasNonNull("reason") && !oNode.get("reason").asText().isBlank()
                                ? oNode.get("reason").asText().trim()
                                : "Lịch đi làm bù / Thứ 7 theo thông báo";
                        overrides.add(new SuggestedWorkingDayOverride(d, isWork, reason));
                    } catch (Exception ignored) {}
                }
            }

            List<SuggestedRoleCompensationPolicy> rolePolicies = new ArrayList<>();
            if (root.has("roleCompensationPolicies") && root.get("roleCompensationPolicies").isArray()) {
                for (JsonNode rNode : root.get("roleCompensationPolicies")) {
                    try {
                        if (!rNode.hasNonNull("roleCode")) continue;
                        String rCode = normalizeRoleCodeForPolicy(rNode.get("roleCode").asText());
                        if (rCode == null) continue;
                        int rLevel = rNode.hasNonNull("roleLevel") ? rNode.get("roleLevel").asInt()
                                : ("ROLE_DIRECTOR".equals(rCode) ? 2 : "ROLE_MANAGER".equals(rCode) ? 1 : 0);
                        String dom = rNode.hasNonNull("domain") && !rNode.get("domain").asText().isBlank()
                                ? rNode.get("domain").asText().trim().toUpperCase(Locale.ROOT)
                                : "ALL";
                        java.math.BigDecimal minSal = rNode.hasNonNull("minBaseSalary")
                                ? java.math.BigDecimal.valueOf(rNode.get("minBaseSalary").asDouble())
                                : java.math.BigDecimal.ZERO;
                        java.math.BigDecimal refSal = rNode.hasNonNull("referenceBaseSalary")
                                ? java.math.BigDecimal.valueOf(rNode.get("referenceBaseSalary").asDouble())
                                : minSal;
                        java.math.BigDecimal maxSal = rNode.hasNonNull("maxBaseSalary")
                                ? java.math.BigDecimal.valueOf(rNode.get("maxBaseSalary").asDouble())
                                : refSal;
                        java.math.BigDecimal allowance = rNode.hasNonNull("monthlyAllowance")
                                ? java.math.BigDecimal.valueOf(rNode.get("monthlyAllowance").asDouble())
                                : java.math.BigDecimal.ZERO;
                        String decRef = rNode.hasNonNull("decisionReference") && !rNode.get("decisionReference").asText().isBlank()
                                ? rNode.get("decisionReference").asText().trim() : null;
                        String notes = rNode.hasNonNull("notes") && !rNode.get("notes").asText().isBlank()
                                ? rNode.get("notes").asText().trim() : null;
                        rolePolicies.add(new SuggestedRoleCompensationPolicy(
                                rCode, rLevel, dom, minSal, refSal, maxSal, allowance, decRef, notes));
                    } catch (Exception ignored) {}
                }
            }
            if (rolePolicies.isEmpty()) {
                rolePolicies = extractRoleCompensationFromText(text);
            }

            List<SuggestedOvertimeRatePolicy> overtimePolicies = new ArrayList<>();
            if (root.has("overtimeRatePolicies") && root.get("overtimeRatePolicies").isArray()) {
                for (JsonNode otNode : root.get("overtimeRatePolicies")) {
                    try {
                        if (!otNode.hasNonNull("dayType") || !otNode.hasNonNull("multiplier")) continue;
                        String dt = otNode.get("dayType").asText().trim().toUpperCase(Locale.ROOT);
                        if (!Set.of("WORKDAY", "REST_DAY", "HOLIDAY").contains(dt)) continue;
                        String tb = otNode.hasNonNull("timeBand")
                                ? otNode.get("timeBand").asText().trim().toUpperCase(Locale.ROOT) : "DAY";
                        if (!Set.of("DAY", "NIGHT").contains(tb)) tb = "DAY";
                        java.math.BigDecimal mult = java.math.BigDecimal.valueOf(otNode.get("multiplier").asDouble())
                                .setScale(2, java.math.RoundingMode.HALF_UP);
                        if (mult.signum() > 0) {
                            overtimePolicies.add(new SuggestedOvertimeRatePolicy(dt, tb, mult));
                        }
                    } catch (Exception ignored) {}
                }
            }
            if (overtimePolicies.isEmpty()) {
                overtimePolicies = extractOvertimeRatesFromText(text, ot);
            }

            return new ExtractedParameters(category, grace, penalty, workHours, ot, effectiveFrom,
                    holidays, overrides, rolePolicies, overtimePolicies);
        } catch (Exception e) {
            log.warn("Không thể parse JSON từ phản hồi LLM: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Vector Semantic Evaluation & Sentence-level Fallback engine.
     * Categorizes using 4 Anchor Vectors, locates operational parameters via semantic similarity,
     * and extracts holidays & make-up workdays sentence-by-sentence (preventing return-to-work / make-up confusion).
     */
    public ExtractedParameters extractWithVectorSearch(String text) {
        String detectedCategory = detectCategoryBySemanticAnchors(text);

        List<String> segments = splitIntoSegments(text);
        if (segments.isEmpty()) {
            return new ExtractedParameters(detectedCategory, null, null, null, null);
        }

        List<float[]> segmentVectors = embeddingClient.embedBatch(segments);
        double threshold = getParameterLocatorThreshold();

        // 1. Grace Period / Linh hoạt đầu giờ
        Integer gracePeriod = locateAndExtract(
                QUERY_GRACE_PERIOD,
                segments,
                segmentVectors,
                threshold,
                this::extractGraceMinutes
        );

        // 2. Penalty Amount / Chế tài đi muộn
        Long penaltyAmount = locateAndExtract(
                QUERY_PENALTY,
                segments,
                segmentVectors,
                threshold,
                this::extractPenaltyAmount
        );

        // 3. Standard Work Hours / Giờ làm chuẩn
        Double standardWorkHours = locateAndExtract(
                QUERY_WORK_HOURS,
                segments,
                segmentVectors,
                threshold,
                this::extractStandardWorkHours
        );

        // 4. OT Rate Normal / Hệ số OT ngày thường
        Double otRate = locateAndExtract(
                QUERY_OT_RATE,
                segments,
                segmentVectors,
                threshold,
                this::extractOtRate
        );

        LocalDate effectiveDate = extractEffectiveDateFromText(text);
        int fallbackYear = effectiveDate != null ? effectiveDate.getYear() : LocalDate.now().getYear();
        ScheduleExtractionResult scheduleExtracted = extractScheduleEventsBySentence(text, fallbackYear);
        List<SuggestedRoleCompensationPolicy> rolePolicies = extractRoleCompensationFromText(text);
        List<SuggestedOvertimeRatePolicy> overtimePolicies = extractOvertimeRatesFromText(text, otRate);
        return new ExtractedParameters(
                detectedCategory,
                gracePeriod,
                penaltyAmount,
                standardWorkHours,
                otRate,
                effectiveDate,
                scheduleExtracted.holidays(),
                scheduleExtracted.workingDayOverrides(),
                rolePolicies,
                overtimePolicies
        );
    }

    public List<SuggestedOvertimeRatePolicy> extractOvertimeRatesFromText(String text, Double normalRateHint) {
        Map<String, SuggestedOvertimeRatePolicy> found = new LinkedHashMap<>();
        if (normalRateHint != null && normalRateHint > 0) {
            found.put("WORKDAY|DAY", new SuggestedOvertimeRatePolicy(
                    "WORKDAY", "DAY",
                    java.math.BigDecimal.valueOf(normalRateHint).setScale(2, java.math.RoundingMode.HALF_UP)));
        }
        if (text == null || text.isBlank()) {
            return new ArrayList<>(found.values());
        }
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line == null ? "" : line.trim();
            if (trimmed.isEmpty()) continue;
            String folded = foldVietnamese(trimmed);
            boolean mentionsOt = folded.contains("lam them gio") || folded.contains("tang ca")
                    || folded.contains(" ot ") || folded.contains("(ot)") || folded.startsWith("ot ");
            if (!mentionsOt && !folded.contains("he so") && !folded.contains("%")) continue;
            Double rate = extractOtRate(trimmed);
            if (rate == null || rate <= 0) continue;
            java.math.BigDecimal mult = java.math.BigDecimal.valueOf(rate)
                    .setScale(2, java.math.RoundingMode.HALF_UP);
            String timeBand = (folded.contains("ban dem") || folded.contains("ca dem") || folded.contains("dem"))
                    ? "NIGHT" : "DAY";
            String dayType = null;
            if (folded.contains("le") || folded.contains("tet")) {
                dayType = "HOLIDAY";
            } else if (folded.contains("nghi hang tuan") || folded.contains("chu nhat")
                    || folded.contains("thu 7") || folded.contains("cuoi tuan") || folded.contains("ngay nghi")) {
                dayType = "REST_DAY";
            } else if (folded.contains("ngay thuong") || folded.contains("binh thuong") || folded.contains("ngay lam viec")) {
                dayType = "WORKDAY";
            }
            if (dayType != null) {
                found.put(dayType + "|" + timeBand, new SuggestedOvertimeRatePolicy(dayType, timeBand, mult));
            }
        }
        return new ArrayList<>(found.values());
    }

    private String normalizeRoleCodeForPolicy(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "ROLE_EMPLOYEE", "ROLE_STAFF", "NHÂN VIÊN", "NHAN VIEN" -> "ROLE_STAFF";
            case "ROLE_INTERN", "THỰC TẬP SINH", "THUC TAP SINH" -> "ROLE_INTERN";
            case "ROLE_MANAGER", "ROLE_LINE_MANAGER", "TRƯỞNG PHÒNG", "TRUONG PHONG", "QUẢN LÝ", "QUAN LY" -> "ROLE_MANAGER";
            case "ROLE_DIRECTOR", "ROLE_EXECUTIVE", "GIÁM ĐỐC", "GIAM DOC", "TỔNG GIÁM ĐỐC", "TONG GIAM DOC" -> "ROLE_DIRECTOR";
            case "ROLE_ADMIN", "QUẢN TRỊ VIÊN IT", "IT ADMIN" -> "ROLE_ADMIN";
            default -> upper.startsWith("ROLE_") ? upper : null;
        };
    }

    public List<SuggestedRoleCompensationPolicy> extractRoleCompensationFromText(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String decisionRef = null;
        Matcher decMatcher = Pattern.compile("(?iu)(?:số\\s*quyết\\s*định|quyết\\s*định|qđ)\\s*[:#]?\\s*([A-Z0-9][A-Z0-9._/-]{2,40})").matcher(text);
        if (decMatcher.find()) {
            decisionRef = decMatcher.group(1).trim();
        }
        List<SuggestedRoleCompensationPolicy> results = new ArrayList<>();
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String lower = trimmed.toLowerCase(Locale.ROOT);
            String roleCode = null;
            int roleLevel = 0;
            if (lower.contains("tổng giám đốc")) {
                roleCode = "ROLE_DIRECTOR";
                roleLevel = 2;
            } else if (lower.contains("giám đốc chi nhánh") || lower.contains("giám đốc")) {
                roleCode = "ROLE_DIRECTOR";
                roleLevel = lower.contains("tổng") ? 2 : 1;
            } else if (lower.contains("trưởng phòng") || lower.contains("quản lý")) {
                roleCode = "ROLE_MANAGER";
                roleLevel = 1;
            } else if (lower.contains("thực tập sinh")) {
                roleCode = "ROLE_INTERN";
                roleLevel = 0;
            } else if (lower.contains("quản trị viên it") || lower.contains("it admin")) {
                roleCode = "ROLE_ADMIN";
                roleLevel = 0;
            } else if (lower.contains("nhân viên")) {
                roleCode = "ROLE_STAFF";
                roleLevel = 0;
            }
            if (roleCode == null) continue;

            java.math.BigDecimal minSal = extractVndAfterKeyword(trimmed, "(?:tối\\s*thiểu|thấp\\s*nhất|min)");
            java.math.BigDecimal refSal = extractVndAfterKeyword(trimmed, "(?:chuẩn\\s*tham\\s*khảo|mức\\s*chuẩn|chuẩn|tham\\s*khảo)");
            java.math.BigDecimal maxSal = extractVndAfterKeyword(trimmed, "(?:tối\\s*đa|cao\\s*nhất|max)");
            java.math.BigDecimal allowance = extractVndAfterKeyword(trimmed, "(?:phụ\\s*cấp(?:\\s*cố\\s*định)?(?:\\s*hằng\\s*tháng|/tháng)?)");
            if (minSal == null && refSal == null && maxSal == null && allowance == null) {
                continue;
            }
            if (minSal == null) minSal = refSal != null ? refSal : java.math.BigDecimal.ZERO;
            if (refSal == null) refSal = minSal;
            if (maxSal == null) maxSal = refSal;
            if (allowance == null) allowance = java.math.BigDecimal.ZERO;
            if (refSal.compareTo(minSal) < 0) refSal = minSal;
            if (maxSal.compareTo(refSal) < 0) maxSal = refSal;

            String domain = "ALL";
            if (lower.contains("nhân sự") || lower.contains(" hr")) domain = "HR";
            else if (lower.contains("tiền lương") || lower.contains("payroll")) domain = "PAYROLL";
            else if (lower.contains("kinh doanh") || lower.contains("vận hành") || lower.contains("business")) domain = "BUSINESS";
            else if (lower.contains("kỹ thuật") || lower.contains("công nghệ") || lower.contains("tech")) domain = "TECH";
            else if (lower.contains("điều hành chung") || lower.contains("general")) domain = "GENERAL";

            results.add(new SuggestedRoleCompensationPolicy(
                    roleCode, roleLevel, domain, minSal, refSal, maxSal, allowance, decisionRef, null));
        }
        return results;
    }

    private java.math.BigDecimal extractVndAfterKeyword(String text, String keywordRegex) {
        Pattern p = Pattern.compile(
                "(?iu)" + keywordRegex + "[^0-9\\n\\r]{0,20}?([0-9]{1,3}(?:[.,][0-9]{3})+|[0-9]+(?:[.,][0-9]+)?)\\s*(triệu|tr|k|nghìn|ngàn)?\\s*(?:vnđ|vnd|đồng|đ)?");
        Matcher m = p.matcher(text);
        if (!m.find()) {
            return null;
        }
        try {
            String rawNum = m.group(1);
            String unit = m.group(2) != null ? m.group(2).toLowerCase(Locale.ROOT) : "";
            double parsed;
            if (rawNum.matches("\\d{1,3}(?:[.,]\\d{3})+")) {
                parsed = Double.parseDouble(rawNum.replace(".", "").replace(",", ""));
            } else {
                parsed = Double.parseDouble(rawNum.replace(",", "."));
            }
            if (unit.equals("triệu") || unit.equals("tr")) {
                parsed *= 1_000_000d;
            } else if (unit.equals("k") || unit.equals("nghìn") || unit.equals("ngàn")) {
                parsed *= 1_000d;
            }
            return java.math.BigDecimal.valueOf(Math.round(parsed));
        } catch (Exception ignored) {
            return null;
        }
    }

    public record ScheduleExtractionResult(
            List<SuggestedHoliday> holidays,
            List<SuggestedWorkingDayOverride> workingDayOverrides
    ) {}

    /**
     * Phân tách văn bản theo từng câu/mệnh đề để nhận diện rạch ròi:
     * - Câu "đi làm trở lại" -> bỏ qua (không đưa vào ngày lễ).
     * - Câu "đi làm bù / làm việc Thứ 7" -> đưa vào workingDayOverrides.
     * - Câu "nghỉ lễ / nghỉ Tết" -> đưa vào holidays (hỗ trợ cả dd/MM/yyyy lẫn "ngày X tháng Y năm Z").
     */
    public ScheduleExtractionResult extractScheduleEventsBySentence(String text, int fallbackYear) {
        if (text == null || text.isBlank()) {
            return new ScheduleExtractionResult(List.of(), List.of());
        }
        String[] rawSentences = text.split("[\\r\\n]+|(?<=[.!?])\\s+");
        List<SuggestedHoliday> holidays = new ArrayList<>();
        List<SuggestedWorkingDayOverride> overrides = new ArrayList<>();
        Set<String> seenHolidayKeys = new LinkedHashSet<>();
        Set<LocalDate> seenOverrideDates = new LinkedHashSet<>();

        String defaultTitle = rawSentences.length > 0 ? rawSentences[0].trim() : "Nghỉ lễ theo thông báo";
        if (defaultTitle.length() > 100) {
            defaultTitle = defaultTitle.substring(0, 100).trim();
        }
        String foldedDoc = foldVietnamese(text);
        boolean docIsHolidayAnnouncement = foldedDoc.contains("nghi le")
                || foldedDoc.contains("nghi tet")
                || foldedDoc.contains("quoc khanh")
                || foldedDoc.contains("gio to")
                || foldedDoc.contains("tet duong lich")
                || foldedDoc.contains("tet nguyen dan")
                || foldedDoc.contains("nghi huong nguyen luong");

        for (String sentence : rawSentences) {
            String trimmed = sentence.trim();
            if (trimmed.isEmpty()) continue;
            String folded = foldVietnamese(trimmed);

            // 1. Bỏ qua câu thông báo "đi làm trở lại" / "làm việc bình thường trở lại"
            if (folded.contains("di lam tro lai")
                    || folded.contains("lam viec tro lai")
                    || folded.contains("tro lai lam viec")
                    || folded.contains("di lam lai binh thuong")
                    || folded.contains("lam viec binh thuong")) {
                continue;
            }

            // 2a. Câu thông báo NGHỈ HOÁN ĐỔI / NGHỈ BÙ (ngày thường đổi thành ngày nghỉ, không phải ngày lễ 300%)
            boolean isSwapOffSentence = (folded.contains("nghi hoan doi") || folded.contains("nghi bu"))
                    && !folded.contains("nghi le")
                    && !folded.contains("nghi tet");
            if (isSwapOffSentence) {
                for (LocalDate d : extractAllSingleDates(trimmed, fallbackYear)) {
                    if (seenOverrideDates.add(d)) {
                        overrides.add(new SuggestedWorkingDayOverride(d, false,
                                trimmed.length() > 180 ? trimmed.substring(0, 180) : trimmed));
                    }
                }
                continue;
            }

            // 2b. Câu thông báo đi làm bù / làm việc Thứ 7
            boolean isMakeupSentence = folded.contains("lam bu")
                    || folded.contains("di lam thu 7")
                    || folded.contains("di lam thu bay")
                    || folded.contains("lam viec ngay thu 7")
                    || folded.contains("lam viec thu 7")
                    || folded.contains("lam viec thu bay")
                    || (folded.contains("thu 7") && (folded.contains("di lam") || folded.contains("lam viec")) && !folded.contains("nghi"));

            if (isMakeupSentence) {
                for (LocalDate d : extractAllSingleDates(trimmed, fallbackYear)) {
                    if (seenOverrideDates.add(d)) {
                        overrides.add(new SuggestedWorkingDayOverride(d, true,
                                trimmed.length() > 180 ? trimmed.substring(0, 180) : trimmed));
                    }
                }
                continue;
            }

            // 3. Bỏ qua câu quy định hệ số OT chung (vd "làm thêm giờ ngày lễ 300%")
            if ((folded.contains("lam them gio") || folded.contains("tang ca") || folded.contains(" ot "))
                    && (folded.contains("300%") || folded.contains("200%") || folded.contains("150%"))) {
                continue;
            }

            // 4. Câu thông báo ngày nghỉ lễ / Tết
            boolean isHolidaySentence = folded.contains("nghi le")
                    || folded.contains("nghi tet")
                    || folded.contains("duoc nghi")
                    || folded.contains("nghi huong nguyen luong")
                    || folded.contains("lich nghi")
                    || (docIsHolidayAnnouncement && (folded.contains("tu ngay") || folded.contains("nghi ngay")));

            if (isHolidaySentence) {
                List<LocalDate[]> ranges = extractDateRangesFromSentence(trimmed, fallbackYear);
                for (LocalDate[] pair : ranges) {
                    String key = pair[0] + ".." + pair[1];
                    if (seenHolidayKeys.add(key)) {
                        holidays.add(new SuggestedHoliday(
                                defaultTitle,
                                pair[0],
                                pair[1],
                                new java.math.BigDecimal("3.00")
                        ));
                    }
                }
            }
        }
        return new ScheduleExtractionResult(holidays, overrides);
    }

    private List<LocalDate[]> extractDateRangesFromSentence(String sentence, int fallbackYear) {
        List<LocalDate[]> ranges = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        // Pattern A: "từ (ngày) dd/MM(/yyyy) đến (hết ngày) dd/MM(/yyyy)" hoặc "dd/MM - dd/MM"
        Pattern pSlashRange = Pattern.compile(
                "(?iu)(?:từ\\s+(?:ngày\\s+)?)?(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?\\s*(?:đến(?:\\s+hết)?(?:\\s+ngày)?|\\-|–|to)\\s*(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?");
        Matcher m1 = pSlashRange.matcher(sentence);
        while (m1.find()) {
            try {
                int y2 = m1.group(6) != null ? Integer.parseInt(m1.group(6)) : fallbackYear;
                int y1 = m1.group(3) != null ? Integer.parseInt(m1.group(3)) : y2;
                LocalDate d1 = LocalDate.of(y1, Integer.parseInt(m1.group(2)), Integer.parseInt(m1.group(1)));
                LocalDate d2 = LocalDate.of(y2, Integer.parseInt(m1.group(5)), Integer.parseInt(m1.group(4)));
                if (d2.isBefore(d1)) { LocalDate tmp = d1; d1 = d2; d2 = tmp; }
                if (seen.add(d1 + ".." + d2)) ranges.add(new LocalDate[]{d1, d2});
            } catch (Exception ignored) {}
        }

        // Pattern B: "từ ngày X tháng Y (năm Z) đến (hết ngày) A tháng B (năm C)"
        Pattern pWordRange = Pattern.compile(
                "(?iu)(?:từ\\s+)?(?:ngày\\s+)?(\\d{1,2})\\s*tháng\\s*(\\d{1,2})(?:\\s*năm\\s*(\\d{4}))?\\s*(?:đến(?:\\s+hết)?(?:\\s+ngày)?|\\-|–)\\s*(\\d{1,2})\\s*tháng\\s*(\\d{1,2})(?:\\s*năm\\s*(\\d{4}))?");
        Matcher m2 = pWordRange.matcher(sentence);
        while (m2.find()) {
            try {
                int y2 = m2.group(6) != null ? Integer.parseInt(m2.group(6)) : fallbackYear;
                int y1 = m2.group(3) != null ? Integer.parseInt(m2.group(3)) : y2;
                LocalDate d1 = LocalDate.of(y1, Integer.parseInt(m2.group(2)), Integer.parseInt(m2.group(1)));
                LocalDate d2 = LocalDate.of(y2, Integer.parseInt(m2.group(5)), Integer.parseInt(m2.group(4)));
                if (d2.isBefore(d1)) { LocalDate tmp = d1; d1 = d2; d2 = tmp; }
                if (seen.add(d1 + ".." + d2)) ranges.add(new LocalDate[]{d1, d2});
            } catch (Exception ignored) {}
        }

        if (ranges.isEmpty()) {
            for (LocalDate d : extractAllSingleDates(sentence, fallbackYear)) {
                if (seen.add(d + ".." + d)) {
                    ranges.add(new LocalDate[]{d, d});
                }
            }
        }
        return ranges;
    }

    private List<LocalDate> extractAllSingleDates(String sentence, int fallbackYear) {
        List<LocalDate> result = new ArrayList<>();
        Set<LocalDate> seen = new LinkedHashSet<>();

        Pattern pSlash = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?\\b");
        Matcher m1 = pSlash.matcher(sentence);
        while (m1.find()) {
            try {
                int year = m1.group(3) != null ? Integer.parseInt(m1.group(3)) : fallbackYear;
                LocalDate d = LocalDate.of(year, Integer.parseInt(m1.group(2)), Integer.parseInt(m1.group(1)));
                if (seen.add(d)) result.add(d);
            } catch (Exception ignored) {}
        }

        Pattern pWord = Pattern.compile("(?iu)(?:ngày\\s+)?(\\d{1,2})\\s*tháng\\s*(\\d{1,2})(?:\\s*năm\\s*(\\d{4}))?");
        Matcher m2 = pWord.matcher(sentence);
        while (m2.find()) {
            try {
                int year = m2.group(3) != null ? Integer.parseInt(m2.group(3)) : fallbackYear;
                LocalDate d = LocalDate.of(year, Integer.parseInt(m2.group(2)), Integer.parseInt(m2.group(1)));
                if (seen.add(d)) result.add(d);
            } catch (Exception ignored) {}
        }
        return result;
    }

    private static String foldVietnamese(String input) {
        if (input == null) return "";
        String norm = java.text.Normalizer.normalize(input.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD);
        return norm.replaceAll("\\p{InCombiningDiacriticalMarks}+", "").replace('đ', 'd');
    }

    public LocalDate extractEffectiveDateFromText(String text) {
        if (text == null || text.isBlank()) return null;
        Pattern p1 = Pattern.compile("(?iu)(?:có\\s*hiệu\\s*lực|áp\\s*dụng|ban\\s*hành)\\s*(?:kể\\s*từ|từ)?\\s*(?:ngày)?\\s*(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})");
        Matcher m1 = p1.matcher(text);
        if (m1.find()) {
            try {
                int day = Integer.parseInt(m1.group(1));
                int month = Integer.parseInt(m1.group(2));
                int year = Integer.parseInt(m1.group(3));
                return LocalDate.of(year, month, day);
            } catch (Exception ignored) {}
        }
        Pattern p2 = Pattern.compile("(?iu)(?:ngày)?\\s*(\\d{1,2})\\s*tháng\\s*(\\d{1,2})\\s*năm\\s*(\\d{4})");
        Matcher m2 = p2.matcher(text);
        if (m2.find()) {
            try {
                int day = Integer.parseInt(m2.group(1));
                int month = Integer.parseInt(m2.group(2));
                int year = Integer.parseInt(m2.group(3));
                return LocalDate.of(year, month, day);
            } catch (Exception ignored) {}
        }
        return null;
    }

    public String detectCategoryBySemanticAnchors(String text) {
        if (text == null || text.isBlank()) {
            return "QUY CHẾ CHUNG";
        }

        String sample = text.length() > 3000 ? text.substring(0, 3000) : text;
        float[] textVec = embeddingClient.embedDocument(sample);

        float[] attVec = embeddingClient.embedQuery(ANCHOR_ATTENDANCE);
        float[] leaveVec = embeddingClient.embedQuery(ANCHOR_LEAVE);
        float[] payVec = embeddingClient.embedQuery(ANCHOR_PAYROLL);
        float[] cultVec = embeddingClient.embedQuery(ANCHOR_CULTURE);

        double simAttendance = computeCosineSimilarity(textVec, attVec);
        double simLeave = computeCosineSimilarity(textVec, leaveVec);
        double simPayroll = computeCosineSimilarity(textVec, payVec);
        double simCulture = computeCosineSimilarity(textVec, cultVec);

        Map<String, Double> scores = new HashMap<>();
        scores.put("CHẤM CÔNG", simAttendance);
        scores.put("NGHỈ PHÉP", simLeave);
        scores.put("TIỀN LƯƠNG", simPayroll);
        scores.put("VĂN HÓA DOANH NGHIỆP", simCulture);

        Map.Entry<String, Double> best = scores.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .orElse(null);

        double categoryThreshold = getCategoryThreshold();
        if (best != null && best.getValue() > categoryThreshold) {
            return best.getKey();
        }

        return "QUY CHẾ CHUNG";
    }

    public List<String> splitIntoSegments(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        List<String> segments = new ArrayList<>();
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String clean = line.trim();
            if (clean.length() >= 5) {
                segments.add(clean);
                // Also add split sentences if multiple
                String[] sentences = clean.split("(?<=[.!?])\\s+");
                if (sentences.length > 1) {
                    for (String s : sentences) {
                        String ts = s.trim();
                        if (ts.length() >= 5 && !ts.equals(clean)) {
                            segments.add(ts);
                        }
                    }
                }
            }
        }
        if (segments.isEmpty() && !text.isBlank()) {
            segments.add(text.trim());
        }
        return segments;
    }

    @FunctionalInterface
    public interface Extractor<T> {
        T extract(String segment);
    }

    private <T> T locateAndExtract(
            String queryText,
            List<String> segments,
            List<float[]> segmentVectors,
            double threshold,
            Extractor<T> extractor) {

        float[] queryVec = embeddingClient.embedQuery(queryText);
        double maxScore = -1.0;
        String bestSegment = null;

        for (int i = 0; i < segments.size(); i++) {
            float[] segVec = (i < segmentVectors.size()) ? segmentVectors.get(i) : null;
            if (segVec == null) continue;

            double score = computeCosineSimilarity(queryVec, segVec);
            if (score > maxScore) {
                maxScore = score;
                bestSegment = segments.get(i);
            }
        }

        if (maxScore >= threshold && bestSegment != null) {
            T value = extractor.extract(bestSegment);
            if (value != null) {
                return value;
            }
        }

        // Check if other segments that reach threshold can extract value
        for (int i = 0; i < segments.size(); i++) {
            float[] segVec = (i < segmentVectors.size()) ? segmentVectors.get(i) : null;
            if (segVec == null) continue;
            double score = computeCosineSimilarity(queryVec, segVec);
            if (score >= threshold) {
                T value = extractor.extract(segments.get(i));
                if (value != null) {
                    return value;
                }
            }
        }

        // Fallback for short texts (<= 2 segments e.g. single memo): If positive similarity (> 0.0) and extractor matches
        if (segments.size() <= 2 && maxScore > 0.0 && bestSegment != null) {
            T value = extractor.extract(bestSegment);
            if (value != null) {
                return value;
            }
        }

        return null;
    }

    public Integer extractGraceMinutes(String text) {
        if (text == null) return null;
        Pattern p = Pattern.compile("(?iu)\\b(\\d{1,2})\\s*(?:phút|p|min)\\b");
        Matcher m = p.matcher(text);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (Exception ignored) {}
        }
        return null;
    }

    public Long extractPenaltyAmount(String text) {
        if (text == null) return null;
        Pattern p = Pattern.compile(
            "(?iu)(?:khấu\\s*trừ|tiền\\s*phạt|bị\\s*phạt|phạt|chế\\s*tài|trừ)?[^0-9\\n\\r]{0,30}?([0-9]{1,3}(?:[.,][0-9]{3})*|[0-9]+)\\s*(k|nghìn|ngàn|triệu)?\\s*(?:vnđ|vnd|đ|đồng)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
        );
        Matcher m = p.matcher(text);
        while (m.find()) {
            try {
                String numStr = m.group(1).replace(".", "").replace(",", "").trim();
                long val = Long.parseLong(numStr);
                String unit = m.group(2);
                if (unit != null) {
                    String u = unit.toLowerCase();
                    if (u.equals("k") || u.equals("nghìn") || u.equals("ngàn")) {
                        if (val < 10000) {
                            val = val * 1000L;
                        }
                    } else if (u.equals("triệu")) {
                        val = val * 1_000_000L;
                    }
                }
                if (val >= 1000) {
                    return val;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    public Double extractStandardWorkHours(String text) {
        if (text == null) return null;
        Pattern p = Pattern.compile(
            "(?iu)(?:thời\\s*gian\\s*làm\\s*việc\\s*tiêu\\s*chuẩn|tiêu\\s*chuẩn|làm\\s*việc|thời\\s*gian)?[^0-9\\n\\r]{0,25}?(\\d{1,2}(?:[.,]\\d+)?)\\s*(?:giờ|tiếng|h)\\s*(?:/|mỗi)?\\s*(?:ngày|ca)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
        );
        Matcher m = p.matcher(text);
        if (m.find()) {
            try {
                return Double.parseDouble(m.group(1).replace(",", "."));
            } catch (Exception ignored) {}
        }
        return null;
    }

    public Double extractOtRate(String text) {
        if (text == null) return null;
        Pattern p = Pattern.compile(
            "(?iu)(?:hệ\\s*số\\s*(\\d+(?:[.,]\\d+)?)|(\\d{2,3})\\s*%|(\\d+(?:[.,]\\d+)?)\\s*lần)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
        );
        Matcher m = p.matcher(text);
        if (m.find()) {
            try {
                if (m.group(1) != null) {
                    return Double.parseDouble(m.group(1).replace(",", "."));
                } else if (m.group(2) != null) {
                    return Double.parseDouble(m.group(2)) / 100.0;
                } else if (m.group(3) != null) {
                    return Double.parseDouble(m.group(3).replace(",", "."));
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    public double computeCosineSimilarity(float[] vectorA, float[] vectorB) {
        if (vectorA == null || vectorB == null || vectorA.length == 0 || vectorB.length == 0) {
            return 0.0;
        }

        int length = Math.min(vectorA.length, vectorB.length);
        double dotProduct = 0.0;
        double normA = 0.0;
        double normB = 0.0;

        for (int i = 0; i < length; i++) {
            dotProduct += vectorA[i] * vectorB[i];
            normA += vectorA[i] * vectorA[i];
            normB += vectorB[i] * vectorB[i];
        }

        if (normA <= 0.0 || normB <= 0.0) {
            return 0.0;
        }

        return dotProduct / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
