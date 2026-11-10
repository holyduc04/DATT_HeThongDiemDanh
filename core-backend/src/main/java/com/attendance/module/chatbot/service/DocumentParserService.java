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

    public record ExtractedParameters(
            String detectedCategory,
            Integer suggestedGracePeriodMinutes,
            Long suggestedPenaltyAmount,
            Double suggestedStandardWorkHours,
            Double suggestedOtRateNormal,
            LocalDate suggestedEffectiveFrom
    ) {
        public ExtractedParameters(
                String detectedCategory,
                Integer suggestedGracePeriodMinutes,
                Long suggestedPenaltyAmount,
                Double suggestedStandardWorkHours,
                Double suggestedOtRateNormal) {
            this(detectedCategory, suggestedGracePeriodMinutes, suggestedPenaltyAmount, suggestedStandardWorkHours, suggestedOtRateNormal, null);
        }
    }

    public ExtractedParameters extractParameters(String text) {
        if (text == null || text.isBlank()) {
            return new ExtractedParameters("QUY CHẾ CHUNG", null, null, null, null);
        }

        // 1. Ưu tiên chat model đã cấu hình nếu có sẵn
        if (chatClient != null && chatClient.isAvailable()) {
            try {
                ExtractedParameters llmResult = extractWithLlm(text);
                if (llmResult != null) {
                    return llmResult;
                }
            } catch (Exception e) {
                log.warn("Trích xuất tham số qua LLM gặp sự cố, chuyển sang bộ phân tích vector semantic: {}", e.getMessage());
            }
        }

        // 2. Vector Semantic Evaluation & Locator
        return extractWithVectorSearch(text);
    }

    private ExtractedParameters extractWithLlm(String text) {
        String systemInstruction = """
            Bạn là chuyên gia phân tích chính sách nhân sự và chấm công doanh nghiệp.
            Nhiệm vụ: Trích xuất các tham số vận hành từ văn bản quy chế thành định dạng JSON chuẩn.
            Chỉ trả về chuỗi JSON thuần túy, KHÔNG dùng markdown ```json, KHÔNG giải thích.
            Schema JSON:
            {
              "category": "CHẤM CÔNG" | "NGHỈ PHÉP" | "TIỀN LƯƠNG" | "VĂN HÓA DOANH NGHIỆP" | "QUY CHẾ CHUNG",
              "effectiveFrom": "<chuỗi ngày YYYY-MM-DD nếu văn bản nêu ngày có hiệu lực/áp dụng, hoặc null nếu không có>",
              "gracePeriodMinutes": <số nguyên phút đi muộn/đến muộn/thời gian linh hoạt cho phép tối đa, hoặc null nếu không có>,
              "penaltyAmount": <số tiền phạt/khấu trừ khi vi phạm đi muộn tính theo VNĐ (ví dụ 150000), hoặc null nếu không có>,
              "standardWorkHours": <số giờ làm việc tiêu chuẩn trong ngày (ví dụ 8.0), hoặc null nếu không có>,
              "otRateNormal": <hệ số làm thêm ngày thường (ví dụ 1.5), hoặc null nếu không có>
            }
            """;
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

            return new ExtractedParameters(category, grace, penalty, workHours, ot, effectiveFrom);
        } catch (Exception e) {
            log.warn("Không thể parse JSON từ phản hồi LLM: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Vector Semantic Evaluation & Locator engine.
     * Categorizes using 4 Anchor Vectors, and locates parameters using semantic similarity.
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
        return new ExtractedParameters(detectedCategory, gracePeriod, penaltyAmount, standardWorkHours, otRate, effectiveDate);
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
