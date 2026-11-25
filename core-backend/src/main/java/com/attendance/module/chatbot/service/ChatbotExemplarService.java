package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.engine.cache.QueryEmbeddingCache;
import com.attendance.module.chatbot.engine.learning.PrivacyEntityScrubber;
import com.attendance.module.chatbot.model.ChatbotExemplar;
import com.attendance.module.chatbot.repository.ChatbotExemplarRepository;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Quản lý kho tri thức giải pháp mẫu (Dynamic Solution Store) với RAM Index 2 tầng:
 * - Tầng 1 (O(1), < 0.01ms, 0 Embedding API): {@code exactByNormalizedQuery} tra khớp chuẩn hóa không dấu + scrub.
 * - Tầng 2 (~0.2ms, 0 SQL): {@code ramVectorEntries} quét Cosine Similarity trên mảng float trong RAM
 *   kết hợp {@link QueryEmbeddingCache}.
 * Mọi thay đổi (học mới / phạt bác bỏ) được đồng bộ Write-Through trực tiếp lên RAM Index.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatbotExemplarService {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NON_WORD_PUNCT = Pattern.compile("[?!.,;:'\"()\\[\\]{}]+");

    private final ChatbotExemplarRepository exemplarRepository;
    private final EmbeddingClientFactory embeddingClientFactory;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private QueryEmbeddingCache queryEmbeddingCache;

    @Autowired(required = false)
    private PrivacyEntityScrubber privacyEntityScrubber;

    // RAM Index Tầng 1: Exact Normalized HashMap (O(1), 0 Embedding API call)
    private final ConcurrentHashMap<String, ChatbotExemplar> exactByNormalizedQuery = new ConcurrentHashMap<>();

    // RAM Index Tầng 2: Verified/Active Vector List (0 SQL khi tra cứu)
    private final CopyOnWriteArrayList<ChatbotExemplar> ramVectorEntries = new CopyOnWriteArrayList<>();

    private final AtomicBoolean memoryIndexLoaded = new AtomicBoolean(false);

    public record ScoredExemplar(ChatbotExemplar exemplar, double score) {}

    public enum MatchTier {
        EXACT_HASH,
        RAM_VECTOR
    }

    public record FastPathMatch(ChatbotExemplar exemplar, double score, MatchTier tier) {}

    @PostConstruct
    public void initSeedExemplarsIfEmpty() {
        try {
            if (exemplarRepository.count() == 0) {
                log.info("[DYNAMIC_EXEMPLAR] Khởi tạo các mẫu hạt giống ban đầu (Canonical Seed Exemplars)...");
                seedInitialKnowledge();
            }
            refreshMemoryIndex();
        } catch (Exception e) {
            log.warn("[DYNAMIC_EXEMPLAR] Không thể khởi tạo seed exemplars (có thể do DB chưa migrate): {}", e.getMessage());
        }
    }

    /**
     * Tự động làm giàu lời giải (Solution Enrichment):
     * Lưu lại hoặc cập nhật số lần giải thành công của một biến thể câu hỏi và đồng bộ nóng lên RAM Index.
     */
    @Transactional
    public void recordOrEnrichSolution(String query, String planJson, String domain, String intentLabel) {
        if (query == null || query.isBlank() || planJson == null || planJson.isBlank()) {
            return;
        }

        try {
            String trimmedQuery = query.trim();
            Optional<ChatbotExemplar> existingOpt = exemplarRepository.findFirstByNaturalQueryAndIsActiveTrue(trimmedQuery);
            if (existingOpt.isPresent()) {
                ChatbotExemplar existing = existingOpt.get();
                existing.setUsageCount(existing.getUsageCount() + 1);
                existing.setPositiveFeedback(existing.getPositiveFeedback() + 1);
                existing.setQueryPlanJson(planJson);
                ChatbotExemplar saved = exemplarRepository.save(existing);
                upsertInMemoryIndex(saved != null ? saved : existing);
                log.info("[DYNAMIC_EXEMPLAR] Tăng điểm giải pháp thành công cho câu: '{}' (Usage: {})", trimmedQuery, existing.getUsageCount());
                return;
            }

            EmbeddingClient client = embeddingClientFactory.getClient();
            if (client == null || !client.isAvailable()) {
                log.debug("[DYNAMIC_EXEMPLAR] Embedding client không khả dụng, bỏ qua lưu vector.");
                return;
            }

            float[] vector = embedWithCache(client, trimmedQuery);
            if (vector == null || vector.length == 0) {
                return;
            }

            ChatbotExemplar newExemplar = ChatbotExemplar.builder()
                    .naturalQuery(trimmedQuery)
                    .normalizedPattern(trimmedQuery)
                    .domain(domain != null ? domain : "GENERAL")
                    .intentLabel(intentLabel)
                    .queryPlanJson(planJson)
                    .embeddingProvider(client.getProviderName())
                    .embeddingDimension(client.getDimension())
                    .embeddingVector(vector)
                    .usageCount(1)
                    .positiveFeedback(1)
                    .isVerified(true)
                    .isActive(true)
                    .build();

            ChatbotExemplar saved = exemplarRepository.save(newExemplar);
            upsertInMemoryIndex(saved != null ? saved : newExemplar);
            log.info("[DYNAMIC_EXEMPLAR] Tự động học & làm giàu thêm 1 giải pháp mẫu: '{}' (Domain: {})", trimmedQuery, domain);
        } catch (Exception e) {
            log.warn("[DYNAMIC_EXEMPLAR] Lỗi khi lưu solution exemplar: {}", e.getMessage());
        }
    }

    /**
     * Tra cứu nhanh cho {@link ChatbotExecutionRouter} (chỉ trả mẫu {@code is_verified = true}):
     * - Bước 1: Exact Normalized HashMap O(1) (< 0.01ms, KHÔNG gọi Embedding API).
     * - Bước 2: RAM Vector scan (0 SQL, dùng {@link QueryEmbeddingCache} nếu có).
     */
    public Optional<FastPathMatch> findVerifiedFastPath(String query, double minVectorThreshold) {
        if (query == null || query.isBlank()) {
            return Optional.empty();
        }
        try {
            ensureMemoryIndexLoaded();

            // Tầng 1: O(1) Exact Normalized HashMap (0 Embedding API call, 0 SQL)
            String normKey = normalizeQueryKey(query);
            if (!normKey.isEmpty()) {
                ChatbotExemplar exact = exactByNormalizedQuery.get(normKey);
                if (exact != null && Boolean.TRUE.equals(exact.getIsActive()) && Boolean.TRUE.equals(exact.getIsVerified())) {
                    return Optional.of(new FastPathMatch(exact, 1.0, MatchTier.EXACT_HASH));
                }
            }

            // Tầng 2: Quét mảng vector trên RAM (0 SQL)
            // Nếu dùng Local Embedding (< 30ms) hoặc Mock -> embed trực tiếp;
            // Nếu dùng Remote HTTP Embedding (Gemini/OpenAI, 700-2000ms) -> CHỈ đọc RAM cache (0 HTTP chặn cửa Router!).
            if (ramVectorEntries.isEmpty()) {
                return Optional.empty();
            }
            EmbeddingClient client = embeddingClientFactory != null ? embeddingClientFactory.getClient() : null;
            if (client == null || !client.isAvailable()) {
                return Optional.empty();
            }
            float[] queryVector = client.isLocalFast()
                    ? embedWithCache(client, query.trim())
                    : (queryEmbeddingCache != null ? queryEmbeddingCache.getIfPresent(client.getProviderName(), query.trim()) : null);
            if (queryVector == null || queryVector.length == 0) {
                return Optional.empty();
            }

            ChatbotExemplar best = null;
            double bestSim = minVectorThreshold;
            for (ChatbotExemplar ex : ramVectorEntries) {
                if (ex == null || !Boolean.TRUE.equals(ex.getIsActive()) || !Boolean.TRUE.equals(ex.getIsVerified())) {
                    continue;
                }
                double sim = computeCosineSimilarity(queryVector, ex.getEmbeddingVector());
                if (sim >= bestSim) {
                    bestSim = sim;
                    best = ex;
                }
            }
            return best != null
                    ? Optional.of(new FastPathMatch(best, bestSim, MatchTier.RAM_VECTOR))
                    : Optional.empty();
        } catch (Exception e) {
            log.debug("[DYNAMIC_EXEMPLAR] Lỗi tra cứu FastPath RAM Index: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Tìm kiếm các ví dụ tương đồng nhất trong kho tri thức dựa trên RAM Index 2 tầng (Exact Hash O(1) + RAM Vector).
     */
    @Transactional(readOnly = true)
    public List<ScoredExemplar> findSimilarExemplars(String query, int topK, double minThreshold) {
        if (query == null || query.isBlank() || topK <= 0) {
            return Collections.emptyList();
        }

        try {
            ensureMemoryIndexLoaded();

            // Tầng 1: Nếu chỉ cần Top-1 và trúng Exact Normalized HashMap -> trả ngay không cần gọi Embedding API!
            String normKey = normalizeQueryKey(query);
            if (topK == 1 && !normKey.isEmpty()) {
                ChatbotExemplar exact = exactByNormalizedQuery.get(normKey);
                if (exact != null && Boolean.TRUE.equals(exact.getIsActive()) && Boolean.TRUE.equals(exact.getIsVerified())) {
                    return List.of(new ScoredExemplar(exact, 1.0));
                }
            }

            if (ramVectorEntries.isEmpty()) {
                return Collections.emptyList();
            }

            EmbeddingClient client = embeddingClientFactory != null ? embeddingClientFactory.getClient() : null;
            if (client == null || !client.isAvailable()) {
                return Collections.emptyList();
            }

            float[] queryVector = embedWithCache(client, query.trim());
            if (queryVector == null || queryVector.length == 0) {
                return Collections.emptyList();
            }

            List<ScoredExemplar> scored = new ArrayList<>();
            for (ChatbotExemplar ex : ramVectorEntries) {
                if (ex == null || !Boolean.TRUE.equals(ex.getIsActive())) {
                    continue;
                }
                double sim = computeCosineSimilarity(queryVector, ex.getEmbeddingVector());
                if (sim >= minThreshold) {
                    scored.add(new ScoredExemplar(ex, sim));
                }
            }

            scored.sort((a, b) -> Double.compare(b.score(), a.score()));
            return scored.stream().limit(topK).collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("[DYNAMIC_EXEMPLAR] Lỗi khi tìm kiếm exemplars tương đồng: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * Đồng bộ nóng (Write-Through) một {@link ChatbotExemplar} lên RAM Index 2 tầng.
     * Nếu mẫu bị tắt {@code isActive = false} hoặc {@code isVerified = false}, lập tức loại khỏi index.
     */
    public void upsertInMemoryIndex(ChatbotExemplar ex) {
        if (ex == null) {
            return;
        }
        ensureMemoryIndexLoaded();
        if (!Boolean.TRUE.equals(ex.getIsActive()) || !Boolean.TRUE.equals(ex.getIsVerified())) {
            evictFromMemoryIndex(ex.getId());
            return;
        }
        if (ex.getId() != null) {
            evictFromMemoryIndex(ex.getId());
        }
        indexSingleEntry(ex);
    }

    /**
     * Xóa ngay lập tức một exemplar khỏi cả 2 tầng RAM Index (khi bị bác bỏ hoặc vô hiệu hóa).
     */
    public void evictFromMemoryIndex(Long exemplarId) {
        if (exemplarId == null) {
            return;
        }
        exactByNormalizedQuery.entrySet().removeIf(e -> e.getValue() != null && Objects.equals(e.getValue().getId(), exemplarId));
        ramVectorEntries.removeIf(e -> e != null && Objects.equals(e.getId(), exemplarId));
    }

    /**
     * Tải lại toàn bộ RAM Index 2 tầng từ DB.
     */
    public synchronized void refreshMemoryIndex() {
        exactByNormalizedQuery.clear();
        ramVectorEntries.clear();
        if (exemplarRepository == null) {
            memoryIndexLoaded.set(true);
            return;
        }
        List<ChatbotExemplar> candidates = exemplarRepository.findByIsActiveTrueAndIsVerifiedTrue();
        if (candidates == null || candidates.isEmpty()) {
            candidates = exemplarRepository.findByIsActiveTrue();
        }
        if (candidates != null) {
            for (ChatbotExemplar ex : candidates) {
                indexSingleEntry(ex);
            }
        }
        memoryIndexLoaded.set(true);
    }

    /**
     * Chuẩn hóa câu hỏi làm khóa Exact HashMap O(1):
     * scrub PII/ngày/tiền/giờ -> lowercase -> bỏ dấu tiếng Việt -> bỏ dấu câu -> gom khoảng trắng.
     */
    public String normalizeQueryKey(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return "";
        }
        PrivacyEntityScrubber scrubber = privacyEntityScrubber != null
                ? privacyEntityScrubber
                : new PrivacyEntityScrubber();
        String scrubbed = scrubber.scrubToPattern(rawQuery);
        if (scrubbed == null || scrubbed.isBlank()) {
            return "";
        }
        String lower = scrubbed.toLowerCase(Locale.ROOT).replace('đ', 'd');
        String decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD);
        String noAccent = COMBINING_MARKS.matcher(decomposed).replaceAll("");
        String noPunct = NON_WORD_PUNCT.matcher(noAccent).replaceAll(" ");
        return noPunct.replaceAll("\\s+", " ").trim();
    }

    /**
     * Tính Cosine Similarity giữa 2 câu (hỗ trợ {@link ChatbotExecutionRouter} phát hiện Implicit Re-ask).
     */
    public double computeQuerySimilarity(String queryA, String queryB) {
        if (queryA == null || queryB == null || queryA.isBlank() || queryB.isBlank()) {
            return 0.0;
        }
        String normA = normalizeQueryKey(queryA);
        String normB = normalizeQueryKey(queryB);
        if (!normA.isEmpty() && normA.equals(normB)) {
            return 1.0;
        }
        try {
            EmbeddingClient client = embeddingClientFactory != null ? embeddingClientFactory.getClient() : null;
            if (client == null || !client.isAvailable()) {
                return 0.0;
            }
            float[] vA = embedWithCache(client, queryA.trim());
            float[] vB = embedWithCache(client, queryB.trim());
            return computeCosineSimilarity(vA, vB);
        } catch (Exception e) {
            return 0.0;
        }
    }

    /**
     * Format danh sách Exemplars tìm được thành khối hướng dẫn sinh động cho LLM Prompt.
     */
    public String formatExemplarsForPrompt(List<ScoredExemplar> exemplars) {
        if (exemplars == null || exemplars.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder("\n=== VÍ DỤ TƯƠNG ĐỒNG TỰ ĐỘNG TRÍCH XUẤT TỪ KHO TRI THỨC (DYNAMIC EXEMPLARS) ===\n");
        sb.append("Dưới đây là các cấu trúc tương đồng đã được thẩm định thành công trong quá khứ:\n");
        for (int i = 0; i < exemplars.size(); i++) {
            var sc = exemplars.get(i);
            sb.append(String.format("- Mẫu %d: \"%s\" (Độ tương đồng: %.2f)\n", i + 1, sc.exemplar().getNaturalQuery(), sc.score()));
            sb.append("  JSON Plan: ").append(sc.exemplar().getQueryPlanJson()).append("\n");
        }
        sb.append("Hãy tham khảo các cấu trúc mẫu trên để tự suy luận cấu trúc chính xác cho câu hỏi hiện tại.\n");
        return sb.toString();
    }

    private void ensureMemoryIndexLoaded() {
        if (memoryIndexLoaded.get()) {
            return;
        }
        synchronized (this) {
            if (!memoryIndexLoaded.get()) {
                refreshMemoryIndex();
            }
        }
    }

    private void indexSingleEntry(ChatbotExemplar ex) {
        if (ex == null || !Boolean.TRUE.equals(ex.getIsActive())) {
            return;
        }
        if (Boolean.TRUE.equals(ex.getIsVerified())) {
            String k1 = normalizeQueryKey(ex.getNaturalQuery());
            if (!k1.isEmpty()) {
                exactByNormalizedQuery.put(k1, ex);
            }
            if (ex.getNormalizedPattern() != null && !ex.getNormalizedPattern().isBlank()) {
                String k2 = normalizeQueryKey(ex.getNormalizedPattern());
                if (!k2.isEmpty()) {
                    exactByNormalizedQuery.put(k2, ex);
                }
            }
        }
        if (ex.getEmbeddingVector() != null && ex.getEmbeddingVector().length > 0) {
            ramVectorEntries.add(ex);
        }
    }

    private float[] embedWithCache(EmbeddingClient client, String text) {
        if (queryEmbeddingCache != null) {
            return queryEmbeddingCache.getOrCompute(client.getProviderName(), text, () -> client.embedQuery(text));
        }
        return client.embedQuery(text);
    }

    private void seedInitialKnowledge() {
        List<SeedDto> seeds = List.of(
                new SeedDto(
                        "cho tôi xin lịch làm việc từ ngày 01/11 đến ngày 08/11/2026",
                        "SCHEDULE",
                        "QUERY_SCHEDULE_RANGE",
                        "{\"seedType\":\"SELF\",\"seedName\":null,\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"ASSIGNED_SHIFT\",\"queryOp\":\"ASK\",\"claimedValue\":null,\"timeWindow\":{\"scope\":\"RANGE\",\"date\":\"2026-11-01\",\"startDate\":\"2026-11-01\",\"endDate\":\"2026-11-08\"},\"topLimit\":1}]}"
                ),
                new SeedDto(
                        "cho tôi xin thông tin của trụ sở chính",
                        "AUTH",
                        "QUERY_BRANCH_INFO",
                        "{\"seedType\":\"NAMED_BRANCH\",\"seedName\":\"Trụ sở chính\",\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"BRANCH_NAME\",\"queryOp\":\"ASK\",\"claimedValue\":null,\"timeWindow\":null,\"topLimit\":1}]}"
                ),
                new SeedDto(
                        "thông tin các phòng ban trong này",
                        "AUTH",
                        "QUERY_BRANCH_DEPARTMENTS",
                        "{\"seedType\":\"CONTEXT_BRANCH\",\"seedName\":null,\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[{\"fromType\":\"BRANCH\",\"operator\":\"IN\",\"relation\":\"DEPARTMENTS\",\"toType\":\"DEPARTMENT\"}],\"conditionTree\":null,\"projections\":[{\"attribute\":\"DEPARTMENT_NAME\",\"queryOp\":\"LIST\",\"claimedValue\":null,\"timeWindow\":null,\"topLimit\":10}]}"
                ),
                new SeedDto(
                        "hôm nay tôi có đi muộn không",
                        "ATTENDANCE",
                        "QUERY_TODAY_CHECKIN_STATUS",
                        "{\"seedType\":\"SELF\",\"seedName\":null,\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"CHECKIN_STATUS\",\"queryOp\":\"ASK\",\"claimedValue\":null,\"timeWindow\":{\"scope\":\"TODAY\"},\"topLimit\":1}]}"
                ),
                new SeedDto(
                        "phòng ban ??",
                        "AUTH",
                        "QUERY_DEPARTMENTS_SHORT",
                        "{\"seedType\":\"CONTEXT_BRANCH\",\"seedName\":null,\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[{\"fromType\":\"BRANCH\",\"operator\":\"IN\",\"relation\":\"DEPARTMENTS\",\"toType\":\"DEPARTMENT\"}],\"conditionTree\":null,\"projections\":[{\"attribute\":\"DEPARTMENT_NAME\",\"queryOp\":\"LIST\",\"claimedValue\":null,\"timeWindow\":null,\"topLimit\":10}]}"
                )
        );

        EmbeddingClient client = embeddingClientFactory.getClient();
        if (client == null || !client.isAvailable()) {
            return;
        }

        for (SeedDto s : seeds) {
            try {
                float[] v = client.embedQuery(s.query);
                if (v != null && v.length > 0) {
                    exemplarRepository.save(ChatbotExemplar.builder()
                            .naturalQuery(s.query)
                            .normalizedPattern(s.query)
                            .domain(s.domain)
                            .intentLabel(s.intent)
                            .queryPlanJson(s.planJson)
                            .embeddingProvider(client.getProviderName())
                            .embeddingDimension(client.getDimension())
                            .embeddingVector(v)
                            .usageCount(1)
                            .positiveFeedback(1)
                            .isVerified(true)
                            .isActive(true)
                            .build());
                }
            } catch (Exception e) {
                log.warn("[DYNAMIC_EXEMPLAR] Không thể embed seed: {}", s.query);
            }
        }
        log.info("[DYNAMIC_EXEMPLAR] Đã khởi tạo thành công kho hạt giống ban đầu với {} giải pháp mẫu.", seeds.size());
    }

    private record SeedDto(String query, String domain, String intent, String planJson) {}

    private static double computeCosineSimilarity(float[] v1, float[] v2) {
        if (v1 == null || v2 == null || v1.length == 0 || v1.length != v2.length) {
            return 0.0;
        }
        double dotProduct = 0.0;
        double norm1 = 0.0;
        double norm2 = 0.0;
        for (int i = 0; i < v1.length; i++) {
            dotProduct += v1[i] * v2[i];
            norm1 += v1[i] * v1[i];
            norm2 += v2[i] * v2[i];
        }
        if (norm1 <= 0.0 || norm2 <= 0.0) {
            return 0.0;
        }
        return dotProduct / (Math.sqrt(norm1) * Math.sqrt(norm2));
    }
}
