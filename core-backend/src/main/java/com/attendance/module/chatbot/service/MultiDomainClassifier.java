package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.chatbot.service.client.MockEmbeddingClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bộ phân loại đa miền dựa trên vector embedding và chat model được cấu hình.
 * TUYỆT ĐỐI KHÔNG HARDCODE TỪ KHÓA HAY STRING.CONTAINS("...") trong câu hỏi để phân loại ý định.
 * Hỗ trợ Multi-Label nhận diện quan hệ AND giữa các domain nghiệp vụ.
 */
@Slf4j
@Service
public class MultiDomainClassifier {

    private final EmbeddingClient embeddingClient;
    private final ChatModelClient chatClient;
    private final ObjectMapper objectMapper;

    private final Map<BusinessDomain, float[]> anchorVectors = new EnumMap<>(BusinessDomain.class);

    public static final double DEFAULT_VECTOR_THRESHOLD = 0.35;
    public static final double MOCK_VECTOR_THRESHOLD = 0.20;

    private static final Map<BusinessDomain, String> DOMAIN_ANCHORS = Map.of(
            BusinessDomain.SCHEDULE,
            "lịch làm việc phân ca ca kíp hôm nay tôi làm ca gì ca bắt đầu kết thúc lúc mấy giờ mấy giờ tan ca mấy giờ hết giờ làm việc ca của tôi tan làm lúc mấy giờ thời gian linh hoạt đầu ca vào ca lúc mấy giờ thời gian kết thúc ca làm đổi ca làm việc phân ca hôm nay bây giờ tôi điểm danh có được không bây h chấm công lúc này được không quét mặt check in lúc này có bị tính đi muộn không thời điểm này điểm danh có hợp lệ không bây giờ check in vào ca được chưa điểm danh lúc này có được không",

            BusinessDomain.ATTENDANCE,
            "hôm nay tôi đã điểm danh chưa sáng nay tôi check in lúc mấy giờ sáng nay đã check in chưa tôi đã chấm công chưa kiểm tra giờ vào ra điểm danh hôm nay số ngày làm việc tháng này của tôi tôi đã đi muộn mấy lần trong tháng thống kê chấm công cá nhân tình trạng điểm danh check out quét mặt điểm danh",

            BusinessDomain.LEAVE,
            "tôi còn bao nhiêu ngày phép năm quỹ nghỉ phép năm nay của tôi còn mấy ngày số ngày phép khả dụng đơn xin nghỉ phép của tôi đã được duyệt chưa tiến trình đơn từ của tôi đến đâu rồi đăng ký nghỉ ốm nghỉ phép thai sản đơn nghỉ phép ngày nghỉ phép",

            BusinessDomain.AUTH,
            "danh bạ nhân sự công ty thông tin email liên hệ của đồng nghiệp ai là quản lý trực tiếp của tôi trưởng phòng của tôi là ai liên hệ phòng ban nhân sự thông tin nhân sự sếp trực tiếp số điện thoại công vụ phòng ban",

            BusinessDomain.PAYROLL,
            "bảng lương tháng này của tôi tính lương như thế nào số ngày công chuẩn trong tháng tra cứu phiếu lương tiền lương làm thêm giờ mức lương cơ bản phụ cấp tạm ứng lương quyết toán lương mức lương cơ bản của tôi là bao nhiêu mức lương cơ bản của t là 20 triệu đúng không tiền lương cơ bản của mình lương cứng hiện tại tra cứu mức lương của em mức lương cơ bản của tôi là 35 triệu đúng không",

            BusinessDomain.ADJUSTMENT,
            "làm đơn giải trình chấm công bổ sung công do quên check in check out đơn giải trình đi muộn về sớm tiến trình duyệt đơn giải trình công yêu cầu sửa giờ chấm công giải trình bổ sung công",

            BusinessDomain.SYSTEM,
            "quy định quy chế chính sách nội bộ chung của công ty mức phạt đi làm muộn theo quy chế văn bản công thức tính tiền làm thêm giờ ngày chủ nhật theo quy định thủ tục hành chính chung của doanh nghiệp nội quy chính sách công ty quy chế nhân sự",

            BusinessDomain.GENERAL,
            "xin chào buổi sáng chào bạn bạn là ai thời tiết hôm nay thế nào trò chuyện tán gẫu ngoài lề cảm ơn bạn rất nhiều hello hi"
    );

    /**
     * Câu mẫu ngắn bổ sung (Multi-Prototype): điểm của domain = max(cosine với anchor dài, cosine với từng câu mẫu ngắn),
     * tránh hiện tượng vector anchor dài làm loãng độ tương đồng với các vế câu hỏi ngắn.
     */
    private static final Map<BusinessDomain, List<String>> SHORT_ANCHORS = Map.of(
            BusinessDomain.ADJUSTMENT, List.of(
                    "quên chấm công", "quên check in", "quên check out", "quên điểm danh",
                    "bổ sung công", "đơn giải trình chấm công", "thiếu công cần giải trình"),
            BusinessDomain.LEAVE, List.of(
                    "có bị trừ phép không", "trừ vào ngày phép năm")
    );

    private final Map<BusinessDomain, List<float[]>> shortAnchorVectors = new EnumMap<>(BusinessDomain.class);

    private static final Pattern TIME_PATTERN = Pattern.compile("(?i)\\b(\\d{1,2})(?:[h:](?:(\\d{1,2}))?)\\b");

    public record DomainClassificationResult(
            Set<BusinessDomain> activeDomains,
            Map<BusinessDomain, Double> domainScores,
            String classifiedBy,
            double topConfidence,
            Optional<LocalTime> claimedTime
    ) {}

    @Autowired
    public MultiDomainClassifier(
            @Autowired(required = false) EmbeddingClientFactory factory,
            ChatModelClientFactory chatModelClientFactory,
            ObjectMapper objectMapper) {
        this.embeddingClient = (factory != null) ? factory.getClient() : new MockEmbeddingClient();
        this.chatClient = chatModelClientFactory.getClient();
        this.objectMapper = (objectMapper != null) ? objectMapper : new ObjectMapper();
    }

    public MultiDomainClassifier(EmbeddingClient client, GeminiChatClient chatClient) {
        this.embeddingClient = (client != null) ? client : new MockEmbeddingClient();
        this.chatClient = chatClient;
        this.objectMapper = new ObjectMapper();
    }

    @PostConstruct
    public void initAnchors() {
        if (embeddingClient == null || !embeddingClient.isAvailable()) {
            log.warn("EmbeddingClient không khả dụng. Bỏ qua khởi tạo anchor vector cho MultiDomainClassifier.");
            return;
        }
        try {
            for (Map.Entry<BusinessDomain, String> entry : DOMAIN_ANCHORS.entrySet()) {
                float[] vec = embeddingClient.embedQuery(entry.getValue());
                anchorVectors.put(entry.getKey(), vec);
            }
            for (Map.Entry<BusinessDomain, List<String>> entry : SHORT_ANCHORS.entrySet()) {
                List<float[]> vecs = new ArrayList<>();
                for (String phrase : entry.getValue()) {
                    vecs.add(embeddingClient.embedQuery(phrase));
                }
                shortAnchorVectors.put(entry.getKey(), vecs);
            }
            log.info("MultiDomainClassifier: Đã khởi tạo Semantic Anchor Vectors cho {} domains", anchorVectors.size());
        } catch (Exception e) {
            log.error("Lỗi khi khởi tạo Semantic Anchor Vectors cho MultiDomainClassifier: {}", e.getMessage(), e);
        }
    }

    public DomainClassificationResult classify(String message) {
        if (message == null || message.isBlank()) {
            return new DomainClassificationResult(
                    EnumSet.of(BusinessDomain.GENERAL),
                    Map.of(BusinessDomain.GENERAL, 1.0),
                    "FALLBACK",
                    1.0,
                    Optional.empty()
            );
        }

        if (anchorVectors.isEmpty()) {
            initAnchors();
        }

        Optional<LocalTime> claimedTime = extractClaimedTime(message);
        double threshold = getVectorThreshold();

        List<String> segments = extractQuerySegments(message);
        Set<BusinessDomain> detectedDomains = EnumSet.noneOf(BusinessDomain.class);
        Map<BusinessDomain, Double> maxScores = new EnumMap<>(BusinessDomain.class);

        for (String segment : segments) {
            float[] segVec = embeddingClient.embedQuery(segment);
            if (segVec == null || segVec.length == 0) {
                continue;
            }

            BusinessDomain bestSegDomain = null;
            double bestSegSim = -1.0;
            Map<BusinessDomain, Double> segScores = new EnumMap<>(BusinessDomain.class);

            for (Map.Entry<BusinessDomain, float[]> entry : anchorVectors.entrySet()) {
                BusinessDomain domain = entry.getKey();
                double sim = computeCosineSimilarity(segVec, entry.getValue());
                List<float[]> shorts = shortAnchorVectors.get(domain);
                if (shorts != null) {
                    for (float[] shortVec : shorts) {
                        sim = Math.max(sim, computeCosineSimilarity(segVec, shortVec));
                    }
                }
                maxScores.merge(domain, sim, Math::max);
                segScores.put(domain, sim);

                if (domain != BusinessDomain.GENERAL && sim > bestSegSim) {
                    bestSegSim = sim;
                    bestSegDomain = domain;
                }
            }

            if (bestSegDomain != null && bestSegSim >= threshold) {
                log.debug("SEGMENT '{}' -> best: {} (sim={}), scores={}", segment, bestSegDomain, bestSegSim, segScores);
                detectedDomains.add(bestSegDomain);
                // Cho phép nhận diện thêm domain đồng hạng trong cùng segment nếu điểm rất sát (>= 88% điểm cao nhất)
                for (Map.Entry<BusinessDomain, Double> entry : segScores.entrySet()) {
                    BusinessDomain d = entry.getKey();
                    if (d != BusinessDomain.GENERAL && d != bestSegDomain) {
                        double s = entry.getValue();
                        if (s >= threshold && s >= bestSegSim * 0.88) {
                            detectedDomains.add(d);
                        }
                    }
                }
            } else {
                log.debug("SEGMENT '{}' -> REJECTED best: {} (sim={}) < threshold {}", segment, bestSegDomain, bestSegSim, threshold);
            }
        }

        double highestScore = maxScores.values().stream().max(Double::compareTo).orElse(0.0);

        // Multi-Label check: Nếu nhận diện được ít nhất 1 domain nghiệp vụ
        if (!detectedDomains.isEmpty()) {
            log.debug("MultiDomainClassifier classified '{}' -> Domains: {}, Scores: {}", message, detectedDomains, maxScores);
            return new DomainClassificationResult(
                    detectedDomains,
                    maxScores,
                    "VECTOR_COSINE",
                    highestScore,
                    claimedTime
            );
        }

        // Tầng AI Fallback: Khi Vector Embedding không đủ tự tin -> gọi chat model đã chọn.
        if (chatClient != null && chatClient.isAvailable()) {
            DomainClassificationResult aiResult = callModelNluFallback(message, claimedTime);
            if (aiResult != null && !aiResult.activeDomains().isEmpty()) {
                return aiResult;
            }
        }

        // Fallback mặc định
        BusinessDomain fallbackDomain = (highestScore >= threshold)
                ? maxScores.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(BusinessDomain.GENERAL)
                : BusinessDomain.GENERAL;

        return new DomainClassificationResult(
                EnumSet.of(fallbackDomain),
                maxScores,
                "FALLBACK",
                highestScore,
                claimedTime
        );
    }

    private DomainClassificationResult callModelNluFallback(String userMessage, Optional<LocalTime> claimedTime) {
        try {
            String systemPrompt = """
                    Bạn là bộ phân tích ý định đa miền (Multi-Domain NLU Classifier) cho hệ thống Chấm công & Quản trị Nhân sự.
                    Đọc câu hỏi của nhân viên và xác định TẤT CẢ các Domain nghiệp vụ liên quan (hỗ trợ nhiều Domain nếu là câu hỏi ghép AND):
                    - SCHEDULE: Lịch làm việc & Ca kíp (ca mấy giờ, tan ca, vào ca, giờ làm việc...)
                    - ATTENDANCE: Chấm công & Điểm danh (check-in, check-out, đi muộn, ngày công...)
                    - LEAVE: Nghỉ phép & Đơn từ (phép năm, đơn xin nghỉ, tiến trình duyệt...)
                    - AUTH: Nhân sự, Danh bạ công vụ & Phân quyền (quản lý trực tiếp, email đồng nghiệp...)
                    - PAYROLL: Lương & Công chuẩn (bảng lương, phiếu lương, phụ cấp...)
                    - ADJUSTMENT: Giải trình công (quên chấm công, bổ sung công...)
                    - SYSTEM: Quy chế & Chính sách chung (nội quy công ty...)
                    - GENERAL: Trò chuyện ngoài lề, chào hỏi

                    Định dạng trả về BẮT BUỘC là 1 chuỗi JSON hợp lệ duy nhất:
                    {"domains": ["SCHEDULE", "LEAVE"], "confidence": 0.95, "claimed_time": "HH:mm nếu có"}
                    """;
            String response = chatClient.generateResponse(systemPrompt, "Câu hỏi: \"" + userMessage + "\"");
            if (response == null || response.isBlank()) {
                return null;
            }

            String cleaned = response.trim();
            if (cleaned.startsWith("```json")) {
                cleaned = cleaned.substring(7);
            } else if (cleaned.startsWith("```")) {
                cleaned = cleaned.substring(3);
            }
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.substring(0, cleaned.length() - 3);
            }
            cleaned = cleaned.trim();

            JsonNode root = objectMapper.readTree(cleaned);
            Set<BusinessDomain> domains = EnumSet.noneOf(BusinessDomain.class);
            if (root.has("domains") && root.get("domains").isArray()) {
                for (JsonNode dNode : root.get("domains")) {
                    try {
                        domains.add(BusinessDomain.valueOf(dNode.asText().trim().toUpperCase()));
                    } catch (Exception ignored) {}
                }
            }
            double conf = root.has("confidence") ? root.get("confidence").asDouble() : 0.85;
            Optional<LocalTime> aiClaimedTime = claimedTime;
            if (root.has("claimed_time") && !root.get("claimed_time").isNull()) {
                try {
                    String timeStr = root.get("claimed_time").asText().trim();
                    aiClaimedTime = Optional.of(LocalTime.parse(timeStr));
                } catch (Exception ignored) {}
            }

            if (!domains.isEmpty()) {
                String provider = (chatClient != null && chatClient.getProviderName() != null) ? chatClient.getProviderName() : "GEMINI";
                return new DomainClassificationResult(domains, Map.of(), provider + "_AI", conf, aiClaimedTime);
            }
        } catch (Exception e) {
            log.warn("Chat model NLU fallback failed: {}", e.getMessage());
        }
        return null;
    }

    private List<String> extractQuerySegments(String message) {
        List<String> segments = new ArrayList<>();
        if (message == null || message.isBlank()) {
            return segments;
        }
        String trimmed = message.trim();

        // Tránh bẻ đôi các cụm danh từ ghép ngắn ("chế độ và phúc lợi", "tiền lương và thưởng")
        // Tách theo dấu câu hoặc liên từ chuyển vế độc lập; với "và", chỉ tách khi cả hai vế đủ dài làm mệnh đề độc lập (>= 10 ký tự)
        String[] primarySplit = trimmed.split("(?i)[\\r\\n.?!;]+|,\\s+|\\s+(?:đồng thời|trong khi đó|mặt khác|sau đó|cũng như|ngoài ra)\\s+");
        for (String part : primarySplit) {
            String partTrimmed = part.trim();
            if (partTrimmed.length() < 4) continue;
            String[] andSplit = partTrimmed.split("(?i)\\s+và\\s+");
            if (andSplit.length > 1 && java.util.Arrays.stream(andSplit).allMatch(s -> s.trim().length() >= 10)) {
                for (String sub : andSplit) {
                    segments.add(sub.trim());
                }
            } else {
                segments.add(partTrimmed);
            }
        }
        if (segments.isEmpty()) {
            segments.add(trimmed);
        }
        return segments;
    }

    public Optional<LocalTime> extractClaimedTime(String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        Matcher matcher = TIME_PATTERN.matcher(message);
        if (matcher.find()) {
            try {
                int hour = Integer.parseInt(matcher.group(1));
                String minStr = matcher.group(2);
                int minute = (minStr != null && !minStr.isBlank()) ? Integer.parseInt(minStr) : 0;
                if (hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59) {
                    return Optional.of(LocalTime.of(hour, minute));
                }
            } catch (Exception ignored) {}
        }
        return Optional.empty();
    }

    public static double computeCosineSimilarity(float[] vectorA, float[] vectorB) {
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

    public double getVectorThreshold() {
        if (embeddingClient != null && "MOCK".equalsIgnoreCase(embeddingClient.getProviderName())) {
            return MOCK_VECTOR_THRESHOLD;
        }
        return DEFAULT_VECTOR_THRESHOLD;
    }
}
