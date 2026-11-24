package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.model.ChatbotResponsePattern;
import com.attendance.module.chatbot.repository.ChatbotResponsePatternRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Cây học văn phong trên RAM theo mô hình {@link BucketKey} cố định + {@code Open Dimensions} mở rộng tự do
 * kết hợp {@link CompiledTemplate} (0 regex khi kết xuất).
 *
 * Cấu trúc khóa trần RAM:
 * - Mỗi {@link BucketKey} giữ tối đa {@value #MAX_VARIANTS_PER_BUCKET} biến thể ({@link BoundedVariantPool}).
 * - Cập nhật nóng (Write-Through) khi {@link ResponseStyleDistiller} học mẫu mới hoặc phạt mẫu bị bác bỏ.
 */
@Slf4j
@Component
public class StyleBucketRegistry {

    public static final int MAX_VARIANTS_PER_BUCKET = 10;
    public static final double MIN_QUALITY_SCORE = 0.6;
    private static final String BUCKET_PREFIX = "BUCKET:";

    public enum DataState {
        HAS_DATA,
        EMPTY_RESULT
    }

    public enum TemplatePart {
        INTRO,
        CLAUSE,
        OUTRO,
        EMPTY_BODY
    }

    public record BucketKey(String entity, DataState state, TemplatePart part) {
        public BucketKey {
            entity = (entity == null || entity.isBlank()) ? "*" : entity.trim().toUpperCase(Locale.ROOT);
            state = state != null ? state : DataState.HAS_DATA;
            part = part != null ? part : TemplatePart.CLAUSE;
        }
    }

    public record ParsedSignature(BucketKey bucketKey, Map<String, String> dimensions) {}

    public static final class StyleVariant {
        private final Long patternId;
        private final Map<String, String> dimensions;
        private final CompiledTemplate compiled;
        private volatile double qualityScore;
        private volatile boolean verified;

        public StyleVariant(
                Long patternId,
                Map<String, String> dimensions,
                CompiledTemplate compiled,
                double qualityScore,
                boolean verified) {
            this.patternId = patternId;
            this.dimensions = dimensions != null ? Map.copyOf(dimensions) : Map.of();
            this.compiled = compiled;
            this.qualityScore = qualityScore;
            this.verified = verified;
        }

        public Long patternId() {
            return patternId;
        }

        public Map<String, String> dimensions() {
            return dimensions;
        }

        public CompiledTemplate compiled() {
            return compiled;
        }

        public double qualityScore() {
            return qualityScore;
        }

        public boolean verified() {
            return verified;
        }

        void updateFeedback(double newQualityScore, boolean newVerified) {
            this.qualityScore = newQualityScore;
            this.verified = newVerified;
        }
    }

    static final class BoundedVariantPool {
        private final CopyOnWriteArrayList<StyleVariant> variants = new CopyOnWriteArrayList<>();

        synchronized List<Long> upsert(StyleVariant incoming) {
            if (incoming == null || incoming.compiled() == null || incoming.compiled().isMalformed()) {
                return List.of();
            }
            for (int i = 0; i < variants.size(); i++) {
                StyleVariant existing = variants.get(i);
                boolean sameId = incoming.patternId() != null && Objects.equals(existing.patternId(), incoming.patternId());
                boolean sameContent = existing.compiled().rawTemplate().equals(incoming.compiled().rawTemplate())
                        && existing.dimensions().equals(incoming.dimensions());
                if (sameId || sameContent) {
                    variants.set(i, incoming);
                    return List.of();
                }
            }
            variants.add(incoming);
            List<Long> evictedIds = new ArrayList<>();
            while (variants.size() > MAX_VARIANTS_PER_BUCKET) {
                int worstIdx = findLowestQualityIndex();
                if (worstIdx >= 0) {
                    StyleVariant removed = variants.remove(worstIdx);
                    if (removed != null && removed.patternId() != null) {
                        evictedIds.add(removed.patternId());
                    }
                } else {
                    break;
                }
            }
            return evictedIds;
        }

        synchronized boolean updateById(Long patternId, double qualityScore, boolean verified) {
            if (patternId == null) return false;
            for (StyleVariant v : variants) {
                if (Objects.equals(v.patternId(), patternId)) {
                    v.updateFeedback(qualityScore, verified);
                    return true;
                }
            }
            return false;
        }

        synchronized boolean removeById(Long patternId) {
            if (patternId == null) return false;
            return variants.removeIf(v -> Objects.equals(v.patternId(), patternId));
        }

        List<StyleVariant> snapshot() {
            return variants;
        }

        int size() {
            return variants.size();
        }

        private int findLowestQualityIndex() {
            int worstIdx = -1;
            double worstScore = Double.MAX_VALUE;
            boolean worstVerified = true;
            for (int i = 0; i < variants.size(); i++) {
                StyleVariant v = variants.get(i);
                // Ưu tiên loại mẫu chưa verified trước, sau đó đến mẫu qualityScore thấp nhất
                if (worstIdx < 0
                        || (!v.verified() && worstVerified)
                        || (v.verified() == worstVerified && v.qualityScore() < worstScore)) {
                    worstIdx = i;
                    worstScore = v.qualityScore();
                    worstVerified = v.verified();
                }
            }
            return worstIdx;
        }
    }

    private final ChatbotResponsePatternRepository patternRepository;
    private final ConcurrentHashMap<BucketKey, BoundedVariantPool> buckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, BucketKey> patternIdToBucket = new ConcurrentHashMap<>();
    private final AtomicBoolean initializedFromDb = new AtomicBoolean(false);

    @Autowired
    public StyleBucketRegistry(@Autowired(required = false) ChatbotResponsePatternRepository patternRepository) {
        this.patternRepository = patternRepository;
    }

    public StyleBucketRegistry() {
        this(null);
    }

    /**
     * Format khóa chuẩn lưu vào cột {@code situation_signature} (không cần đổi schema DB):
     * {@code BUCKET:<ENTITY>:<STATE>:<PART>|ASPECT=...|OP=...}
     */
    public static String formatSignature(BucketKey key, Map<String, String> dimensions) {
        StringBuilder sb = new StringBuilder(BUCKET_PREFIX)
                .append(key.entity()).append(':')
                .append(key.state().name()).append(':')
                .append(key.part().name());
        if (dimensions != null && !dimensions.isEmpty()) {
            List<String> sortedKeys = new ArrayList<>(dimensions.keySet());
            Collections.sort(sortedKeys);
            for (String k : sortedKeys) {
                String v = dimensions.get(k);
                if (k != null && !k.isBlank() && v != null && !v.isBlank()) {
                    sb.append('|')
                            .append(k.trim().toUpperCase(Locale.ROOT))
                            .append('=')
                            .append(v.trim());
                }
            }
        }
        return sb.toString();
    }

    /**
     * Parse chữ ký dạng mới {@code BUCKET:...} hoặc tương thích ngược dạng cũ {@code PIECE_*}.
     */
    public static Optional<ParsedSignature> parseSignature(String rawSignature) {
        if (rawSignature == null || rawSignature.isBlank()) {
            return Optional.empty();
        }
        String sig = rawSignature.trim();
        if (sig.startsWith(BUCKET_PREFIX)) {
            String[] pipeParts = sig.split("\\|");
            String[] head = pipeParts[0].substring(BUCKET_PREFIX.length()).split(":");
            if (head.length < 3) {
                return Optional.empty();
            }
            try {
                String entity = head[0];
                DataState state = DataState.valueOf(head[1].trim().toUpperCase(Locale.ROOT));
                TemplatePart part = TemplatePart.valueOf(head[2].trim().toUpperCase(Locale.ROOT));
                Map<String, String> dims = new LinkedHashMap<>();
                for (int i = 1; i < pipeParts.length; i++) {
                    int eq = pipeParts[i].indexOf('=');
                    if (eq > 0 && eq < pipeParts[i].length() - 1) {
                        String dk = pipeParts[i].substring(0, eq).trim().toUpperCase(Locale.ROOT);
                        String dv = pipeParts[i].substring(eq + 1).trim();
                        if (!dk.isEmpty() && !dv.isEmpty()) {
                            dims.put(dk, dv);
                        }
                    }
                }
                return Optional.of(new ParsedSignature(new BucketKey(entity, state, part), dims));
            } catch (Exception e) {
                return Optional.empty();
            }
        }

        // Tương thích ngược với các bản ghi PIECE_* đã lưu trước đó
        if (sig.startsWith("PIECE_INTRO:")) {
            String entity = sig.substring("PIECE_INTRO:".length()).trim();
            return Optional.of(new ParsedSignature(new BucketKey(entity, DataState.HAS_DATA, TemplatePart.INTRO), Map.of()));
        }
        if (sig.startsWith("PIECE_OUTRO:")) {
            String entity = sig.substring("PIECE_OUTRO:".length()).trim();
            return Optional.of(new ParsedSignature(new BucketKey(entity, DataState.HAS_DATA, TemplatePart.OUTRO), Map.of()));
        }
        if (sig.startsWith("PIECE_EMPTY:")) {
            String entity = sig.substring("PIECE_EMPTY:".length()).trim();
            return Optional.of(new ParsedSignature(new BucketKey(entity, DataState.EMPTY_RESULT, TemplatePart.EMPTY_BODY), Map.of()));
        }
        if (sig.startsWith("PIECE_CLAUSE:")) {
            String aspect = sig.substring("PIECE_CLAUSE:".length()).trim();
            String entity = aspect.contains(".") ? aspect.substring(0, aspect.indexOf('.')) : "*";
            return Optional.of(new ParsedSignature(
                    new BucketKey(entity, DataState.HAS_DATA, TemplatePart.CLAUSE),
                    Map.of("ASPECT", aspect)
            ));
        }
        return Optional.empty();
    }

    /**
     * Nạp lazy 1 lần duy nhất từ DB (nếu có repository). Mọi thay đổi sau đó được đồng bộ Write-Through.
     */
    public void ensureLoaded() {
        if (patternRepository == null || initializedFromDb.get()) {
            return;
        }
        synchronized (this) {
            if (initializedFromDb.get()) {
                return;
            }
            try {
                List<ChatbotResponsePattern> activePatterns = patternRepository.findByIsActiveTrue();
                if (activePatterns != null) {
                    for (ChatbotResponsePattern p : activePatterns) {
                        upsertFromEntityInternal(p);
                    }
                }
                initializedFromDb.set(true);
            } catch (Exception e) {
                log.debug("[STYLE_BUCKET_REGISTRY] Bỏ qua nạp lazy từ DB: {}", e.getMessage());
            }
        }
    }

    /**
     * Write-Through từ JPA entity {@link ChatbotResponsePattern} lên RAM Bucket.
     */
    public void upsertFromEntity(ChatbotResponsePattern entity) {
        ensureLoaded();
        upsertFromEntityInternal(entity);
    }

    private void upsertFromEntityInternal(ChatbotResponsePattern entity) {
        if (entity == null || !Boolean.TRUE.equals(entity.getIsActive())) {
            if (entity != null && entity.getId() != null) {
                evict(entity.getId());
            }
            return;
        }
        Optional<ParsedSignature> parsedOpt = parseSignature(entity.getSituationSignature());
        if (parsedOpt.isEmpty()) {
            return;
        }
        ParsedSignature parsed = parsedOpt.get();
        double score = entity.getQualityScore() != null ? entity.getQualityScore() : 1.0;
        boolean verified = Boolean.TRUE.equals(entity.getIsVerified());
        upsert(parsed.bucketKey(), parsed.dimensions(), entity.getId(), entity.getTemplateText(), score, verified);
    }

    /**
     * Nạp trực tiếp 1 biến thể vào RAM Bucket (hỗ trợ cả Write-Through lẫn unit test độc lập).
     */
    public void upsert(
            BucketKey key,
            Map<String, String> dimensions,
            Long patternId,
            String rawTemplate,
            double qualityScore,
            boolean verified) {
        if (key == null || rawTemplate == null || rawTemplate.isBlank()) {
            return;
        }
        CompiledTemplate compiled = CompiledTemplate.compile(rawTemplate);
        if (compiled.isMalformed()) {
            return;
        }
        Map<String, String> normalizedDims = normalizeDimensions(dimensions);
        StyleVariant variant = new StyleVariant(patternId, normalizedDims, compiled, qualityScore, verified);
        List<Long> evictedIds = buckets.computeIfAbsent(key, k -> new BoundedVariantPool()).upsert(variant);
        for (Long evictedId : evictedIds) {
            patternIdToBucket.remove(evictedId, key);
        }
        if (patternId != null) {
            patternIdToBucket.put(patternId, key);
        }
    }

    /**
     * Cập nhật nóng khi người dùng bác bỏ: hạ điểm + tắt {@code verified = false} ngay lập tức,
     * hoặc xóa hẳn khỏi pool nếu đã bị vô hiệu hóa ({@code active = false}).
     */
    public void penalizeOrEvict(Long patternId, double newQualityScore, boolean verified, boolean active) {
        if (patternId == null) {
            return;
        }
        BucketKey key = patternIdToBucket.get(patternId);
        if (key == null) {
            return;
        }
        BoundedVariantPool pool = buckets.get(key);
        if (pool == null) {
            return;
        }
        if (!active) {
            pool.removeById(patternId);
            patternIdToBucket.remove(patternId);
        } else {
            pool.updateById(patternId, newQualityScore, verified);
        }
    }

    public void evict(Long patternId) {
        penalizeOrEvict(patternId, 0.0, false, false);
    }

    /**
     * Chọn biến thể tốt nhất trong 1 Bucket theo thuật toán:
     * 1. Lọc {@code verified == true && qualityScore >= 0.6} và không xung đột {@code dimensions}.
     * 2. Xếp hạng theo {@code rankScore = (matchedSpecificDimensions * 10.0) + qualityScore}.
     * 3. Trong nhóm có độ cụ thể cao nhất ({@code topSpecificity}), loại {@code excludePatternId} (chống lặp)
     *    và xoay vòng tự nhiên theo {@code rotationSeed}.
     */
    public Optional<StyleVariant> selectBestVariant(
            BucketKey key,
            Map<String, String> queryDimensions,
            Long excludePatternId,
            int rotationSeed) {
        if (key == null) {
            return Optional.empty();
        }
        ensureLoaded();
        Map<String, String> normalizedQueryDims = normalizeDimensions(queryDimensions);

        Optional<StyleVariant> exactBucketHit = pickFromPool(buckets.get(key), normalizedQueryDims, excludePatternId, rotationSeed);
        if (exactBucketHit.isPresent()) {
            return exactBucketHit;
        }
        if (!"*".equals(key.entity())) {
            BucketKey wildcardKey = new BucketKey("*", key.state(), key.part());
            return pickFromPool(buckets.get(wildcardKey), normalizedQueryDims, excludePatternId, rotationSeed);
        }
        return Optional.empty();
    }

    public int variantCount(BucketKey key) {
        BoundedVariantPool pool = buckets.get(key);
        return pool != null ? pool.size() : 0;
    }

    public int totalBucketCount() {
        return buckets.size();
    }

    public void clear() {
        buckets.clear();
        patternIdToBucket.clear();
        initializedFromDb.set(false);
    }

    private Optional<StyleVariant> pickFromPool(
            BoundedVariantPool pool,
            Map<String, String> queryDims,
            Long excludePatternId,
            int rotationSeed) {
        if (pool == null) {
            return Optional.empty();
        }
        List<StyleVariant> snapshot = pool.snapshot();
        if (snapshot.isEmpty()) {
            return Optional.empty();
        }

        int topSpecificity = -1;
        List<StyleVariant> eligible = new ArrayList<>(snapshot.size());
        for (StyleVariant v : snapshot) {
            if (!v.verified() || v.qualityScore() < MIN_QUALITY_SCORE || v.compiled().isMalformed()) {
                continue;
            }
            if (!matchesDimensions(v.dimensions(), queryDims)) {
                continue;
            }
            int spec = v.dimensions().size();
            if (spec > topSpecificity) {
                topSpecificity = spec;
                eligible.clear();
                eligible.add(v);
            } else if (spec == topSpecificity) {
                eligible.add(v);
            }
        }

        if (eligible.isEmpty()) {
            return Optional.empty();
        }

        // Chống lặp biến thể vừa dùng liên tiếp nếu còn lựa chọn khác cùng độ cụ thể
        List<StyleVariant> candidates = eligible;
        if (excludePatternId != null && eligible.size() > 1) {
            List<StyleVariant> filtered = eligible.stream()
                    .filter(v -> !Objects.equals(v.patternId(), excludePatternId))
                    .toList();
            if (!filtered.isEmpty()) {
                candidates = filtered;
            }
        }

        // Sắp xếp giảm dần theo rankScore (= specificity * 10 + qualityScore)
        final int specScore = topSpecificity;
        List<StyleVariant> ranked = new ArrayList<>(candidates);
        ranked.sort((a, b) -> {
            double scoreA = (specScore * 10.0) + a.qualityScore();
            double scoreB = (specScore * 10.0) + b.qualityScore();
            int cmp = Double.compare(scoreB, scoreA);
            if (cmp != 0) return cmp;
            long idA = a.patternId() != null ? a.patternId() : 0L;
            long idB = b.patternId() != null ? b.patternId() : 0L;
            return Long.compare(idA, idB);
        });

        int rotatePoolSize = Math.min(ranked.size(), 5);
        int chosenIdx = Math.floorMod(rotationSeed, rotatePoolSize);
        return Optional.of(ranked.get(chosenIdx));
    }

    private static boolean matchesDimensions(Map<String, String> variantDims, Map<String, String> queryDims) {
        if (variantDims.isEmpty()) {
            return true;
        }
        for (var entry : variantDims.entrySet()) {
            String qVal = queryDims.get(entry.getKey());
            if (qVal == null || !qVal.equalsIgnoreCase(entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static Map<String, String> normalizeDimensions(Map<String, String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (var entry : raw.entrySet()) {
            if (entry.getKey() != null && !entry.getKey().isBlank()
                    && entry.getValue() != null && !entry.getValue().isBlank()) {
                out.put(entry.getKey().trim().toUpperCase(Locale.ROOT), entry.getValue().trim());
            }
        }
        return out;
    }
}
