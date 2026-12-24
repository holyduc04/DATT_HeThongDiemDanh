package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyDocumentType;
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

    // [PERF] Cache vector câu hỏi + RAM vector index quy chế
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.chatbot.engine.cache.QueryEmbeddingCache queryEmbeddingCache;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.chatbot.engine.cache.PolicyVectorMemoryCache policyVectorMemoryCache;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.chatbot.engine.graph.OrganizationGraphService organizationGraphService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.chatbot.service.client.ChatModelClientFactory chatModelClientFactory;

    private static final int REGEX_UNICODE_FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS;
    private static final Pattern SENTENCE_SPLIT_PATTERN = Pattern.compile("(?:(?<=[.!?])\\s+|\\r?\\n|;\\s*)");
    private static final Pattern UNIT_MINUTES_PATTERN = Pattern.compile("\\b\\d+\\s*phút\\b", REGEX_UNICODE_FLAGS);
    private static final Pattern UNIT_HOURS_PATTERN = Pattern.compile("\\b\\d+(?:[.,]\\d+)?\\s*(?:giờ|tiếng)\\b", REGEX_UNICODE_FLAGS);
    private static final Pattern UNIT_DAYS_PATTERN = Pattern.compile("\\b\\d+\\s*ngày\\s*(?:phép|nghỉ|làm\\s*việc|/\\s*năm|/\\s*tháng|/\\s*tuần)\\b", REGEX_UNICODE_FLAGS);
    private static final Pattern UNIT_CURRENCY_PATTERN = Pattern.compile("\\b\\d+(?:[.,]\\d+)*\\s*(?:vnđ|vnd|đồng|nghìn\\s*đồng|nghìn|triệu\\s*đồng|triệu)\\b", REGEX_UNICODE_FLAGS);
    private static final Pattern UNIT_MULTIPLIER_PATTERN = Pattern.compile("(?:hệ\\s*số|tỷ\\s*lệ|mức\\s*hưởng)\\s*\\d+(?:[.,]\\d+)?|\\b\\d+(?:[.,]\\d+)?\\s*(?:%|lần\\s*đơn\\s*giá)", REGEX_UNICODE_FLAGS);

    @Getter
    @Builder
    public static class SupersededClauseRef {
        private Long chunkId;
        private Long policyId;
        private String sectionCode;
        private String title;
        private String cleanContent;
    }

    @Getter
    @Builder
    @lombok.AllArgsConstructor
    @lombok.NoArgsConstructor
    public static class ScoredChunk {
        private Long chunkId;
        private Long policyId;
        private String sectionCode;
        private String title;
        private String content;
        private double score;
        @Builder.Default
        private List<SupersededClauseRef> supersedesHistory = Collections.emptyList();

        public ScoredChunk(Long chunkId, Long policyId, String sectionCode, String title, String content, double score) {
            this(chunkId, policyId, sectionCode, title, content, score, Collections.emptyList());
        }
    }

    private static final java.time.format.DateTimeFormatter TAG_DATE_FMT =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");

    static String buildDocumentTag(Policy policy) {
        String category = (policy != null && policy.getCategory() != null && !policy.getCategory().isBlank())
                ? policy.getCategory().trim()
                : "CHUNG";
        PolicyDocumentType docType = (policy != null && policy.getDocumentType() != null)
                ? policy.getDocumentType()
                : PolicyDocumentType.POLICY;
        if (docType == PolicyDocumentType.ANNOUNCEMENT) {
            String from = (policy != null && policy.getEffectiveFrom() != null)
                    ? policy.getEffectiveFrom().format(TAG_DATE_FMT)
                    : "—";
            String to = (policy != null && policy.getEffectiveTo() != null)
                    ? policy.getEffectiveTo().format(TAG_DATE_FMT)
                    : "không giới hạn";
            return "[THÔNG BÁO | " + category + " | Hiệu lực: " + from + " - " + to + "]";
        }
        return "[QUY CHẾ | " + category + "]";
    }

    private static String applyDocumentTag(String tag, String content) {
        if (content == null || content.isBlank()) {
            return tag;
        }
        if (content.startsWith(tag)) {
            return content;
        }
        return tag + "\n" + content;
    }

    /**
     * Parse and index a policy into vector knowledge chunks.
     * Uses SHA-256 hash caching to prevent redundant API calls, and automatically
     * links & deactivates superseded clauses of older policies in the same category.
     */
    @Transactional
    public int indexPolicy(Policy policy) {
        return indexPolicyWithClient(policy, null);
    }

    private int indexPolicyWithClient(Policy policy, EmbeddingClient pinnedClient) {
        if (policy == null || policy.getContent() == null || policy.getContent().isBlank()) {
            return 0;
        }

        if (Boolean.FALSE.equals(policy.getIsActive())) {
            List<PolicyKnowledgeChunk> existingAll = chunkRepository.findByPolicyId(policy.getId());
            List<PolicyKnowledgeChunk> toDeactivate = new ArrayList<>();
            for (PolicyKnowledgeChunk c : existingAll) {
                if (Boolean.TRUE.equals(c.getIsActive())) {
                    c.setIsActive(false);
                    c.setLifecycleStage("ARCHIVED");
                    toDeactivate.add(c);
                }
            }
            if (!toDeactivate.isEmpty()) {
                chunkRepository.saveAll(toDeactivate);
            }
            invalidateCaches();
            return 0;
        }

        EmbeddingClient client = pinnedClient != null ? pinnedClient : clientFactory.getClient();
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

        // Deactivate stale chunks or chunks from a different embedding provider/dimension
        List<PolicyKnowledgeChunk> existingAll = chunkRepository.findByPolicyId(policy.getId());
        for (PolicyKnowledgeChunk existingChunk : existingAll) {
            boolean matchesProviderAndDim = provider.equals(existingChunk.getEmbeddingProvider())
                    && Integer.valueOf(dimension).equals(existingChunk.getEmbeddingDimension())
                    && existingChunk.getEmbeddingVector() != null
                    && existingChunk.getEmbeddingVector().length == dimension;
            if ((!activeHashes.contains(existingChunk.getContentHash()) || !matchesProviderAndDim)
                    && Boolean.TRUE.equals(existingChunk.getIsActive())) {
                existingChunk.setIsActive(false);
                toSave.add(existingChunk);
            }
        }

        boolean isFuture = policy.getEffectiveFrom() != null && policy.getEffectiveFrom().isAfter(LocalDate.now());
        String lifecycleStage = isFuture ? "STAGING" : "ACTIVE";
        String clusterNamespace = policy.getCategory() != null ? policy.getCategory().trim().toUpperCase() : "CHẤM CÔNG";
        String documentTag = buildDocumentTag(policy);

        List<PolicyKnowledgeChunk> currentPolicyChunks = new ArrayList<>();

        for (PolicyChunkingService.RawChunk raw : rawChunks) {
            Optional<PolicyKnowledgeChunk> existing =
                    chunkRepository.findFirstByPolicyIdAndContentHash(policy.getId(), raw.getContentHash())
                            .filter(c -> provider.equals(c.getEmbeddingProvider())
                                    && Integer.valueOf(dimension).equals(c.getEmbeddingDimension())
                                    && c.getEmbeddingVector() != null
                                    && c.getEmbeddingVector().length == dimension);

            if (existing.isPresent()) {
                PolicyKnowledgeChunk chunk = existing.get();
                chunk.setTitle(raw.getTitle());
                chunk.setSectionCode(raw.getSectionCode());
                String taggedContent = applyDocumentTag(documentTag, raw.getEnrichedContent());
                chunk.setChunkContent(taggedContent);
                chunk.setLifecycleStage(lifecycleStage);
                chunk.setClusterNamespace(clusterNamespace);
                chunk.setIsActive(!isFuture);
                chunk.setSupersededByChunkId(null);
                toSave.add(chunk);
                currentPolicyChunks.add(chunk);
            } else {
                needEmbedding.add(raw);
            }
        }

        if (!needEmbedding.isEmpty()) {
            List<String> textsToEmbed = needEmbedding.stream()
                    .map(raw -> applyDocumentTag(documentTag, raw.getEnrichedContent()))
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
                        .chunkContent(applyDocumentTag(documentTag, raw.getEnrichedContent()))
                        .contentHash(raw.getContentHash())
                        .embeddingProvider(provider)
                        .embeddingDimension(dimension)
                        .embeddingVector(vector)
                        .tokenEstimate(raw.getTokenEstimate())
                        .lifecycleStage(lifecycleStage)
                        .clusterNamespace(clusterNamespace)
                        .isActive(!isFuture)
                        .supersededByChunkId(null)
                        .build();

                toSave.add(chunk);
                currentPolicyChunks.add(chunk);
            }
        }

        List<PolicyKnowledgeChunk> saved = chunkRepository.saveAll(toSave);
        if (saved != null && !saved.isEmpty()) {
            currentPolicyChunks = saved.stream()
                    .filter(c -> c != null && activeHashes.contains(c.getContentHash()))
                    .toList();
        }

        if (!isFuture && !currentPolicyChunks.isEmpty()) {
            List<PolicyKnowledgeChunk> reconciled = reconcileCategoryClauses(policy, currentPolicyChunks, client);
            if (!reconciled.isEmpty()) {
                chunkRepository.saveAll(reconciled);
            }
        } else if (isFuture) {
            log.info("Policy id={} có ngày hiệu lực tương lai ({}), các chunk được lưu ở STAGING và chưa ghi đè chunk hiện tại",
                    policy.getId(), policy.getEffectiveFrom());
        }

        invalidateCaches();
        log.info("Indexed {} chunks for policy id={} ({})", toSave.size(), policy.getId(), policy.getTitle());
        return toSave.size();
    }

    private void invalidateCaches() {
        if (policyVectorMemoryCache != null) {
            policyVectorMemoryCache.invalidate();
        }
        if (organizationGraphService != null) {
            organizationGraphService.invalidate();
        }
    }

    /**
     * Re-index all active policies in the database in chronological order of effective date
     * so newer policies dynamically patch and link to older policies in the same category.
     */
    @Transactional
    public int reindexAllPolicies() {
        List<Policy> policies = new ArrayList<>(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc());
        policies.sort(Comparator
                .comparing(Policy::getEffectiveFrom, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(Policy::getId, Comparator.nullsFirst(Comparator.naturalOrder())));
        // Khóa cố định 1 EmbeddingClient cho toàn bộ lượt reindex để tránh lệch chiều vector (vd 384 vs 768)
        EmbeddingClient pinnedClient = clientFactory.getClient();
        log.info("Reindexing {} active policies with pinned provider={} (dim={})",
                policies.size(), pinnedClient.getProviderName(), pinnedClient.getDimension());
        int totalChunks = 0;
        for (Policy p : policies) {
            totalChunks += indexPolicyWithClient(p, pinnedClient);
        }
        log.info("Completed reindexing {} policies, total {} chunks.", policies.size(), totalChunks);
        return totalChunks;
    }

    /**
     * Đồng bộ tăng dần khi khởi động: bỏ qua reindex nếu mọi văn bản đang hoạt động đã có chunk khớp dimension hiện tại;
     * chỉ reindex khi có văn bản chưa được index hoặc có chunk lệch chiều vector.
     */
    @Transactional
    public int ensureActivePoliciesIndexed() {
        List<Policy> policies = new ArrayList<>(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc());
        if (policies.isEmpty()) {
            return 0;
        }
        EmbeddingClient pinnedClient = clientFactory.getClient();
        int expectedDim = pinnedClient.getDimension();

        List<PolicyKnowledgeChunk> existingChunks = chunkRepository.findAll().stream()
                .filter(c -> c != null && Boolean.TRUE.equals(c.getIsActive()))
                .toList();
        Map<Long, List<PolicyKnowledgeChunk>> chunksByPolicyId = existingChunks.stream()
                .filter(c -> c.getPolicy() != null && c.getPolicy().getId() != null)
                .collect(Collectors.groupingBy(c -> c.getPolicy().getId()));

        List<Policy> toIndex = new ArrayList<>();
        boolean anyDimMismatch = false;
        for (Policy p : policies) {
            List<PolicyKnowledgeChunk> pChunks = chunksByPolicyId.get(p.getId());
            if (pChunks == null || pChunks.isEmpty()) {
                toIndex.add(p);
                continue;
            }
            boolean mismatched = pChunks.stream().anyMatch(c ->
                    c.getEmbeddingVector() == null || c.getEmbeddingVector().length != expectedDim);
            if (mismatched) {
                anyDimMismatch = true;
                toIndex.add(p);
            }
        }

        if (toIndex.isEmpty()) {
            log.info("Policy embeddings already up-to-date ({} active policies, {} chunks, dim={}). Skipping full reindex.",
                    policies.size(), existingChunks.size(), expectedDim);
            return existingChunks.size();
        }

        if (anyDimMismatch) {
            log.info("Detected embedding dimension mismatch (expected dim={}). Running full reindex...", expectedDim);
            return reindexAllPolicies();
        }

        toIndex.sort(Comparator
                .comparing(Policy::getEffectiveFrom, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(Policy::getId, Comparator.nullsFirst(Comparator.naturalOrder())));
        log.info("Incremental embedding init: indexing {} missing active policies with provider={} (dim={})",
                toIndex.size(), pinnedClient.getProviderName(), expectedDim);
        int indexed = 0;
        for (Policy p : toIndex) {
            indexed += indexPolicyWithClient(p, pinnedClient);
        }
        return indexed;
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
        if (vectorA == null || vectorB == null || vectorA.length == 0 || vectorB.length == 0 || vectorA.length != vectorB.length) {
            return 0.0;
        }

        int length = vectorA.length;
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
     * Tách bỏ dòng tiêu đề văn bản cha `[Quy chế: <Tên văn bản>]` ở đầu `enrichedContent`,
     * chỉ giữ lại tiêu đề điều/mục và nội dung thân điều khoản thực tế để không bị nhiễm từ khóa của tên văn bản cha.
     */
    public static String extractCleanClauseText(String policyTitle, String sectionTitle, String chunkContent) {
        if (chunkContent == null || chunkContent.isBlank()) {
            return sectionTitle != null ? sectionTitle.trim() : "";
        }
        String text = chunkContent.trim();
        // Bỏ dòng 1 dạng "[Quy chế: ...]\n" nếu theo sau là dòng "[Tiêu đề điều khoản]"
        if (text.startsWith("[")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline > 0) {
                String rest = text.substring(firstNewline + 1).trim();
                if (rest.startsWith("[")) {
                    text = rest;
                }
            }
        }
        // Bỏ cặp ngoặc vuông bao quanh dòng tiêu đề điều khoản "[Điều 1...]"
        if (text.startsWith("[")) {
            int closeBracket = text.indexOf(']');
            if (closeBracket > 0) {
                String headerInside = text.substring(1, closeBracket).trim();
                if (policyTitle != null && !policyTitle.isBlank()) {
                    String suffix = " - " + policyTitle.trim();
                    if (headerInside.endsWith(suffix)) {
                        headerInside = headerInside.substring(0, headerInside.length() - suffix.length()).trim();
                    }
                }
                String afterBracket = text.substring(closeBracket + 1).trim();
                text = afterBracket.isEmpty() ? headerInside : (headerInside + "\n" + afterBracket);
            }
        }
        return text.trim();
    }

    /**
     * Phân rã thân điều khoản thuần thành danh sách các Mệnh đề quy định nguyên tử (Atomic Statements)
     * theo cấu trúc câu (`.`, `;`, xuống dòng), hoàn toàn độc lập với lĩnh vực quy chế.
     */
    public static List<String> decomposeIntoAtomicStatements(String cleanClauseText) {
        if (cleanClauseText == null || cleanClauseText.isBlank()) {
            return Collections.emptyList();
        }
        String strippedNumbering = cleanClauseText
                .replaceAll("(?m)^\\s*(?:(?:Điều|Dieu|Mục|Muc|Khoản|Khoan)\\s+[IVXLCDM\\d]+(?:\\.\\d+)*[.:]?|\\d+(?:\\.\\d+)*\\.)\\s*", "")
                .trim();
        String[] parts = SENTENCE_SPLIT_PATTERN.split(strippedNumbering);
        List<String> statements = new ArrayList<>();
        for (String p : parts) {
            if (p == null) continue;
            String clean = p.replaceAll("^[\\-*•+]+\\s*", "").trim();
            if (clean.length() >= 12) {
                statements.add(clean);
            }
        }
        if (statements.isEmpty() && !strippedNumbering.isBlank()) {
            statements.add(strippedNumbering);
        }
        return statements;
    }

    /**
     * Trích xuất tập các lớp đơn vị đo lường định lượng phổ quát trong tiếng Việt
     * (Thời lượng phút/giờ/ngày, Tiền tệ, Hệ số/Tỷ lệ %) để phân biệt chính xác các quy định định lượng khác chiều.
     */
    static Set<String> extractQuantitativeUnitClasses(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptySet();
        }
        Set<String> units = new LinkedHashSet<>();
        if (UNIT_MINUTES_PATTERN.matcher(text).find()) {
            units.add("MINUTES");
        }
        if (UNIT_HOURS_PATTERN.matcher(text).find()) {
            units.add("HOURS");
        }
        if (UNIT_DAYS_PATTERN.matcher(text).find()) {
            units.add("DAYS");
        }
        if (UNIT_CURRENCY_PATTERN.matcher(text).find()) {
            units.add("CURRENCY");
        }
        if (UNIT_MULTIPLIER_PATTERN.matcher(text).find()) {
            units.add("MULTIPLIER");
        }
        return units;
    }

    /**
     * Nhận diện điều khoản vỏ hành chính của văn bản (Mục đích & phạm vi áp dụng, Hiệu lực thi hành, Tổ chức thực hiện)
     * vốn không chứa quy tắc định lượng độc lập và sẽ tự động đóng khi 100% điều khoản nội dung của văn bản cũ đã bị thay thế.
     */
    static boolean isAdministrativeWrapperClause(String sectionTitle, String cleanClauseText) {
        if (!extractQuantitativeUnitClasses(cleanClauseText).isEmpty()) {
            return false;
        }
        String foldedTitle = foldDiacritics((sectionTitle != null ? sectionTitle : "").toLowerCase(Locale.ROOT));
        String foldedBody = foldDiacritics((cleanClauseText != null ? cleanClauseText : "").toLowerCase(Locale.ROOT));
        return foldedTitle.contains("muc dich")
                || foldedTitle.contains("pham vi ap dung")
                || foldedTitle.contains("hieu luc thi hanh")
                || foldedTitle.contains("to chuc thuc hien")
                || foldedTitle.contains("dieu khoan thi hanh")
                || (foldedBody.contains("hieu luc ke tu ngay") && foldedBody.length() < 350);
    }

    private record PreparedClause(
            PolicyKnowledgeChunk chunk,
            String cleanText,
            Set<String> clauseTokens,
            Set<String> unitClasses,
            List<String> statements,
            List<float[]> statementVectors,
            List<Set<String>> statementUnits
    ) {}

    /**
     * Đối chiếu Ngữ nghĩa Động & Nối con trỏ Kế thừa Điều khoản (Zero-Hardcode Dynamic Clause Reconciliation):
     * Tự động bóc tách từng mệnh đề nguyên tử của văn bản mới, tìm điều khoản tương ứng ở các văn bản cũ hơn
     * cùng danh mục để gán `supersededByChunkId = newChunk.getId()` và chuyển điều khoản cũ sang `ARCHIVED`.
     */
    private List<PolicyKnowledgeChunk> reconcileCategoryClauses(
            Policy currentPolicy,
            List<PolicyKnowledgeChunk> currentPolicyChunks,
            EmbeddingClient client) {
        if (currentPolicy == null || currentPolicy.getCategory() == null || currentPolicy.getCategory().isBlank()
                || currentPolicyChunks == null || currentPolicyChunks.isEmpty()) {
            return Collections.emptyList();
        }
        String provider = client != null ? client.getProviderName() : "default";
        List<PolicyKnowledgeChunk> allActive = chunkRepository.findByIsActiveTrue();
        if (allActive == null || allActive.isEmpty()) {
            return Collections.emptyList();
        }

        List<PolicyKnowledgeChunk> olderCategoryChunks = new ArrayList<>();
        List<PolicyKnowledgeChunk> newerCategoryChunks = new ArrayList<>();
        for (PolicyKnowledgeChunk other : allActive) {
            if (other == null || other.getPolicy() == null || other.getPolicy().getId() == null) continue;
            if (Objects.equals(other.getPolicy().getId(), currentPolicy.getId())) continue;
            if (!Boolean.TRUE.equals(other.getIsActive())) continue;
            if (other.getEmbeddingProvider() != null && !other.getEmbeddingProvider().equalsIgnoreCase(provider)) continue;
            if (!currentPolicy.getCategory().trim().equalsIgnoreCase(
                    other.getPolicy().getCategory() != null ? other.getPolicy().getCategory().trim() : "")) {
                continue;
            }
            if (isNewerPolicy(currentPolicy, other.getPolicy())) {
                olderCategoryChunks.add(other);
            } else {
                newerCategoryChunks.add(other);
            }
        }

        List<PolicyKnowledgeChunk> modified = new ArrayList<>();
        if (!olderCategoryChunks.isEmpty()) {
            modified.addAll(supersedeMatchingClauses(olderCategoryChunks, currentPolicyChunks, client));
        }
        if (!newerCategoryChunks.isEmpty()) {
            modified.addAll(supersedeMatchingClauses(currentPolicyChunks, newerCategoryChunks, client));
        }
        return modified;
    }

    private List<PolicyKnowledgeChunk> supersedeMatchingClauses(
            List<PolicyKnowledgeChunk> olderChunks,
            List<PolicyKnowledgeChunk> newerChunks,
            EmbeddingClient client) {
        List<PreparedClause> preparedNew = prepareClauses(newerChunks, client);
        List<PreparedClause> preparedOld = prepareClauses(olderChunks, client);

        List<PolicyKnowledgeChunk> modified = new ArrayList<>();
        Map<Long, List<PreparedClause>> oldByPolicy = new LinkedHashMap<>();
        for (PreparedClause po : preparedOld) {
            Long pid = po.chunk().getPolicy().getId();
            oldByPolicy.computeIfAbsent(pid, k -> new ArrayList<>()).add(po);
        }

        for (PreparedClause oldClause : preparedOld) {
            PolicyKnowledgeChunk bestNew = findSupersedingNewChunk(oldClause, preparedNew);
            if (bestNew != null) {
                PolicyKnowledgeChunk oc = oldClause.chunk();
                oc.setIsActive(false);
                oc.setLifecycleStage("ARCHIVED");
                oc.setSupersededByChunkId(bestNew.getId());
                modified.add(oc);
                log.info("Dynamic Clause Lineage: Điều khoản cũ [ID={} - {}] (Policy #{}) được thay thế bởi [ID={} - {}] (Policy #{})",
                        oc.getId(), oc.getTitle(), oc.getPolicy().getId(),
                        bestNew.getId(), bestNew.getTitle(), bestNew.getPolicy().getId());
            }
        }

        // Nếu 100% điều khoản quy định thực chất của một văn bản cũ đã bị thay thế, tự động đóng các điều khoản vỏ hành chính còn sót lại
        PolicyKnowledgeChunk primaryNewChunk = newerChunks.get(0);
        for (List<PreparedClause> policyClauses : oldByPolicy.values()) {
            int substantiveTotal = 0;
            int substantiveSuperseded = 0;
            List<PolicyKnowledgeChunk> remainingWrappers = new ArrayList<>();
            PolicyKnowledgeChunk firstSupersedingTarget = primaryNewChunk;

            for (PreparedClause pc : policyClauses) {
                PolicyKnowledgeChunk c = pc.chunk();
                if (isAdministrativeWrapperClause(c.getTitle(), pc.cleanText())) {
                    if (Boolean.TRUE.equals(c.getIsActive())) {
                        remainingWrappers.add(c);
                    }
                } else {
                    substantiveTotal++;
                    if (!Boolean.TRUE.equals(c.getIsActive())) {
                        substantiveSuperseded++;
                        if (c.getSupersededByChunkId() != null) {
                            for (PolicyKnowledgeChunk nc : newerChunks) {
                                if (Objects.equals(nc.getId(), c.getSupersededByChunkId())) {
                                    firstSupersedingTarget = nc;
                                    break;
                                }
                            }
                        }
                    }
                }
            }

            if (substantiveTotal > 0 && substantiveSuperseded == substantiveTotal && !remainingWrappers.isEmpty()) {
                for (PolicyKnowledgeChunk wrapper : remainingWrappers) {
                    wrapper.setIsActive(false);
                    wrapper.setLifecycleStage("ARCHIVED");
                    wrapper.setSupersededByChunkId(firstSupersedingTarget != null ? firstSupersedingTarget.getId() : null);
                    modified.add(wrapper);
                    log.info("Dynamic Clause Lineage: Đóng điều khoản vỏ hành chính [ID={} - {}] do toàn bộ {} điều khoản nội dung của Policy #{} đã bị thay thế",
                            wrapper.getId(), wrapper.getTitle(), substantiveTotal, wrapper.getPolicy().getId());
                }
            }
        }

        return modified;
    }

    private List<PreparedClause> prepareClauses(List<PolicyKnowledgeChunk> chunks, EmbeddingClient client) {
        List<PreparedClause> result = new ArrayList<>(chunks.size());
        for (PolicyKnowledgeChunk c : chunks) {
            String policyTitle = c.getPolicy() != null ? c.getPolicy().getTitle() : null;
            String cleanText = extractCleanClauseText(policyTitle, c.getTitle(), c.getChunkContent());
            Set<String> tokens = extractMeaningfulTokens(cleanText);
            Set<String> units = extractQuantitativeUnitClasses(cleanText);
            List<String> statements = decomposeIntoAtomicStatements(cleanText);
            List<float[]> stmtVecs = new ArrayList<>(statements.size());
            List<Set<String>> stmtUnits = new ArrayList<>(statements.size());
            for (String stmt : statements) {
                float[] v = (client != null) ? client.embedQuery(stmt) : c.getEmbeddingVector();
                stmtVecs.add(v);
                stmtUnits.add(extractQuantitativeUnitClasses(stmt));
            }
            result.add(new PreparedClause(c, cleanText, tokens, units, statements, stmtVecs, stmtUnits));
        }
        return result;
    }

    private PolicyKnowledgeChunk findSupersedingNewChunk(PreparedClause oldClause, List<PreparedClause> newClauses) {
        if (isAdministrativeWrapperClause(oldClause.chunk().getTitle(), oldClause.cleanText())) {
            return null;
        }
        PolicyKnowledgeChunk bestChunk = null;
        double bestScore = 0.0;

        for (PreparedClause newClause : newClauses) {
            if (isAdministrativeWrapperClause(newClause.chunk().getTitle(), newClause.cleanText())) {
                continue;
            }
            // Nếu cả 2 điều khoản đều là quy định định lượng nhưng khác hẳn chiều đơn vị đo lường -> không bao giờ ghi đè nhau
            if (!oldClause.unitClasses().isEmpty() && !newClause.unitClasses().isEmpty()
                    && Collections.disjoint(oldClause.unitClasses(), newClause.unitClasses())) {
                continue;
            }

            double maxPairScore = 0.0;
            for (int i = 0; i < oldClause.statements().size(); i++) {
                String oStmt = oldClause.statements().get(i);
                float[] oVec = oldClause.statementVectors().get(i);
                Set<String> oUnits = oldClause.statementUnits().get(i);
                Set<String> oTokens = extractMeaningfulTokens(oStmt);

                for (int j = 0; j < newClause.statements().size(); j++) {
                    String nStmt = newClause.statements().get(j);
                    float[] nVec = newClause.statementVectors().get(j);
                    Set<String> nUnits = newClause.statementUnits().get(j);
                    Set<String> nTokens = extractMeaningfulTokens(nStmt);

                    boolean unitMatched = !oUnits.isEmpty() && !nUnits.isEmpty() && !Collections.disjoint(oUnits, nUnits);
                    if (!oUnits.isEmpty() && !nUnits.isEmpty() && !unitMatched) {
                        continue;
                    }

                    double cosine = Math.max(0.0, computeCosineSimilarity(oVec, nVec));
                    double stmtOverlap = computeNonNumericTokenOverlap(oTokens, nTokens);
                    double clauseOverlap = computeNonNumericTokenOverlap(oldClause.clauseTokens(), newClause.clauseTokens());
                    double lexical = Math.max(stmtOverlap, clauseOverlap);

                    double score;
                    if (unitMatched) {
                        // Cùng danh mục quy chế + cùng loại đơn vị định lượng (MINUTES / HOURS / CURRENCY / MULTIPLIER / DAYS)
                        // kèm tương đồng ngữ cảnh từ vựng hoặc vector
                        score = 0.45 + 0.30 * cosine + 0.25 * lexical;
                        if (lexical == 0.0 && cosine < 0.40) {
                            score = 0.0;
                        }
                    } else {
                        score = 0.60 * cosine + 0.40 * lexical;
                    }

                    if (score > maxPairScore) {
                        maxPairScore = score;
                    }
                }
            }

            if (maxPairScore >= 0.48 && maxPairScore > bestScore) {
                bestScore = maxPairScore;
                bestChunk = newClause.chunk();
            }
        }
        return bestChunk;
    }

    private static double computeNonNumericTokenOverlap(Set<String> tokensA, Set<String> tokensB) {
        if (tokensA == null || tokensB == null || tokensA.isEmpty() || tokensB.isEmpty()) {
            return 0.0;
        }
        Set<String> wordsA = tokensA.stream().filter(t -> !Character.isDigit(t.charAt(0))).collect(Collectors.toSet());
        Set<String> wordsB = tokensB.stream().filter(t -> !Character.isDigit(t.charAt(0))).collect(Collectors.toSet());
        if (wordsA.isEmpty() || wordsB.isEmpty()) {
            return 0.0;
        }
        int matched = 0;
        for (String w : wordsA) {
            if (wordsB.contains(w)) {
                matched++;
            }
        }
        return (double) matched / Math.min(wordsA.size(), wordsB.size());
    }

    private static boolean isNewerPolicy(Policy candidateNew, Policy candidateOld) {
        if (candidateNew == null || candidateOld == null) return false;
        if (candidateNew.getEffectiveFrom() != null && candidateOld.getEffectiveFrom() != null
                && !candidateNew.getEffectiveFrom().isEqual(candidateOld.getEffectiveFrom())) {
            return candidateNew.getEffectiveFrom().isAfter(candidateOld.getEffectiveFrom());
        }
        if (candidateNew.getId() != null && candidateOld.getId() != null
                && !Objects.equals(candidateNew.getId(), candidateOld.getId())) {
            return candidateNew.getId() > candidateOld.getId();
        }
        if (candidateNew.getUpdatedAt() != null && candidateOld.getUpdatedAt() != null) {
            return candidateNew.getUpdatedAt().after(candidateOld.getUpdatedAt());
        }
        return false;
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

        for (PolicyKnowledgeChunk c : chunks) {
            c.setLifecycleStage("ACTIVE");
            c.setClusterNamespace(clusterNamespace);
            c.setIsActive(true);
            c.setSupersededByChunkId(null);
            toSave.add(c);
        }

        List<PolicyKnowledgeChunk> saved = chunkRepository.saveAll(toSave);
        List<PolicyKnowledgeChunk> activeCurrent = (saved != null && !saved.isEmpty()) ? saved : toSave;
        List<PolicyKnowledgeChunk> reconciled = reconcileCategoryClauses(policy, activeCurrent, client);
        if (!reconciled.isEmpty()) {
            chunkRepository.saveAll(reconciled);
        }
        invalidateCaches();
        log.info("Promoted {} chunks of policy id={} ({}) from STAGING to ACTIVE", toSave.size(), policy.getId(), policy.getTitle());
        return toSave.size();
    }
}
