package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PolicyEmbeddingService {

    public static final double HYBRID_COSINE_WEIGHT = 0.80;
    public static final double HYBRID_LEXICAL_WEIGHT = 0.20;

    private static final Pattern NON_TOKEN_PATTERN = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    /**
     * Danh sách hư từ (stop-words) tiếng Việt phổ thông (giữ nguyên dấu để tránh trùng từ có nghĩa như "làm"/"lắm", "bản"/"bạn", "độ"/"đó"),
     * kèm một số hư từ không dấu không gây mơ hồ; hoàn toàn tổng quát, không hardcode từ khóa nghiệp vụ cụ thể.
     */
    private static final Set<String> VIETNAMESE_STOP_WORDS = Set.of(
            "là", "của", "và", "có", "không", "được", "các", "những", "này", "đó", "kia",
            "nào", "thì", "mà", "với", "cho", "từ", "về", "trong", "ngoài", "trên", "dưới",
            "khi", "nếu", "như", "thế", "sao", "gì", "ai", "đâu", "bao", "nhiêu", "mấy",
            "tôi", "mình", "bạn", "em", "anh", "chị", "họ", "ta", "chúng",
            "cũng", "đã", "đang", "sẽ", "vẫn", "rồi", "lại", "rất", "lắm", "hơn", "nhất",
            "một", "hay", "hoặc", "nhưng", "vì", "do", "bởi", "để", "bị", "theo", "tại",
            "vào", "ra", "lên", "xuống", "hãy", "vui", "lòng", "xin", "hỏi", "biết", "xem",
            "nhé", "nha", "ơi", "vậy", "nên", "phải", "cần", "muốn", "việc", "cách", "thể",
            // Hư từ không dấu phổ biến (không trùng từ có nghĩa)
            "khong", "duoc", "nhung", "cua", "nhu", "nao", "nhieu", "cung", "dang", "hoac", "viec"
    );

    private final PolicyRepository policyRepository;
    private final PolicyKnowledgeChunkRepository chunkRepository;
    private final PolicyChunkingService chunkingService;
    private final EmbeddingClientFactory clientFactory;

    // [PERF] Cache vector câu hỏi + RAM vector index quy chế + invalidation cache trả lời quy chế công khai
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.chatbot.engine.cache.QueryEmbeddingCache queryEmbeddingCache;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.chatbot.engine.cache.PolicyVectorMemoryCache policyVectorMemoryCache;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.chatbot.engine.cache.PublicPolicyAnswerCache publicPolicyAnswerCache;

    @Getter
    @Builder
    public static class ScoredChunk {
        private Long chunkId;
        private Long policyId;
        private String sectionCode;
        private String title;
        private String content;
        private double score;
    }

    /**
     * Parse and index a policy into vector knowledge chunks.
     * Uses SHA-256 hash caching to prevent redundant API calls, and automatically
     * deactivates stale chunks when a policy document is edited or removed.
     */
    @Transactional
    public int indexPolicy(Policy policy) {
        if (policy == null || policy.getContent() == null || policy.getContent().isBlank()) {
            return 0;
        }

        EmbeddingClient client = clientFactory.getClient();
        String provider = client.getProviderName();
        int dimension = client.getDimension();

        List<PolicyChunkingService.RawChunk> rawChunks =
                chunkingService.splitIntoChunks(policy.getTitle(), policy.getContent(), provider, "default");

        if (rawChunks.isEmpty()) {
            return 0;
        }

        List<PolicyKnowledgeChunk> toSave = new ArrayList<>();
        List<PolicyChunkingService.RawChunk> needEmbedding = new ArrayList<>();
        Set<String> activeHashes = rawChunks.stream()
                .map(PolicyChunkingService.RawChunk::getContentHash)
                .collect(Collectors.toSet());

        // Deactivate stale chunks for this policy that no longer match the new content
        List<PolicyKnowledgeChunk> existingAll = chunkRepository.findByPolicyId(policy.getId());
        for (PolicyKnowledgeChunk existingChunk : existingAll) {
            if (!activeHashes.contains(existingChunk.getContentHash()) && Boolean.TRUE.equals(existingChunk.getIsActive())) {
                existingChunk.setIsActive(false);
                toSave.add(existingChunk);
            }
        }

        boolean isFuture = policy.getEffectiveFrom() != null && policy.getEffectiveFrom().isAfter(LocalDate.now());
        String lifecycleStage = isFuture ? "STAGING" : "ACTIVE";
        String clusterNamespace = policy.getCategory() != null ? policy.getCategory().trim().toUpperCase() : "CHẤM CÔNG";

        if (!isFuture) {
            // Granular Node Patching: Vô hiệu hóa có chọn lọc các chunk cũ của các policy khác cùng category bị xung đột
            deactivateConflictingOlderChunks(policy, rawChunks, toSave);
        } else {
            log.info("Policy id={} có ngày hiệu lực tương lai ({}), các chunk sẽ được lưu ở phân lô STAGING và không ghi đè chunk hiện tại",
                    policy.getId(), policy.getEffectiveFrom());
        }

        for (PolicyChunkingService.RawChunk raw : rawChunks) {
            Optional<PolicyKnowledgeChunk> existing =
                    chunkRepository.findFirstByPolicyIdAndContentHash(policy.getId(), raw.getContentHash());

            if (existing.isPresent()) {
                // Cache Hit: reuse existing chunk and vector
                PolicyKnowledgeChunk chunk = existing.get();
                chunk.setTitle(raw.getTitle());
                chunk.setSectionCode(raw.getSectionCode());
                chunk.setLifecycleStage(lifecycleStage);
                chunk.setClusterNamespace(clusterNamespace);
                boolean superseded = isChunkSupersededByNewerPolicy(policy, raw.getEnrichedContent(), raw.getTitle(), raw.getSectionCode());
                chunk.setIsActive(!isFuture && !superseded);
                toSave.add(chunk);
            } else {
                needEmbedding.add(raw);
            }
        }

        if (!needEmbedding.isEmpty()) {
            List<String> textsToEmbed = needEmbedding.stream()
                    .map(PolicyChunkingService.RawChunk::getEnrichedContent)
                    .toList();

            log.info("Generating embeddings for policy [{}] - {} new chunks via provider {}",
                    policy.getTitle(), needEmbedding.size(), provider);

            List<float[]> vectors = client.embedBatch(textsToEmbed);

            for (int i = 0; i < needEmbedding.size(); i++) {
                PolicyChunkingService.RawChunk raw = needEmbedding.get(i);
                float[] vector = (i < vectors.size()) ? vectors.get(i) : new float[dimension];

                PolicyKnowledgeChunk chunk = PolicyKnowledgeChunk.builder()
                        .policy(policy)
                        .sectionCode(raw.getSectionCode())
                        .title(raw.getTitle())
                        .chunkContent(raw.getEnrichedContent())
                        .contentHash(raw.getContentHash())
                        .embeddingProvider(provider)
                        .embeddingDimension(dimension)
                        .embeddingVector(vector)
                        .tokenEstimate(raw.getTokenEstimate())
                        .lifecycleStage(lifecycleStage)
                        .clusterNamespace(clusterNamespace)
                        .isActive(!isFuture && !isChunkSupersededByNewerPolicy(policy, raw.getEnrichedContent(), raw.getTitle(), raw.getSectionCode()))
                        .build();

                toSave.add(chunk);
            }
        }

        chunkRepository.saveAll(toSave);
        // [CACHE_INVALIDATION] Xóa RAM vector cache & cache câu trả lời quy chế PUBLIC khi quy chế vừa được index mới
        if (policyVectorMemoryCache != null) {
            policyVectorMemoryCache.invalidate();
        }
        if (publicPolicyAnswerCache != null) {
            publicPolicyAnswerCache.invalidateAll();
        }
        log.info("Indexed {} chunks for policy id={} ({})", toSave.size(), policy.getId(), policy.getTitle());
        return toSave.size();
    }

    /**
     * Re-index all active policies in the database.
     */
    @Transactional
    public int reindexAllPolicies() {
        List<Policy> policies = new ArrayList<>(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc());
        Collections.reverse(policies); // Index theo thứ tự thời gian cũ trước, mới sau để bản mới nhất vá (patch) đè lên bản cũ
        int totalChunks = 0;
        for (Policy p : policies) {
            totalChunks += indexPolicy(p);
        }
        log.info("Completed reindexing {} policies, total {} chunks.", policies.size(), totalChunks);
        return totalChunks;
    }

    /**
     * Search for Top-K most relevant chunks using Cosine Similarity in-memory.
     * Enforces Document-Level Security (RBAC): Only searches chunks belonging to authorizedPolicyIds.
     */
    @Transactional(readOnly = true)
    public List<ScoredChunk> searchRelevantChunks(
            String query,
            Collection<Long> authorizedPolicyIds,
            int topK,
            double minThreshold) {

        if (query == null || query.isBlank() || authorizedPolicyIds == null || authorizedPolicyIds.isEmpty() || topK <= 0) {
            return Collections.emptyList();
        }

        EmbeddingClient client = clientFactory.getClient();
        // [PERF] Dùng QueryEmbeddingCache để tránh gọi Embedding API lặp lại cho cùng câu hỏi
        float[] queryVector = (queryEmbeddingCache != null)
                ? queryEmbeddingCache.getOrCompute(client.getProviderName(), query, () -> client.embedQuery(query))
                : client.embedQuery(query);

        // [PERF] Ưu tiên tìm Hybrid Score (Cosine + Lexical Overlap) ngay trong RAM (< 2ms), chỉ đọc MySQL khi RAM cache chưa nạp
        if (policyVectorMemoryCache != null && policyVectorMemoryCache.isPopulated()) {
            return policyVectorMemoryCache.searchInMemory(query, queryVector, authorizedPolicyIds, topK, minThreshold);
        }

        List<PolicyKnowledgeChunk> candidateChunks =
                chunkRepository.findByPolicyIdInAndIsActiveTrueAndLifecycleStage(authorizedPolicyIds, "ACTIVE");
        if (candidateChunks.isEmpty()) {
            candidateChunks = chunkRepository.findByPolicyIdInAndIsActiveTrue(authorizedPolicyIds);
        }

        if (candidateChunks.isEmpty()) {
            return Collections.emptyList();
        }

        List<ScoredChunk> scoredList = new ArrayList<>();
        for (PolicyKnowledgeChunk chunk : candidateChunks) {
            double cosineScore = computeCosineSimilarity(queryVector, chunk.getEmbeddingVector());
            double score = computeHybridScore(query, cosineScore, chunk.getTitle(), chunk.getChunkContent());
            if (score >= minThreshold) {
                scoredList.add(ScoredChunk.builder()
                        .chunkId(chunk.getId())
                        .policyId(chunk.getPolicy().getId())
                        .sectionCode(chunk.getSectionCode())
                        .title(chunk.getTitle())
                        .content(chunk.getChunkContent())
                        .score(score)
                        .build());
            }
        }

        scoredList.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));

        if (scoredList.size() > topK) {
            return scoredList.subList(0, topK);
        }
        return scoredList;
    }

    /**
     * Cosine similarity between two float vectors.
     */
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

    /**
     * Hybrid Score tổng quát kết hợp Cosine Similarity (80%) và Lexical Overlap (20%).
     * Nếu không truyền query text (tìm thuần theo vector), giữ nguyên điểm cosine để tương thích ngược.
     */
    public static double computeHybridScore(String query, double cosineSimilarity, String chunkTitle, String chunkContent) {
        if (query == null || query.isBlank()) {
            return cosineSimilarity;
        }
        double lexicalOverlap = computeLexicalOverlap(query, chunkTitle, chunkContent);
        return HYBRID_COSINE_WEIGHT * cosineSimilarity + HYBRID_LEXICAL_WEIGHT * lexicalOverlap;
    }

    /**
     * Tính tỉ lệ token có nghĩa trùng giữa câu hỏi và tiêu đề/nội dung chunk (trong đoạn [0.0, 1.0]),
     * bỏ qua stop-word tiếng Việt phổ thông và chuẩn hóa dấu để hỗ trợ cả truy vấn không dấu.
     */
    public static double computeLexicalOverlap(String query, String chunkTitle, String chunkContent) {
        Set<String> queryTokens = extractMeaningfulTokens(query);
        if (queryTokens.isEmpty()) {
            return 0.0;
        }
        String combinedChunk = ((chunkTitle != null ? chunkTitle : "") + " " + (chunkContent != null ? chunkContent : "")).trim();
        Set<String> chunkTokens = extractMeaningfulTokens(combinedChunk);
        if (chunkTokens.isEmpty()) {
            return 0.0;
        }
        int matched = 0;
        for (String token : queryTokens) {
            if (chunkTokens.contains(token)) {
                matched++;
            }
        }
        return (double) matched / queryTokens.size();
    }

    static Set<String> extractMeaningfulTokens(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptySet();
        }
        String[] rawTokens = NON_TOKEN_PATTERN.split(text.toLowerCase(Locale.ROOT));
        Set<String> tokens = new LinkedHashSet<>();
        for (String raw : rawTokens) {
            if (raw.isEmpty()) {
                continue;
            }
            if (raw.length() < 2 && !Character.isDigit(raw.charAt(0))) {
                continue;
            }
            if (VIETNAMESE_STOP_WORDS.contains(raw)) {
                continue;
            }
            String folded = foldDiacritics(raw);
            if (!folded.isEmpty()) {
                tokens.add(folded);
            }
        }
        return tokens;
    }

    private static String foldDiacritics(String input) {
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        return DIACRITICS_PATTERN.matcher(normalized)
                .replaceAll("")
                .replace('đ', 'd')
                .replace('Đ', 'd');
    }

    /**
     * Granular Node Patching: Tự động phát hiện và vô hiệu hóa các chunk/node cũ của các policy khác
     * cùng danh mục (Category) khi có policy mới cập nhật nội dung tương đương (ví dụ quy định đi muộn/OT),
     * nhưng vẫn bảo toàn nguyên vẹn các node điều khoản khác không bị ảnh hưởng.
     */
    private boolean isChunkSupersededByNewerPolicy(Policy policy, String enrichedContent, String title, String sectionCode) {
        if (policy.getCategory() == null || policy.getCategory().isBlank()) {
            return false;
        }
        String content = enrichedContent.toLowerCase();
        boolean isLateRule = content.contains("muộn") && (content.contains("phạt") || content.contains("khấu trừ") || content.contains("tối đa") || content.contains("ân hạn"));
        boolean isOtRule = content.contains("làm thêm") || content.contains("overtime") || content.contains("tăng ca");

        if (!isLateRule && !isOtRule) {
            return false;
        }

        List<PolicyKnowledgeChunk> allActive = chunkRepository.findByIsActiveTrue();
        return allActive.stream().anyMatch(otherChunk -> {
            if (otherChunk.getPolicy() == null || otherChunk.getPolicy().getId().equals(policy.getId())) {
                return false;
            }
            if (!policy.getCategory().equalsIgnoreCase(otherChunk.getPolicy().getCategory())) {
                return false;
            }
            boolean isOtherNewer = otherChunk.getPolicy().getUpdatedAt() != null && policy.getUpdatedAt() != null
                    ? otherChunk.getPolicy().getUpdatedAt().after(policy.getUpdatedAt())
                    : otherChunk.getPolicy().getId() > policy.getId();
            if (!isOtherNewer || !Boolean.TRUE.equals(otherChunk.getIsActive())) {
                return false;
            }
            String otherTitle = (otherChunk.getTitle() != null ? otherChunk.getTitle() : "").toLowerCase();
            String otherContent = otherChunk.getChunkContent().toLowerCase();
            boolean otherIsLate = otherTitle.contains("muộn") || otherTitle.contains("ân hạn")
                    || (otherContent.contains("muộn") && (otherContent.contains("phạt") || otherContent.contains("khấu trừ") || otherContent.contains("ân hạn") || otherContent.contains("tối đa")));
            boolean otherIsOt = otherTitle.contains("làm thêm") || otherTitle.contains("overtime")
                    || otherTitle.contains("tăng ca") || otherTitle.contains("ot")
                    || (otherContent.contains("làm thêm giờ") || otherContent.contains("tăng ca") || otherContent.contains("hệ số 1.5") || otherContent.contains("hệ số 2.0"));

            return (isLateRule && otherIsLate) || (isOtRule && otherIsOt);
        });
    }

    private void deactivateConflictingOlderChunks(Policy currentPolicy, List<PolicyChunkingService.RawChunk> newChunks, List<PolicyKnowledgeChunk> toSave) {
        if (currentPolicy.getCategory() == null || currentPolicy.getCategory().isBlank()) {
            return;
        }
        List<PolicyKnowledgeChunk> allActive = chunkRepository.findByIsActiveTrue();
        for (PolicyChunkingService.RawChunk newChunk : newChunks) {
            String newContent = newChunk.getEnrichedContent().toLowerCase();
            boolean isLateRule = newContent.contains("muộn") && (newContent.contains("phạt") || newContent.contains("khấu trừ") || newContent.contains("tối đa") || newContent.contains("ân hạn"));
            boolean isOtRule = newContent.contains("làm thêm") || newContent.contains("overtime") || newContent.contains("tăng ca");

            for (PolicyKnowledgeChunk oldChunk : allActive) {
                if (oldChunk.getPolicy() != null && !oldChunk.getPolicy().getId().equals(currentPolicy.getId())) {
                    // Chỉ cho phép Policy MỚI HƠN ghi đè Policy CŨ HƠN (dựa trên updatedAt hoặc ID)
                    boolean isCurrentNewer = currentPolicy.getUpdatedAt() != null && oldChunk.getPolicy().getUpdatedAt() != null
                            ? currentPolicy.getUpdatedAt().after(oldChunk.getPolicy().getUpdatedAt())
                            : currentPolicy.getId() > oldChunk.getPolicy().getId();
                    if (!isCurrentNewer) {
                        continue;
                    }

                    if (currentPolicy.getCategory().equalsIgnoreCase(oldChunk.getPolicy().getCategory())) {
                        String oldTitle = (oldChunk.getTitle() != null ? oldChunk.getTitle() : "").toLowerCase();
                        String oldContent = oldChunk.getChunkContent().toLowerCase();

                        // Kiểm tra chính xác chuyên đề Đi muộn / Ân hạn / Khấu trừ chế tài theo nội dung ngữ nghĩa thực tế
                        boolean oldIsLateSpecific = oldTitle.contains("muộn") || oldTitle.contains("ân hạn")
                                || (oldContent.contains("muộn") && (oldContent.contains("phạt") || oldContent.contains("khấu trừ") || oldContent.contains("ân hạn") || oldContent.contains("tối đa")));

                        // Kiểm tra chính xác chuyên đề Làm thêm giờ (OT) theo nội dung ngữ nghĩa thực tế
                        boolean oldIsOtSpecific = oldTitle.contains("làm thêm") || oldTitle.contains("overtime")
                                || oldTitle.contains("tăng ca") || oldTitle.contains("ot")
                                || (oldContent.contains("làm thêm giờ") || oldContent.contains("tăng ca") || oldContent.contains("hệ số 1.5") || oldContent.contains("hệ số 2.0"));

                        if (isLateRule && oldIsLateSpecific) {
                            log.info("Granular Node Patching: Vô hiệu hóa chunk cũ [ID: {} - {}] của Policy [{}] do đã được thay thế bởi Policy [{}]",
                                    oldChunk.getId(), oldChunk.getTitle(), oldChunk.getPolicy().getTitle(), currentPolicy.getTitle());
                            oldChunk.setIsActive(false);
                            oldChunk.setLifecycleStage("ARCHIVED");
                            toSave.add(oldChunk);
                        } else if (isOtRule && oldIsOtSpecific) {
                            log.info("Granular Node Patching: Vô hiệu hóa chunk OT cũ [ID: {} - {}] của Policy [{}] do đã được thay thế bởi Policy [{}]",
                                    oldChunk.getId(), oldChunk.getTitle(), oldChunk.getPolicy().getTitle(), currentPolicy.getTitle());
                            oldChunk.setIsActive(false);
                            oldChunk.setLifecycleStage("ARCHIVED");
                            toSave.add(oldChunk);
                        }
                    }
                }
            }
        }
    }

    @Transactional
    public int promotePolicyToActive(Policy policy) {
        if (policy == null || policy.getId() == null) return 0;
        List<PolicyKnowledgeChunk> chunks = chunkRepository.findByPolicyId(policy.getId());
        if (chunks.isEmpty()) {
            return indexPolicy(policy);
        }
        String clusterNamespace = policy.getCategory() != null ? policy.getCategory().trim().toUpperCase() : "CHẤM CÔNG";
        List<PolicyKnowledgeChunk> toSave = new ArrayList<>();
        EmbeddingClient client = clientFactory.getClient();
        String provider = client != null ? client.getProviderName() : "default";
        List<PolicyChunkingService.RawChunk> rawChunks =
                chunkingService.splitIntoChunks(policy.getTitle(), policy.getContent(), provider, "default");

        for (PolicyKnowledgeChunk c : chunks) {
            c.setLifecycleStage("ACTIVE");
            c.setClusterNamespace(clusterNamespace);
            boolean superseded = isChunkSupersededByNewerPolicy(policy, c.getChunkContent(), c.getTitle(), c.getSectionCode());
            c.setIsActive(!superseded);
            toSave.add(c);
        }

        deactivateConflictingOlderChunks(policy, rawChunks, toSave);
        chunkRepository.saveAll(toSave);
        log.info("Promoted {} chunks of policy id={} ({}) from STAGING to ACTIVE", toSave.size(), policy.getId(), policy.getTitle());
        return toSave.size();
    }
}
