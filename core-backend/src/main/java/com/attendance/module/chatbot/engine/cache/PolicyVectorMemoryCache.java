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
            String lifecycleStage,
            boolean active,
            Long supersededByChunkId
    ) {
        public CachedChunk(
                Long chunkId,
                Long policyId,
                String sectionCode,
                String title,
                String content,
                float[] vector,
                String lifecycleStage) {
            this(chunkId, policyId, sectionCode, title, content, vector, lifecycleStage, true, null);
        }
    }

    private final PolicyKnowledgeChunkRepository chunkRepository;
    private final Map<Long, List<CachedChunk>> chunksByPolicyId = new ConcurrentHashMap<>();
    private final Map<Long, CachedChunk> chunkById = new ConcurrentHashMap<>();
    private final Map<Long, List<CachedChunk>> predecessorsByTargetId = new ConcurrentHashMap<>();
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

        Map<Long, Double> bestScoreByActiveId = new LinkedHashMap<>();
        Map<Long, CachedChunk> activeChunkMap = new LinkedHashMap<>();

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
                    if (chunk.active()) {
                        activeChunkMap.put(chunk.chunkId(), chunk);
                        bestScoreByActiveId.merge(chunk.chunkId(), score, Math::max);
                    } else if (chunk.supersededByChunkId() != null) {
                        // Forward Pointer Chasing: Từ mệnh đề cũ đã hết hiệu lực (vd: phạt 50k) trượt tới mệnh đề hiện hành (vd: phạt 150k)
                        CachedChunk activeRoot = resolveActiveRoot(chunk.chunkId(), uniquePolicyIds);
                        if (activeRoot != null) {
                            activeChunkMap.put(activeRoot.chunkId(), activeRoot);
                            bestScoreByActiveId.merge(activeRoot.chunkId(), score, Math::max);
                        }
                    }
                }
            }
        }

        List<PolicyEmbeddingService.ScoredChunk> scored = new ArrayList<>(bestScoreByActiveId.size());
        for (Map.Entry<Long, Double> entry : bestScoreByActiveId.entrySet()) {
            CachedChunk activeChunk = activeChunkMap.get(entry.getKey());
            if (activeChunk == null) continue;
            List<PolicyEmbeddingService.SupersededClauseRef> history =
                    collectTransitiveHistory(activeChunk.chunkId(), uniquePolicyIds);
            scored.add(PolicyEmbeddingService.ScoredChunk.builder()
                    .chunkId(activeChunk.chunkId())
                    .policyId(activeChunk.policyId())
                    .sectionCode(activeChunk.sectionCode())
                    .title(activeChunk.title())
                    .content(activeChunk.content())
                    .score(entry.getValue())
                    .supersedesHistory(history)
                    .build());
        }

        scored.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));
        return scored.size() > topK ? scored.subList(0, topK) : scored;
    }

    private CachedChunk resolveActiveRoot(Long startChunkId, Set<Long> authorizedPolicyIds) {
        Long currentId = startChunkId;
        Set<Long> visited = new HashSet<>();
        for (int hop = 0; hop < 10 && currentId != null && visited.add(currentId); hop++) {
            CachedChunk c = chunkById.get(currentId);
            if (c == null) {
                return null;
            }
            if (c.active()) {
                return authorizedPolicyIds.contains(c.policyId()) ? c : null;
            }
            currentId = c.supersededByChunkId();
        }
        return null;
    }

    private List<PolicyEmbeddingService.SupersededClauseRef> collectTransitiveHistory(
            Long activeChunkId,
            Set<Long> authorizedPolicyIds) {
        if (activeChunkId == null || predecessorsByTargetId.isEmpty()) {
            return Collections.emptyList();
        }
        List<PolicyEmbeddingService.SupersededClauseRef> history = new ArrayList<>();
        Queue<Long> queue = new ArrayDeque<>();
        Set<Long> visited = new LinkedHashSet<>();
        queue.add(activeChunkId);
        visited.add(activeChunkId);

        while (!queue.isEmpty() && history.size() < 12) {
            Long targetId = queue.poll();
            List<CachedChunk> directPreds = predecessorsByTargetId.get(targetId);
            if (directPreds == null || directPreds.isEmpty()) {
                continue;
            }
            for (CachedChunk pred : directPreds) {
                if (pred == null || pred.chunkId() == null || !visited.add(pred.chunkId())) {
                    continue;
                }
                if (authorizedPolicyIds.contains(pred.policyId())) {
                    history.add(PolicyEmbeddingService.SupersededClauseRef.builder()
                            .chunkId(pred.chunkId())
                            .policyId(pred.policyId())
                            .sectionCode(pred.sectionCode())
                            .title(pred.title())
                            .cleanContent(PolicyEmbeddingService.extractCleanClauseText(null, pred.title(), pred.content()))
                            .build());
                }
                queue.add(pred.chunkId());
            }
        }
        return history;
    }

    public boolean isPopulated() {
        ensureLoaded();
        return !chunksByPolicyId.isEmpty();
    }

    public void invalidate() {
        chunksByPolicyId.clear();
        chunkById.clear();
        predecessorsByTargetId.clear();
        initialized.set(false);
    }

    public synchronized void reload() {
        chunksByPolicyId.clear();
        chunkById.clear();
        predecessorsByTargetId.clear();
        if (chunkRepository == null) {
            initialized.set(true);
            return;
        }
        try {
            List<PolicyKnowledgeChunk> active = chunkRepository.findByIsActiveTrue();
            Set<Long> frontierIds = new LinkedHashSet<>();
            if (active != null) {
                for (PolicyKnowledgeChunk c : active) {
                    if (c == null || c.getPolicy() == null || c.getPolicy().getId() == null) continue;
                    if ("STAGING".equalsIgnoreCase(c.getLifecycleStage())) continue;
                    if (c.getEmbeddingVector() == null || c.getEmbeddingVector().length == 0) continue;
                    Long pid = c.getPolicy().getId();
                    CachedChunk cached = new CachedChunk(
                            c.getId(),
                            pid,
                            c.getSectionCode(),
                            c.getTitle(),
                            c.getChunkContent(),
                            c.getEmbeddingVector(),
                            c.getLifecycleStage(),
                            true,
                            null
                    );
                    chunksByPolicyId.computeIfAbsent(pid, k -> new ArrayList<>()).add(cached);
                    if (c.getId() != null) {
                        chunkById.put(c.getId(), cached);
                        frontierIds.add(c.getId());
                    }
                }
            }

            // Nạp ngược chuỗi mệnh đề tiền nhiệm (ARCHIVED) có con trỏ supersededByChunkId dẫn về các chunk đang ACTIVE
            Set<Long> visitedTargets = new HashSet<>();
            for (int depth = 0; depth < 6 && !frontierIds.isEmpty(); depth++) {
                visitedTargets.addAll(frontierIds);
                List<PolicyKnowledgeChunk> preds = chunkRepository.findBySupersededByChunkIdIn(frontierIds);
                if (preds == null || preds.isEmpty()) {
                    break;
                }
                Set<Long> nextFrontier = new LinkedHashSet<>();
                for (PolicyKnowledgeChunk p : preds) {
                    if (p == null || p.getId() == null || p.getPolicy() == null || p.getPolicy().getId() == null) continue;
                    if (p.getSupersededByChunkId() == null) continue;
                    if (p.getEmbeddingVector() == null || p.getEmbeddingVector().length == 0) continue;
                    Long pid = p.getPolicy().getId();
                    CachedChunk cachedPred = new CachedChunk(
                            p.getId(),
                            pid,
                            p.getSectionCode(),
                            p.getTitle(),
                            p.getChunkContent(),
                            p.getEmbeddingVector(),
                            p.getLifecycleStage(),
                            false,
                            p.getSupersededByChunkId()
                    );
                    if (chunkById.putIfAbsent(p.getId(), cachedPred) == null) {
                        chunksByPolicyId.computeIfAbsent(pid, k -> new ArrayList<>()).add(cachedPred);
                        predecessorsByTargetId.computeIfAbsent(p.getSupersededByChunkId(), k -> new ArrayList<>())
                                .add(cachedPred);
                        if (!visitedTargets.contains(p.getId())) {
                            nextFrontier.add(p.getId());
                        }
                    }
                }
                frontierIds = nextFrontier;
            }

            initialized.set(true);
            log.debug("[POLICY_VECTOR_CACHE] Loaded {} policies ({} total chunks including lineage) into RAM vector index",
                    chunksByPolicyId.size(), chunkById.size());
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
