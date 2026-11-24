package com.attendance.module.chatbot.engine.cache;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bộ chỉ mục vector quy chế trong RAM (Hot Memory Cache) để tìm kiếm Cosine Similarity < 2ms
 * mà không phải đọc lại MEDIUMBLOB từ MySQL ở mỗi lượt chat.
 * Tự động đồng bộ lại khi quy chế được index hoặc kích hoạt bản mới.
 */
@Slf4j
@Component
public class PolicyVectorMemoryCache {

    public record CachedChunk(
            Long chunkId,
            Long policyId,
            String sectionCode,
            String title,
            String content,
            float[] vector,
            String lifecycleStage
    ) {}

    private final PolicyKnowledgeChunkRepository chunkRepository;
    private final Map<Long, List<CachedChunk>> chunksByPolicyId = new ConcurrentHashMap<>();
    private final AtomicBoolean initialized = new AtomicBoolean(false);

    @Autowired
    public PolicyVectorMemoryCache(@Autowired(required = false) PolicyKnowledgeChunkRepository chunkRepository) {
        this.chunkRepository = chunkRepository;
    }

    public List<PolicyEmbeddingService.ScoredChunk> searchInMemory(
            float[] queryVector,
            Collection<Long> authorizedPolicyIds,
            int topK,
            double minThreshold) {
        return searchInMemory(null, queryVector, authorizedPolicyIds, topK, minThreshold);
    }

    public List<PolicyEmbeddingService.ScoredChunk> searchInMemory(
            String query,
            float[] queryVector,
            Collection<Long> authorizedPolicyIds,
            int topK,
            double minThreshold) {
        if (queryVector == null || queryVector.length == 0
                || authorizedPolicyIds == null || authorizedPolicyIds.isEmpty()
                || topK <= 0) {
            return Collections.emptyList();
        }
        ensureLoaded();
        if (chunksByPolicyId.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> uniquePolicyIds = authorizedPolicyIds instanceof Set<Long> set
                ? set
                : new LinkedHashSet<>(authorizedPolicyIds);
        List<PolicyEmbeddingService.ScoredChunk> scored = new ArrayList<>();
        for (Long policyId : uniquePolicyIds) {
            List<CachedChunk> list = chunksByPolicyId.get(policyId);
            if (list == null || list.isEmpty()) {
                continue;
            }
            for (CachedChunk chunk : list) {
                double cosineScore = cosine(queryVector, chunk.vector());
                double score = PolicyEmbeddingService.computeHybridScore(
                        query, cosineScore, chunk.title(), chunk.content());
                if (score >= minThreshold) {
                    scored.add(PolicyEmbeddingService.ScoredChunk.builder()
                            .chunkId(chunk.chunkId())
                            .policyId(chunk.policyId())
                            .sectionCode(chunk.sectionCode())
                            .title(chunk.title())
                            .content(chunk.content())
                            .score(score)
                            .build());
                }
            }
        }

        scored.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));
        return scored.size() > topK ? scored.subList(0, topK) : scored;
    }

    public boolean isPopulated() {
        ensureLoaded();
        return !chunksByPolicyId.isEmpty();
    }

    public void invalidate() {
        chunksByPolicyId.clear();
        initialized.set(false);
    }

    public synchronized void reload() {
        chunksByPolicyId.clear();
        if (chunkRepository == null) {
            initialized.set(true);
            return;
        }
        try {
            List<PolicyKnowledgeChunk> active = chunkRepository.findByIsActiveTrue();
            if (active != null) {
                for (PolicyKnowledgeChunk c : active) {
                    if (c == null || c.getPolicy() == null || c.getPolicy().getId() == null) continue;
                    if ("STAGING".equalsIgnoreCase(c.getLifecycleStage())) continue;
                    if (c.getEmbeddingVector() == null || c.getEmbeddingVector().length == 0) continue;
                    Long pid = c.getPolicy().getId();
                    chunksByPolicyId.computeIfAbsent(pid, k -> new ArrayList<>())
                            .add(new CachedChunk(
                                    c.getId(),
                                    pid,
                                    c.getSectionCode(),
                                    c.getTitle(),
                                    c.getChunkContent(),
                                    c.getEmbeddingVector(),
                                    c.getLifecycleStage()
                            ));
                }
            }
            initialized.set(true);
            log.debug("[POLICY_VECTOR_CACHE] Loaded {} policies into RAM vector index", chunksByPolicyId.size());
        } catch (Exception e) {
            log.warn("[POLICY_VECTOR_CACHE] Không thể nạp RAM vector index: {}", e.getMessage());
            initialized.set(false);
        }
    }

    private void ensureLoaded() {
        if (!initialized.get()) {
            reload();
        }
    }

    private static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || b.length == 0) return 0.0;
        int len = Math.min(a.length, b.length);
        double dot = 0.0, na = 0.0, nb = 0.0;
        for (int i = 0; i < len; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na <= 0.0 || nb <= 0.0) return 0.0;
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
