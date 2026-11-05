package com.attendance.module.chatbot.service;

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
import java.nio.charset.StandardCharsets;

@Slf4j
@Service
public class DocumentParserService {

    private final GeminiChatClient geminiChatClient;
    private final ObjectMapper objectMapper;

    public DocumentParserService() {
        this(null, new ObjectMapper());
    }

    @Autowired
    public DocumentParserService(
            @Autowired(required = false) GeminiChatClient geminiChatClient,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this.geminiChatClient = geminiChatClient;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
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
            Double suggestedOtRateNormal
    ) {}

    public ExtractedParameters extractParameters(String text) {
        if (text == null || text.isBlank()) {
            return new ExtractedParameters("QUY CHẾ CHUNG", null, null, null, null);
        }

        // 1. Ưu tiên sử dụng mô hình LLM (Gemini Flash) để hiểu ngữ nghĩa tự nhiên đa dạng
        if (geminiChatClient != null && geminiChatClient.isAvailable()) {
            try {
                ExtractedParameters llmResult = extractWithLlm(text);
                if (llmResult != null) {
                    return llmResult;
                }
            } catch (Exception e) {
                log.warn("Trích xuất tham số qua LLM gặp sự cố, chuyển sang bộ phân tích regex: {}", e.getMessage());
            }
        }

        // 2. Dự phòng bằng bộ phân tích regex nâng cao
        return extractWithRegex(text);
    }

    private ExtractedParameters extractWithLlm(String text) {
        String systemInstruction = """
            Bạn là chuyên gia phân tích chính sách nhân sự và chấm công doanh nghiệp.
            Nhiệm vụ: Trích xuất các tham số vận hành từ văn bản quy chế thành định dạng JSON chuẩn.
            Chỉ trả về chuỗi JSON thuần túy, KHÔNG dùng markdown ```json, KHÔNG giải thích.
            Schema JSON:
            {
              "category": "CHẤM CÔNG" | "NGHỈ PHÉP" | "TIỀN LƯƠNG" | "VĂN HÓA DOANH NGHIỆP" | "QUY CHẾ CHUNG",
              "gracePeriodMinutes": <số nguyên phút đi muộn/đến muộn/ân hạn cho phép tối đa, hoặc null nếu không có>,
              "penaltyAmount": <số tiền phạt/khấu trừ khi vi phạm đi muộn tính theo VNĐ (ví dụ 150000), hoặc null nếu không có>,
              "standardWorkHours": <số giờ làm việc tiêu chuẩn trong ngày (ví dụ 8.0), hoặc null nếu không có>,
              "otRateNormal": <hệ số làm thêm ngày thường (ví dụ 1.5), hoặc null nếu không có>
            }
            """;
        String sampleText = text.length() > 4000 ? text.substring(0, 4000) : text;
        String response = geminiChatClient.generateResponse(systemInstruction, sampleText);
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

            return new ExtractedParameters(category, grace, penalty, workHours, ot);
        } catch (Exception e) {
            log.warn("Không thể parse JSON từ phản hồi LLM: {}", e.getMessage());
            return null;
        }
    }

    public ExtractedParameters extractWithRegex(String text) {
        String detectedCategory = "QUY CHẾ CHUNG";
        String lower = text.toLowerCase();
        if (lower.contains("chấm công") || lower.contains("đi muộn") || lower.contains("về sớm")
                || lower.contains("đến muộn") || lower.contains("check-in") || lower.contains("check in")
                || lower.contains("ca làm việc") || lower.contains("thời gian làm việc")
                || lower.contains("làm thêm giờ") || lower.contains("overtime") || lower.contains("vào ca")) {
            detectedCategory = "CHẤM CÔNG";
        } else if (lower.contains("nghỉ phép") || lower.contains("phép năm") || lower.contains("thai sản") || lower.contains("ốm đau")) {
            detectedCategory = "NGHỈ PHÉP";
        } else if (lower.contains("lương") || lower.contains("phụ cấp") || lower.contains("thưởng") || lower.contains("tạm ứng")) {
            detectedCategory = "TIỀN LƯƠNG";
        } else if (lower.contains("trang phục") || lower.contains("tác phong") || lower.contains("đồng phục") || lower.contains("casual friday")) {
            detectedCategory = "VĂN HÓA DOANH NGHIỆP";
        }

        Integer graceMinutes = null;
        Long penaltyAmount = null;
        Double workHours = null;
        Double otRate = null;

        if ("CHẤM CÔNG".equals(detectedCategory) || lower.contains("ân hạn") || lower.contains("khấu trừ")
                || lower.contains("phạt") || lower.contains("muộn") || lower.contains("trễ")) {

            // Grace period: Hỗ trợ "đến muộn tối đa 15 phút", "cho phép đi muộn 15 phút", "linh hoạt đầu ca 15 phút", "ân hạn 10 phút"
            java.util.regex.Pattern gracePattern = java.util.regex.Pattern.compile(
                "(?iu)(?:linh\\s*hoạt\\s*đầu\\s*(?:giờ|ca)|thời\\s*gian\\s*linh\\s*hoạt|linh\\s*hoạt|ân\\s*hạn|cho\\s*phép|tối\\s*đa|đến\\s*muộn|đi\\s*muộn|vào\\s*ca\\s*trễ|vào\\s*trễ|đi\\s*trễ|trễ|muộn)[^0-9\\n\\r.]{0,35}?(\\d{1,2})\\s*phút",
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE
            );
            java.util.regex.Matcher graceMatcher = gracePattern.matcher(text);
            if (graceMatcher.find()) {
                try {
                    graceMinutes = Integer.parseInt(graceMatcher.group(1));
                } catch (Exception ignored) {}
            }

            // Penalty amount: Hỗ trợ "phạt 150.000 nghìn đồng", "phạt 150k", "bị phạt 150 nghìn đồng", "khấu trừ 120.000 VNĐ", "phạt 150 ngàn"
            java.util.regex.Pattern penaltyPattern = java.util.regex.Pattern.compile(
                "(?iu)(?:khấu\\s*trừ|tiền\\s*phạt|bị\\s*phạt|phạt|chế\\s*tài|trừ)[^0-9\\n\\r]{0,40}?([0-9]{1,3}(?:[.,][0-9]{3})*|[0-9]+)\\s*(k|nghìn|ngàn|triệu)?\\s*(?:vnđ|vnd|đ|đồng)?",
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE
            );
            java.util.regex.Matcher penaltyMatcher = penaltyPattern.matcher(text);
            if (penaltyMatcher.find()) {
                try {
                    String numStr = penaltyMatcher.group(1).replace(".", "").replace(",", "").trim();
                    long baseVal = Long.parseLong(numStr);
                    String unit = penaltyMatcher.group(2);
                    if (unit != null) {
                        String u = unit.toLowerCase();
                        if (u.equals("k") || u.equals("nghìn") || u.equals("ngàn")) {
                            if (baseVal < 10000) {
                                baseVal = baseVal * 1000L;
                            }
                        } else if (u.equals("triệu")) {
                            baseVal = baseVal * 1_000_000L;
                        }
                    }
                    penaltyAmount = baseVal;
                } catch (Exception ignored) {}
            }

            // Standard work hours: "8 giờ/ngày", "8 tiếng/ngày", "8h/ngày", "8.0 giờ/ngày"
            java.util.regex.Pattern workPattern = java.util.regex.Pattern.compile(
                "(?iu)(?:thời\\s*gian\\s*làm\\s*việc\\s*tiêu\\s*chuẩn|tiêu\\s*chuẩn|làm\\s*việc|thời\\s*gian)[^0-9\\n\\r]{0,30}?(\\d{1,2}(?:[.,]\\d+)?)\\s*(?:giờ|tiếng|h)\\s*(?:/|mỗi)?\\s*(?:ngày|ca)?",
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE
            );
            java.util.regex.Matcher workMatcher = workPattern.matcher(text);
            if (workMatcher.find()) {
                try {
                    String clean = workMatcher.group(1).replace(",", ".").trim();
                    workHours = Double.parseDouble(clean);
                } catch (Exception ignored) {}
            }

            // OT rate normal: "hệ số 1.5", "150%"
            java.util.regex.Pattern otPattern = java.util.regex.Pattern.compile(
                "(?iu)(?:ngày\\s*làm\\s*việc\\s*bình\\s*thường|ngày\\s*thường|tăng\\s*ca|ot)[^\\n\\r]{0,40}?(?:hệ\\s*số\\s*(\\d+(?:[.,]\\d+)?)|(\\d{2,3})\\s*%)",
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE
            );
            java.util.regex.Matcher otMatcher = otPattern.matcher(text);
            if (otMatcher.find()) {
                try {
                    if (otMatcher.group(1) != null) {
                        otRate = Double.parseDouble(otMatcher.group(1).replace(",", "."));
                    } else if (otMatcher.group(2) != null) {
                        otRate = Double.parseDouble(otMatcher.group(2)) / 100.0;
                    }
                } catch (Exception ignored) {}
            }
        }

        return new ExtractedParameters(detectedCategory, graceMinutes, penaltyAmount, workHours, otRate);
    }
}
