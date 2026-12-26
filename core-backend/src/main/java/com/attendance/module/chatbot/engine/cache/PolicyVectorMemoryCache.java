package com.attendance.module.chatbot.engine.cache;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import lombok.extern.slf4j.Slf4j;
import org.roaringbitmap.FastAggregation;
import org.roaringbitmap.IntIterator;
import org.roaringbitmap.RoaringBitmap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Bộ chỉ mục Hybrid Vector + Inverted Index trong RAM (mô hình Lucene/Pinot rút gọn):
 * <ul>
 *   <li><b>Append-Only Slots:</b> mỗi chunk mới chỉ append vào cuối mảng {@code slots} với {@code slotId} liên tiếp.</li>
 *   <li><b>Tombstone {@link RoaringBitmap}:</b> xóa/cập nhật 1 văn bản chỉ lật bit vào {@code tombstoneSlots} trong O(1),
 *       không quét lại toàn bộ {@code invertedIndex} và không phải full rebuild cache.</li>
 *   <li><b>Inverted Index {@code Map<String, RoaringBitmap>}:</b> tiền tách từ 1 lần duy nhất lúc nạp;
 *       hỗ trợ trọng số hiếm IDF O(1) qua {@code bitmap.getCardinality()} và giao quyền nhanh bằng phép bit {@code OR/AND/ANDNOT}.</li>
 *   <li><b>Pre-normalized L2 {@code float[]}:</b> chuẩn hóa đơn vị vector 1 lần lúc nạp nên Cosine chỉ còn 1 vòng nhân cộng {@code dot()}.</li>
 *   <li><b>Graceful Lexical Fallback:</b> khi {@code queryVector} rỗng hoặc lệch chiều (vd Embedding timeout / Mock),
 *       tự động degrade sang chấm điểm Lexical IDF trên {@code RoaringBitmap} thay vì trả rỗng.</li>
 *   <li><b>Lazy Compaction:</b> tự nén gọn snapshot khi tỷ lệ rác vượt 30% và >= 64 tombstones.</li>
 * </ul>
 */
@Slf4j
@Component
public class PolicyVectorMemoryCache {

    private static final double COMPACTION_TOMBSTONE_RATIO = 0.30;
    private static final int COMPACTION_MIN_TOMBSTONES = 64;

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

    private record IndexedSlot(
            int slotId,
            CachedChunk chunk,
            float[] normVector
    ) {}

    private final PolicyKnowledgeChunkRepository chunkRepository;
    private final ReadWriteLock rwLock = new ReentrantReadWriteLock();
    private final AtomicBoolean initialized = new AtomicBoolean(false);

    // Append-only state được bảo vệ bởi rwLock (đọc song song không chặn nhau)
    private final List<IndexedSlot> slots = new ArrayList<>();
    private final RoaringBitmap tombstoneSlots = new RoaringBitmap();
    private final Map<Long, RoaringBitmap> policySlots = new HashMap<>();
    private final Map<String, RoaringBitmap> invertedIndex = new HashMap<>();
    private final Map<Long, CachedChunk> chunkById = new HashMap<>();
    private final Map<Long, List<CachedChunk>> predecessorsByTargetId = new HashMap<>();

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
        boolean hasQueryText = query != null && !query.isBlank();
        boolean hasQueryVector = queryVector != null && queryVector.length > 0;
        if ((!hasQueryVector && !hasQueryText)
                || authorizedPolicyIds == null || authorizedPolicyIds.isEmpty()
                || topK <= 0) {
            return Collections.emptyList();
        }
        ensureLoaded();

        rwLock.readLock().lock();
        try {
            if (slots.isEmpty()) {
                return Collections.emptyList();
            }

            Set<Long> uniquePolicyIds = authorizedPolicyIds instanceof Set<Long> set
                    ? set
                    : new LinkedHashSet<>(authorizedPolicyIds);

            // 1. Lọc quyền + loại rác Tombstone trong 1 cụm phép bit O(1)
            List<RoaringBitmap> allowedBitmaps = new ArrayList<>(uniquePolicyIds.size());
            for (Long pid : uniquePolicyIds) {
                RoaringBitmap bm = policySlots.get(pid);
                if (bm != null && !bm.isEmpty()) {
                    allowedBitmaps.add(bm);
                }
            }
            if (allowedBitmaps.isEmpty()) {
                return Collections.emptyList();
            }
            RoaringBitmap allowed = allowedBitmaps.size() == 1
                    ? allowedBitmaps.get(0).clone()
                    : FastAggregation.or(allowedBitmaps.toArray(new RoaringBitmap[0]));
            if (!tombstoneSlots.isEmpty()) {
                allowed.andNot(tombstoneSlots);
            }
            if (allowed.isEmpty()) {
                return Collections.emptyList();
            }

            // 2. Tính điểm Lexical IDF bằng RoaringBitmap Inverted Index (không tokenize lại chunk!)
            int totalLive = Math.max(1, slots.size() - tombstoneSlots.getCardinality());
            Set<String> queryTokens = hasQueryText
                    ? PolicyEmbeddingService.extractMeaningfulTokens(query)
                    : Collections.emptySet();
            Map<Integer, Double> lexicalScoreBySlot = Collections.emptyMap();
            if (!queryTokens.isEmpty()) {
                Map<Integer, Double> weightedHits = new HashMap<>();
                double totalQueryIdf = 0.0;
                for (String token : queryTokens) {
                    RoaringBitmap posting = invertedIndex.get(token);
                    int df = (posting != null && !posting.isEmpty()) ? posting.getCardinality() : 0;
                    double idf = Math.log(1.0 + (double) totalLive / (df + 1.0)) + 1.0;
                    totalQueryIdf += idf;
                    if (posting == null || posting.isEmpty()) {
                        continue;
                    }
                    RoaringBitmap hits = RoaringBitmap.and(posting, allowed);
                    if (hits.isEmpty()) {
                        continue;
                    }
                    IntIterator hitIt = hits.getIntIterator();
                    while (hitIt.hasNext()) {
                        int sid = hitIt.next();
                        weightedHits.merge(sid, idf, Double::sum);
                    }
                }
                if (!weightedHits.isEmpty() && totalQueryIdf > 0.0) {
                    Map<Integer, Double> normalizedLex = new HashMap<>(weightedHits.size());
                    for (Map.Entry<Integer, Double> e : weightedHits.entrySet()) {
                        normalizedLex.put(e.getKey(), Math.min(1.0, e.getValue() / totalQueryIdf));
                    }
                    lexicalScoreBySlot = normalizedLex;
                }
            }

            // 3. Chuẩn hóa L2 queryVector 1 lần duy nhất
            float[] normQuery = hasQueryVector ? normalizeL2(queryVector) : null;
            boolean validQueryVec = normQuery != null && normQuery.length > 0;

            // 4. Chấm điểm Hybrid (Semantic + Lexical IDF) hoặc Graceful Degrade sang Lexical IDF
            Map<Long, Double> bestScoreByActiveId = new LinkedHashMap<>();
            Map<Long, CachedChunk> activeChunkMap = new LinkedHashMap<>();

            IntIterator it = allowed.getIntIterator();
            while (it.hasNext()) {
                int sid = it.next();
                if (sid < 0 || sid >= slots.size()) continue;
                IndexedSlot slot = slots.get(sid);
                CachedChunk chunk = slot.chunk();

                boolean vectorCompatible = validQueryVec
                        && slot.normVector() != null
                        && slot.normVector().length == normQuery.length;

                double lexicalScore = lexicalScoreBySlot.getOrDefault(sid, 0.0);
                double score;
                if (vectorCompatible) {
                    double cosine = dotProduct(normQuery, slot.normVector());
                    score = hasQueryText
                            ? (PolicyEmbeddingService.HYBRID_COSINE_WEIGHT * cosine
                                + PolicyEmbeddingService.HYBRID_LEXICAL_WEIGHT * lexicalScore)
                            : cosine;
                } else if (hasQueryText) {
                    // Graceful Degradation: khi Embedding timeout hoặc rơi về Mock (vector rỗng/lệch chiều)
                    // dùng trực tiếp điểm Lexical IDF từ RoaringBitmap thay vì trả 0.0 / NO_POLICY_MATCH
                    score = lexicalScore;
                } else {
                    continue;
                }

                if (score >= minThreshold) {
                    if (chunk.active()) {
                        activeChunkMap.put(chunk.chunkId(), chunk);
                        bestScoreByActiveId.merge(chunk.chunkId(), score, Math::max);
                    } else if (chunk.supersededByChunkId() != null) {
                        CachedChunk activeRoot = resolveActiveRoot(chunk.chunkId(), uniquePolicyIds);
                        if (activeRoot != null) {
                            activeChunkMap.put(activeRoot.chunkId(), activeRoot);
                            bestScoreByActiveId.merge(activeRoot.chunkId(), score, Math::max);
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
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /**
     * Cập nhật tăng dần (Incremental Upsert) chỉ đúng tập {@code policyIds} vừa thay đổi:
     * Tombstone các slot cũ của từng {@code policyId} trong O(1), append các chunk mới,
     * và tự nén (Lazy Compaction) chỉ khi rác vượt ngưỡng 30% (>= 64 tombstones).
     */
    public void upsertPolicies(Collection<Long> policyIds) {
        if (policyIds == null || policyIds.isEmpty()) return;
        if (!initialized.get() || chunkRepository == null) {
            return;
        }
        rwLock.writeLock().lock();
        try {
            if (!initialized.get()) return;
            for (Long pid : policyIds) {
                if (pid == null) continue;
                tombstonePolicyLocked(pid);
                List<PolicyKnowledgeChunk> fresh = chunkRepository.findByPolicyId(pid);
                if (fresh != null) {
                    for (PolicyKnowledgeChunk c : fresh) {
                        if (c == null || c.getId() == null) continue;
                        if ("STAGING".equalsIgnoreCase(c.getLifecycleStage())) continue;
                        boolean active = Boolean.TRUE.equals(c.getIsActive());
                        boolean isSupersededLineage = !active && c.getSupersededByChunkId() != null;
                        if (!active && !isSupersededLineage) continue;
                        if (c.getEmbeddingVector() == null || c.getEmbeddingVector().length == 0) continue;
                        appendChunkLocked(new CachedChunk(
                                c.getId(),
                                pid,
                                c.getSectionCode(),
                                c.getTitle(),
                                c.getChunkContent(),
                                c.getEmbeddingVector(),
                                c.getLifecycleStage(),
                                active,
                                active ? null : c.getSupersededByChunkId()
                        ));
                    }
                }
            }
            maybeCompactLocked();
            log.debug("[POLICY_VECTOR_CACHE] Incremental upsert {} policies (slots={}, tombstones={})",
                    policyIds.size(), slots.size(), tombstoneSlots.getCardinality());
        } catch (Exception e) {
            log.warn("[POLICY_VECTOR_CACHE] Lỗi incremental upsert, đánh dấu reload lại: {}", e.getMessage());
            initialized.set(false);
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** Xóa tăng dần 1 văn bản chỉ bằng 1 phép lật bit Tombstone O(1). */
    public void removePolicy(Long policyId) {
        if (policyId == null || !initialized.get()) return;
        rwLock.writeLock().lock();
        try {
            tombstonePolicyLocked(policyId);
            maybeCompactLocked();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public int getLiveSlotCount() {
        rwLock.readLock().lock();
        try {
            return Math.max(0, slots.size() - tombstoneSlots.getCardinality());
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public int getTombstoneCount() {
        rwLock.readLock().lock();
        try {
            return tombstoneSlots.getCardinality();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean isPopulated() {
        ensureLoaded();
        rwLock.readLock().lock();
        try {
            return getLiveSlotCount() > 0;
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public void invalidate() {
        rwLock.writeLock().lock();
        try {
            clearLocked();
            initialized.set(false);
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void reload() {
        rwLock.writeLock().lock();
        try {
            clearLocked();
            if (chunkRepository == null) {
                initialized.set(true);
                return;
            }
            List<PolicyKnowledgeChunk> active = chunkRepository.findByIsActiveTrue();
            Set<Long> frontierIds = new LinkedHashSet<>();
            if (active != null) {
                for (PolicyKnowledgeChunk c : active) {
                    if (c == null || c.getPolicy() == null || c.getPolicy().getId() == null) continue;
                    if ("STAGING".equalsIgnoreCase(c.getLifecycleStage())) continue;
                    if (c.getEmbeddingVector() == null || c.getEmbeddingVector().length == 0) continue;
                    Long pid = c.getPolicy().getId();
                    appendChunkLocked(new CachedChunk(
                            c.getId(),
                            pid,
                            c.getSectionCode(),
                            c.getTitle(),
                            c.getChunkContent(),
                            c.getEmbeddingVector(),
                            c.getLifecycleStage(),
                            true,
                            null
                    ));
                    if (c.getId() != null) {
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
                    if (chunkById.containsKey(p.getId())) continue;
                    Long pid = p.getPolicy().getId();
                    appendChunkLocked(new CachedChunk(
                            p.getId(),
                            pid,
                            p.getSectionCode(),
                            p.getTitle(),
                            p.getChunkContent(),
                            p.getEmbeddingVector(),
                            p.getLifecycleStage(),
                            false,
                            p.getSupersededByChunkId()
                    ));
                    if (!visitedTargets.contains(p.getId())) {
                        nextFrontier.add(p.getId());
                    }
                }
                frontierIds = nextFrontier;
            }

            initialized.set(true);
            log.info("[POLICY_VECTOR_CACHE] Loaded {} policies ({} live slots, {} indexed tokens) into RoaringBitmap RAM index",
                    policySlots.size(), slots.size(), invertedIndex.size());
        } catch (Exception e) {
            log.warn("[POLICY_VECTOR_CACHE] Không thể nạp RAM vector index: {}", e.getMessage());
            initialized.set(false);
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    private void ensureLoaded() {
        if (!initialized.get()) {
            reload();
        }
    }

    private void clearLocked() {
        slots.clear();
        tombstoneSlots.clear();
        policySlots.clear();
        invertedIndex.clear();
        chunkById.clear();
        predecessorsByTargetId.clear();
    }

    private void tombstonePolicyLocked(Long policyId) {
        RoaringBitmap old = policySlots.remove(policyId);
        if (old == null || old.isEmpty()) return;
        tombstoneSlots.or(old);
        IntIterator it = old.getIntIterator();
        while (it.hasNext()) {
            int sid = it.next();
            if (sid >= 0 && sid < slots.size()) {
                CachedChunk c = slots.get(sid).chunk();
                if (c.chunkId() != null) {
                    chunkById.remove(c.chunkId());
                }
                if (c.supersededByChunkId() != null) {
                    List<CachedChunk> preds = predecessorsByTargetId.get(c.supersededByChunkId());
                    if (preds != null) {
                        preds.removeIf(p -> Objects.equals(p.chunkId(), c.chunkId()));
                    }
                }
            }
        }
    }

    private void appendChunkLocked(CachedChunk chunk) {
        int slotId = slots.size();
        float[] normVec = normalizeL2(chunk.vector());
        slots.add(new IndexedSlot(slotId, chunk, normVec));
        policySlots.computeIfAbsent(chunk.policyId(), k -> new RoaringBitmap()).add(slotId);
        if (chunk.chunkId() != null) {
            chunkById.put(chunk.chunkId(), chunk);
        }
        if (!chunk.active() && chunk.supersededByChunkId() != null) {
            predecessorsByTargetId.computeIfAbsent(chunk.supersededByChunkId(), k -> new ArrayList<>()).add(chunk);
        }
        String combined = ((chunk.title() != null ? chunk.title() : "") + " "
                + (chunk.content() != null ? chunk.content() : "")).trim();
        for (String token : PolicyEmbeddingService.extractMeaningfulTokens(combined)) {
            invertedIndex.computeIfAbsent(token, k -> new RoaringBitmap()).add(slotId);
        }
    }

    private void maybeCompactLocked() {
        int total = slots.size();
        int dead = tombstoneSlots.getCardinality();
        if (dead < COMPACTION_MIN_TOMBSTONES || total == 0) {
            return;
        }
        if ((double) dead / total < COMPACTION_TOMBSTONE_RATIO) {
            return;
        }
        List<CachedChunk> survivors = new ArrayList<>(total - dead);
        for (int i = 0; i < total; i++) {
            if (!tombstoneSlots.contains(i)) {
                survivors.add(slots.get(i).chunk());
            }
        }
        clearLocked();
        for (CachedChunk survivor : survivors) {
            appendChunkLocked(survivor);
        }
        log.info("[POLICY_VECTOR_CACHE] Compacted index: {} -> {} live slots (cleared {} tombstones)",
                total, slots.size(), dead);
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

    private static float[] normalizeL2(float[] v) {
        if (v == null || v.length == 0) return null;
        double normSq = 0.0;
        for (float x : v) {
            normSq += (double) x * x;
        }
        if (normSq <= 0.0) return null;
        float invNorm = (float) (1.0 / Math.sqrt(normSq));
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = v[i] * invNorm;
        }
        return out;
    }

    private static double dotProduct(float[] a, float[] b) {
        double dot = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
        }
        return dot;
    }
}
