package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Đọc văn bản từ tệp (.pdf, .docx, .txt) và sử dụng LLM (chatClient) để đề xuất dữ liệu
 * có cấu trúc hiển thị trên màn hình Xem trước (Preview) cho người dùng kiểm tra/chỉnh sửa.
 * Không dùng bộ regex hardcode; nếu LLM không khả dụng, trả về kết quả rỗng để người dùng nhập tay.
 */
@Slf4j
@Service
public class DocumentParserService {

    private ChatModelClient chatClient;
    private final ObjectMapper objectMapper;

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
            Boolean isWorkingDay,
            String reason,
            String sourceSnippet
    ) {
        public SuggestedWorkingDayOverride(LocalDate workDate, Boolean isWorkingDay, String reason) {
            this(workDate, isWorkingDay, reason, null);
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
            boolean aiExtracted
    ) {
        public ExtractedParameters(
                String detectedCategory,
                Integer suggestedGracePeriodMinutes,
                Long suggestedPenaltyAmount,
                Double suggestedStandardWorkHours,
                Double suggestedOtRateNormal) {
            this(detectedCategory, suggestedGracePeriodMinutes, suggestedPenaltyAmount,
                    suggestedStandardWorkHours, suggestedOtRateNormal, null,
                    List.of(), List.of(), List.of(), List.of(), false);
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
                    suggestedRoleCompensationPolicies, suggestedOvertimeRatePolicies, true);
        }

        public static ExtractedParameters empty() {
            return new ExtractedParameters("QUY CHẾ CHUNG", null, null, null, null, null,
                    List.of(), List.of(), List.of(), List.of(), false);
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
            Bạn là chuyên gia phân tích chính sách nhân sự, lịch làm việc và chấm công doanh nghiệp.
            Ngày hiện tại: %s.
            Nhiệm vụ: Đọc văn bản Thông báo / Quy chế và trích xuất JSON đề xuất (người dùng sẽ xem trước, chỉnh sửa và xác nhận trước khi lưu):
            1. Tham số vận hành: gracePeriodMinutes, standardWorkHours, otRateNormal (nếu văn bản không nêu rõ thì để null).
            2. Lịch nghỉ Lễ / Tết hưởng nguyên lương (mảng "holidays"):
               - CHỈ đưa các ngày/khoảng ngày thực sự là NGHỈ LỄ / NGHỈ TẾT hưởng nguyên lương có ngày cụ thể.
               - Mỗi kỳ nghỉ tách thành 1 phần tử riêng với đúng tên kỳ nghỉ trong văn bản.
               - TUYỆT ĐỐI KHÔNG đưa ngày "đi làm trở lại / đi làm bình thường", ngày "đi làm bù", ngày "nghỉ hoán đổi / nghỉ bù", ngày ban hành văn bản, ngày sự kiện nội bộ (tiệc, họp, khám sức khỏe, hạn nộp báo cáo), hay câu quy định hệ số OT chung vào "holidays".
            3. Đổi lịch làm việc (mảng "workingDayOverrides"):
               - Bất kỳ ngày nghỉ nào (Thứ 7, Chủ Nhật hoặc ngày không làm việc khác) được thông báo ĐI LÀM BÙ / LÀM VIỆC: isWorkingDay = true.
               - Bất kỳ ngày làm việc thường nào được thông báo NGHỈ HOÁN ĐỔI / NGHỈ BÙ (không phải ngày lễ 300%%): isWorkingDay = false.
            4. Hệ số làm thêm giờ (mảng "overtimeRatePolicies"): dayType (WORKDAY | REST_DAY | HOLIDAY), timeBand (DAY | NIGHT), multiplier.
            5. Mỗi mục trong "holidays" và "workingDayOverrides" cần kèm "sourceSnippet" là câu gốc ngắn gọn trong văn bản đã dùng để trích xuất.
            Nếu văn bản không ghi năm cho ngày tháng năm mới khi đang ở cuối năm, hãy suy luận năm hợp lý theo ngày hiện tại.
            Chỉ trả về JSON thuần túy, KHÔNG markdown ```json, KHÔNG giải thích.
            Schema JSON:
            {
              "category": "CHẤM CÔNG" | "NGHỈ PHÉP" | "TIỀN LƯƠNG" | "VĂN HÓA DOANH NGHIỆP" | "QUY CHẾ CHUNG",
              "effectiveFrom": "<YYYY-MM-DD hoặc null>",
              "gracePeriodMinutes": <số nguyên hoặc null>,
              "standardWorkHours": <số thực hoặc null>,
              "otRateNormal": <số thực hoặc null>,
              "holidays": [
                {
                  "holidayName": "<tên kỳ nghỉ>",
                  "startDate": "<YYYY-MM-DD>",
                  "endDate": "<YYYY-MM-DD>",
                  "payMultiplier": 3.0,
                  "sourceSnippet": "<câu gốc ngắn gọn>"
                }
              ],
              "workingDayOverrides": [
                {
                  "workDate": "<YYYY-MM-DD>",
                  "isWorkingDay": true,
                  "reason": "<lý do đổi lịch làm>",
                  "sourceSnippet": "<câu gốc ngắn gọn>"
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
        String response = chatClient.generateResponse(systemInstruction, sampleText);
        if (response == null || response.isBlank()) {
            return null;
        }
        return parseLlmJson(response);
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

            List<SuggestedWorkingDayOverride> overrides = new ArrayList<>();
            if (root.has("workingDayOverrides") && root.get("workingDayOverrides").isArray()) {
                for (JsonNode oNode : root.get("workingDayOverrides")) {
                    try {
                        if (!oNode.hasNonNull("workDate")) continue;
                        LocalDate d = LocalDate.parse(oNode.get("workDate").asText().trim());
                        boolean isWork = !oNode.hasNonNull("isWorkingDay") || oNode.get("isWorkingDay").asBoolean();
                        String reason = oNode.hasNonNull("reason") && !oNode.get("reason").asText().isBlank()
                                ? oNode.get("reason").asText().trim()
                                : (isWork ? "Ngày đi làm bù theo thông báo" : "Ngày nghỉ hoán đổi theo thông báo");
                        String snippet = oNode.hasNonNull("sourceSnippet") && !oNode.get("sourceSnippet").asText().isBlank()
                                ? oNode.get("sourceSnippet").asText().trim()
                                : null;
                        overrides.add(new SuggestedWorkingDayOverride(d, isWork, reason, snippet));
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

            return new ExtractedParameters(
                    category, grace, penalty, workHours, ot, effectiveFrom,
                    holidays, overrides, List.of(), overtimePolicies, true);
        } catch (Exception e) {
            log.warn("Không thể parse JSON từ phản hồi LLM: {}", e.getMessage());
            return null;
        }
    }
}
