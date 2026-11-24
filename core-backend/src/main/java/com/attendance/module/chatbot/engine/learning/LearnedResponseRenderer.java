package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.model.ChatbotResponsePattern;
import com.attendance.module.chatbot.repository.ChatbotResponsePatternRepository;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Kết xuất câu trả lời cho luồng Offline sử dụng {@link StyleBucketRegistry} (BucketKey + Open Dimensions trên RAM)
 * kết hợp {@link CompiledTemplate} (0 regex khi điền dữ kiện) và chống lặp biến thể theo user.
 * Luôn đổ 100% dữ kiện thật sau RBAC từ Core; giữ tương thích ngược với {@link #render(CanonicalTurnBundle)}.
 */
@Slf4j
@Component
public class LearnedResponseRenderer {

    public record RenderedResult(String reply, Long usedPatternId) {}

    public record ComposedStyleResult(String reply, List<Long> usedPatternIds) {}

    private final ChatbotResponsePatternRepository patternRepository;

    @Autowired(required = false)
    private StyleBucketRegistry styleBucketRegistry;

    @Autowired(required = false)
    private StructuredTemplateRenderer structuredTemplateRenderer;

    // Theo dõi patternId vừa dùng gần nhất cho từng (userId + bucketKey) để chống lặp liên tiếp
    private final Map<String, Long> lastUsedPatternByUserBucket = new ConcurrentHashMap<>();
    private final AtomicInteger rotationCounter = new AtomicInteger(0);

    @Autowired
    public LearnedResponseRenderer(@Autowired(required = false) ChatbotResponsePatternRepository patternRepository) {
        this.patternRepository = patternRepository;
    }

    public LearnedResponseRenderer(
            ChatbotResponsePatternRepository patternRepository,
            StyleBucketRegistry styleBucketRegistry) {
        this.patternRepository = patternRepository;
        this.styleBucketRegistry = styleBucketRegistry;
    }

    public RenderedResult render(CanonicalTurnBundle bundle) {
        if (bundle == null || bundle.canonicalReply() == null) {
            return new RenderedResult(null, null);
        }
        if (patternRepository == null) {
            return new RenderedResult(bundle.canonicalReply(), null);
        }
        String signature = bundle.situationSignature();
        if (signature == null || signature.isBlank()) {
            return new RenderedResult(bundle.canonicalReply(), null);
        }

        try {
            List<ChatbotResponsePattern> patterns =
                    patternRepository.findBySituationSignatureAndIsVerifiedTrueAndIsActiveTrueOrderByQualityScoreDesc(signature);
            Optional<ChatbotResponsePattern> bestOpt = patterns != null && !patterns.isEmpty()
                    ? Optional.of(patterns.get(0))
                    : Optional.empty();
            if (bestOpt.isEmpty()) {
                return new RenderedResult(bundle.canonicalReply(), null);
            }

            ChatbotResponsePattern pattern = bestOpt.get();
            String rendered = fillTemplate(pattern.getTemplateText(), bundle);
            if (rendered == null || rendered.isBlank() || rendered.contains("{{")) {
                return new RenderedResult(bundle.canonicalReply(), null);
            }
            return new RenderedResult(rendered, pattern.getId());
        } catch (Exception e) {
            log.debug("[LEARNED_RENDERER] Fallback về canonicalReply: {}", e.getMessage());
            return new RenderedResult(bundle.canonicalReply(), null);
        }
    }

    /**
     * Kết xuất trực tiếp từ {@link QueryPlanExecutor.ExecutionResult} bằng {@link StyleBucketRegistry}
     * và {@link CompiledTemplate} (0 SQL, 0 regex).
     * Bỏ qua hoàn toàn các kết quả bị chặn RBAC / CLARIFICATION / DATA_CONFLICT.
     */
    public Optional<ComposedStyleResult> renderFromExecution(
            Long userId,
            QueryPlanExecutor.ExecutionResult execution,
            String targetName,
            String timeWindowLabel) {
        if (execution == null) {
            return Optional.empty();
        }
        if (execution.status() == QueryPlanExecutor.ResolutionStatus.CLARIFICATION
                || execution.status() == QueryPlanExecutor.ResolutionStatus.DATA_CONFLICT) {
            return Optional.empty();
        }
        boolean hasUnauthorized = execution.unauthorizedUserIds() != null && !execution.unauthorizedUserIds().isEmpty();
        if (hasUnauthorized) {
            return Optional.empty();
        }
        // Không làm phẳng kết quả nhiều đối tượng (vd danh sách nhân viên phòng ban) để tránh mất dữ kiện
        if (execution.matchingUserIds() != null && execution.matchingUserIds().size() > 1) {
            return Optional.empty();
        }

        String rawAnswer = execution.renderedAnswer() != null ? execution.renderedAnswer().trim() : "";
        boolean hasMatching = execution.matchingUserIds() != null && !execution.matchingUserIds().isEmpty();
        boolean isEmpty = !hasMatching || rawAnswer.isBlank();

        String resolvedTargetName = resolveTargetName(execution, targetName);
        String entityType = resolveEntityType(execution);
        Map<String, String> queryDims = extractQueryDimensions(execution);
        StructuredTemplateRenderer extractor = structuredTemplateRenderer != null
                ? structuredTemplateRenderer
                : new StructuredTemplateRenderer();
        Map<String, String> facts = extractor.extractFactMap(rawAnswer, resolvedTargetName, timeWindowLabel);

        int seed = rotationCounter.getAndIncrement();
        return composeFromStyleBuckets(userId, entityType, facts, queryDims, isEmpty, seed);
    }

    private static String resolveTargetName(QueryPlanExecutor.ExecutionResult execution, String explicitTargetName) {
        if (explicitTargetName != null && !explicitTargetName.isBlank()) {
            return explicitTargetName.trim();
        }
        if (execution != null && execution.plan() != null
                && execution.plan().subjectPipeline() != null
                && execution.plan().subjectPipeline().seed() != null) {
            String seedVal = execution.plan().subjectPipeline().seed().nameFilter();
            if (seedVal != null && !seedVal.isBlank()) {
                return seedVal.trim();
            }
        }
        return null;
    }

    /**
     * Ghép câu trả lời linh hoạt cho Offline từ {@link StyleBucketRegistry} trên RAM (hoặc fallback repo khi unit test),
     * dùng {@link CompiledTemplate} (0 regex) và trả kèm toàn bộ {@code usedPatternIds} để bộ đánh giá bác bỏ phạt chính xác.
     */
    public Optional<ComposedStyleResult> composeFromStyleBuckets(
            Long userId,
            String entityType,
            Map<String, String> facts,
            Map<String, String> queryDimensions,
            boolean isEmpty,
            int variantSeed) {
        if (styleBucketRegistry == null && patternRepository == null) {
            return Optional.empty();
        }
        String entity = (entityType != null && !entityType.isBlank())
                ? entityType.trim().toUpperCase(Locale.ROOT)
                : "USER";
        Map<String, String> safeFacts = facts != null ? facts : Collections.emptyMap();
        Map<String, String> baseDims = queryDimensions != null ? queryDimensions : Map.of();
        List<Long> usedIds = new ArrayList<>();

        try {
            if (isEmpty) {
                var emptyKey = new StyleBucketRegistry.BucketKey(
                        entity, StyleBucketRegistry.DataState.EMPTY_RESULT, StyleBucketRegistry.TemplatePart.EMPTY_BODY);
                Optional<PickedTemplate> emptyTpl = pickTemplate(userId, emptyKey, baseDims, "PIECE_EMPTY:" + entity, variantSeed);
                if (emptyTpl.isEmpty()) {
                    return Optional.empty();
                }
                Optional<String> filled = emptyTpl.get().compiled().fill(safeFacts);
                if (filled.isEmpty()) {
                    return Optional.empty();
                }
                recordUsed(userId, emptyKey, emptyTpl.get().patternId(), usedIds);
                return Optional.of(new ComposedStyleResult(filled.get(), List.copyOf(usedIds)));
            }

            if (safeFacts.isEmpty()) {
                return Optional.empty();
            }

            StringBuilder out = new StringBuilder();
            var introKey = new StyleBucketRegistry.BucketKey(
                    entity, StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.INTRO);
            Optional<PickedTemplate> introOpt = pickTemplate(userId, introKey, baseDims, "PIECE_INTRO:" + entity, variantSeed);
            if (introOpt.isPresent()) {
                Optional<String> introFilled = introOpt.get().compiled().fill(safeFacts);
                if (introFilled.isPresent()) {
                    out.append(introFilled.get()).append("\n");
                    recordUsed(userId, introKey, introOpt.get().patternId(), usedIds);
                }
            }

            int clauseCount = 0;
            boolean hasNonHeaderFacts = safeFacts.keySet().stream().anyMatch(k ->
                    !"TARGET_NAME".equals(k) && !"TIME_WINDOW".equals(k)
                            && !"db_facts".equals(k) && !"USER.fullName".equals(k));
            for (var entry : safeFacts.entrySet()) {
                String aspect = entry.getKey();
                if ("TARGET_NAME".equals(aspect) || "TIME_WINDOW".equals(aspect) || "db_facts".equals(aspect)) {
                    continue;
                }
                if ("USER.fullName".equals(aspect) && hasNonHeaderFacts) {
                    continue;
                }
                String clauseEntity = aspect.contains(".")
                        ? aspect.substring(0, aspect.indexOf('.')).trim().toUpperCase(Locale.ROOT)
                        : entity;
                var clauseKey = new StyleBucketRegistry.BucketKey(
                        clauseEntity, StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.CLAUSE);
                Map<String, String> clauseDims = new LinkedHashMap<>(baseDims);
                clauseDims.put("ASPECT", aspect);

                Optional<PickedTemplate> clauseOpt = pickTemplate(
                        userId, clauseKey, clauseDims, "PIECE_CLAUSE:" + aspect, variantSeed + clauseCount);
                if (clauseOpt.isEmpty()) {
                    // Zero-Fact-Loss: nếu thiếu khuôn cho bất kỳ dữ kiện thật nào -> fallback về canonicalReply
                    return Optional.empty();
                }
                Optional<String> clauseFilled = clauseOpt.get().compiled().fill(safeFacts);
                if (clauseFilled.isEmpty()) {
                    return Optional.empty();
                }
                String line = clauseFilled.get().trim();
                if (!line.startsWith("-") && !line.startsWith("•")) {
                    line = "- " + line;
                }
                out.append(line).append("\n");
                recordUsed(userId, clauseKey, clauseOpt.get().patternId(), usedIds);
                clauseCount++;
            }

            if (clauseCount == 0) {
                return Optional.empty();
            }

            var outroKey = new StyleBucketRegistry.BucketKey(
                    entity, StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.OUTRO);
            Optional<PickedTemplate> outroOpt = pickTemplate(userId, outroKey, baseDims, "PIECE_OUTRO:" + entity, variantSeed);
            if (outroOpt.isPresent()) {
                Optional<String> outroFilled = outroOpt.get().compiled().fill(safeFacts);
                if (outroFilled.isPresent()) {
                    out.append("\n").append(outroFilled.get());
                    recordUsed(userId, outroKey, outroOpt.get().patternId(), usedIds);
                }
            }

            String result = collapseBlankLines(out.toString()).trim();
            if (result.isBlank() || result.contains("{{")) {
                return Optional.empty();
            }
            return Optional.of(new ComposedStyleResult(result, List.copyOf(usedIds)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /**
     * Tương thích ngược với các caller chỉ cần {@code Optional<String>}.
     */
    public Optional<String> composeFromLearnedPieces(
            String entityType,
            Map<String, String> facts,
            boolean isEmpty,
            int variantSeed) {
        return composeFromStyleBuckets(null, entityType, facts, Map.of(), isEmpty, variantSeed)
                .map(ComposedStyleResult::reply);
    }

    private record PickedTemplate(Long patternId, CompiledTemplate compiled) {}

    private Optional<PickedTemplate> pickTemplate(
            Long userId,
            StyleBucketRegistry.BucketKey bucketKey,
            Map<String, String> queryDims,
            String legacySignature,
            int seed) {
        // Ưu tiên 1: tra cứu O(1) trên RAM StyleBucketRegistry (0 SQL, 0 regex)
        if (styleBucketRegistry != null) {
            Long lastUsed = userId != null ? lastUsedPatternByUserBucket.get(userBucketKey(userId, bucketKey)) : null;
            Optional<StyleBucketRegistry.StyleVariant> hit =
                    styleBucketRegistry.selectBestVariant(bucketKey, queryDims, lastUsed, seed);
            if (hit.isPresent()) {
                return Optional.of(new PickedTemplate(hit.get().patternId(), hit.get().compiled()));
            }
        }

        // Fallback tương thích ngược khi chưa inject StyleBucketRegistry (ví dụ unit test chỉ mock repository)
        if (patternRepository != null) {
            String bucketSig = StyleBucketRegistry.formatSignature(bucketKey, queryDims);
            Optional<PickedTemplate> byBucketSig = pickFromRepository(bucketSig, seed);
            if (byBucketSig.isPresent()) {
                return byBucketSig;
            }
            if (!queryDims.isEmpty()) {
                Optional<PickedTemplate> byGenericBucketSig =
                        pickFromRepository(StyleBucketRegistry.formatSignature(bucketKey, Map.of()), seed);
                if (byGenericBucketSig.isPresent()) {
                    return byGenericBucketSig;
                }
            }
            if (legacySignature != null && !legacySignature.isBlank()) {
                return pickFromRepository(legacySignature, seed);
            }
        }
        return Optional.empty();
    }

    private Optional<PickedTemplate> pickFromRepository(String signature, int seed) {
        List<ChatbotResponsePattern> list =
                patternRepository.findBySituationSignatureAndIsVerifiedTrueAndIsActiveTrueOrderByQualityScoreDesc(signature);
        if (list == null || list.isEmpty()) {
            return Optional.empty();
        }
        int pool = Math.min(list.size(), 3);
        int idx = Math.floorMod(seed, pool);
        ChatbotResponsePattern chosen = list.get(idx);
        if (chosen == null || chosen.getTemplateText() == null) {
            return Optional.empty();
        }
        CompiledTemplate compiled = CompiledTemplate.compile(chosen.getTemplateText());
        return compiled.isMalformed()
                ? Optional.empty()
                : Optional.of(new PickedTemplate(chosen.getId(), compiled));
    }

    private void recordUsed(Long userId, StyleBucketRegistry.BucketKey bucketKey, Long patternId, List<Long> usedIds) {
        if (patternId != null) {
            usedIds.add(patternId);
            if (userId != null) {
                lastUsedPatternByUserBucket.put(userBucketKey(userId, bucketKey), patternId);
            }
        }
    }

    private static String userBucketKey(Long userId, StyleBucketRegistry.BucketKey bucketKey) {
        return userId + "::" + bucketKey.entity() + ":" + bucketKey.state() + ":" + bucketKey.part();
    }

    private static String resolveEntityType(QueryPlanExecutor.ExecutionResult execution) {
        if (execution.plan() != null && execution.plan().projections() != null) {
            for (ProjectionClause p : execution.plan().projections()) {
                if (p != null && p.attribute() != null && p.attribute().getRootEntity() != null) {
                    EntityType root = p.attribute().getRootEntity();
                    if (root != EntityType.USER) {
                        return root.name();
                    }
                }
            }
        }
        return "USER";
    }

    private static Map<String, String> extractQueryDimensions(QueryPlanExecutor.ExecutionResult execution) {
        Map<String, String> dims = new LinkedHashMap<>();
        if (execution.plan() != null) {
            if (execution.plan().quantifier() != null) {
                dims.put("QUANTIFIER", execution.plan().quantifier().name());
            }
            if (execution.plan().projections() != null && !execution.plan().projections().isEmpty()) {
                ProjectionClause first = execution.plan().projections().get(0);
                if (first != null && first.queryOp() != null) {
                    dims.put("OP", first.queryOp().name());
                }
            }
        }
        return dims;
    }

    private static String collapseBlankLines(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        int consecutiveNewlines = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                consecutiveNewlines++;
                if (consecutiveNewlines <= 2) {
                    sb.append(c);
                }
            } else {
                consecutiveNewlines = 0;
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private String fillTemplate(String template, CanonicalTurnBundle bundle) {
        if (template == null || template.isBlank()) {
            return null;
        }
        String out = template;
        String dbFacts = String.join("\n\n", bundle.databaseFactBlocks());
        String policyFacts = String.join("\n\n", bundle.policyChunkBlocks());
        String actionReply = (bundle.actionEnvelope() != null && bundle.actionEnvelope().offlineFallbackText() != null)
                ? bundle.actionEnvelope().offlineFallbackText()
                : "";
        out = out.replace("{{db_facts}}", dbFacts);
        out = out.replace("{{policy_facts}}", policyFacts);
        out = out.replace("{{action_reply}}", actionReply);
        return collapseBlankLines(out).trim();
    }
}
