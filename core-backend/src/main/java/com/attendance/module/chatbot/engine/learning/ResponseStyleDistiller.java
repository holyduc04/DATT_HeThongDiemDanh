package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.model.ChatbotResponsePattern;
import com.attendance.module.chatbot.repository.ChatbotResponsePatternRepository;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Học khuôn diễn đạt câu trả lời từ Model (Response Style Distillation).
 * Chỉ trích xuất khuôn mẫu trừu tượng (không chứa dữ kiện sống / PII), lưu theo khóa
 * {@code BUCKET:<ENTITY>:<STATE>:<PART>|ASPECT=...|...} và đồng bộ nóng (Write-Through) vào {@link StyleBucketRegistry}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ResponseStyleDistiller {

    static final int AUTO_VERIFY_THRESHOLD = 3;
    static final int CLEAN_SINGLE_PASS_VERIFY_THRESHOLD = 1;
    static final int DEACTIVATE_NEGATIVE_THRESHOLD = 3;
    static final double DEACTIVATE_QUALITY_THRESHOLD = 0.5;

    private final PrivacyEntityScrubber scrubber;

    @Autowired(required = false)
    private ChatbotResponsePatternRepository patternRepository;

    @Autowired(required = false)
    private StyleBucketRegistry styleBucketRegistry;

    @Transactional
    public void distill(CanonicalTurnBundle bundle, String modelReply) {
        if (patternRepository == null || bundle == null || !bundle.hasDataOrPolicyOrAction()
                || modelReply == null || modelReply.isBlank()) {
            return;
        }
        String signature = bundle.situationSignature();
        if (signature == null || signature.isBlank() || "EMPTY".equals(signature)) {
            return;
        }

        // Trích xuất khung mở đầu & kết thúc của Model quanh các khối dữ kiện chuẩn (không giữ nguyên PII)
        String template = buildAbstractTemplate(bundle, modelReply);
        if (template == null || template.isBlank() || scrubber.containsRawPii(template)) {
            return;
        }

        List<String> placeholders = new ArrayList<>();
        if (template.contains("{{db_facts}}")) placeholders.add("{{db_facts}}");
        if (template.contains("{{policy_facts}}")) placeholders.add("{{policy_facts}}");
        if (template.contains("{{action_reply}}")) placeholders.add("{{action_reply}}");
        if (placeholders.isEmpty()) {
            return;
        }

        try {
            Optional<ChatbotResponsePattern> existingOpt =
                    patternRepository.findFirstBySituationSignatureAndTemplateTextAndIsActiveTrue(signature, template);
            if (existingOpt.isPresent()) {
                ChatbotResponsePattern p = existingOpt.get();
                int nextUsage = (p.getUsageCount() != null ? p.getUsageCount() : 0) + 1;
                int nextPos = (p.getPositiveFeedback() != null ? p.getPositiveFeedback() : 0) + 1;
                int neg = p.getNegativeFeedback() != null ? p.getNegativeFeedback() : 0;
                p.setUsageCount(nextUsage);
                p.setPositiveFeedback(nextPos);
                p.setQualityScore(computeQualityScore(nextPos, neg));
                if (nextUsage >= AUTO_VERIFY_THRESHOLD && neg == 0) {
                    p.setIsVerified(true);
                }
                patternRepository.save(p);
                return;
            }

            ChatbotResponsePattern created = ChatbotResponsePattern.builder()
                    .situationSignature(signature)
                    .templateText(template)
                    .requiredPlaceholders(String.join(",", placeholders))
                    .usageCount(1)
                    .positiveFeedback(1)
                    .negativeFeedback(0)
                    .qualityScore(1.0)
                    .isVerified(false)
                    .isActive(true)
                    .build();
            patternRepository.save(created);
            log.debug("[SELF_LEARNING] Distilled candidate ResponsePattern for signature='{}'", signature);
        } catch (Exception e) {
            log.debug("[SELF_LEARNING] Bỏ qua distill ResponsePattern do lỗi: {}", e.getMessage());
        }
    }

    @Transactional
    public void distillStructuredTemplate(
            String entityType,
            StructuredTemplateRenderer.RenderOutcome outcome,
            ResponseTemplateSpec spec) {
        distillStructuredTemplate(entityType, outcome, spec, Map.of());
    }

    @Transactional
    public void distillStructuredTemplate(
            String entityType,
            StructuredTemplateRenderer.RenderOutcome outcome,
            ResponseTemplateSpec spec,
            Map<String, String> extraDimensions) {
        if ((patternRepository == null && styleBucketRegistry == null) || spec == null
                || outcome == StructuredTemplateRenderer.RenderOutcome.BYPASSED_SAFETY) {
            return;
        }
        String entity = (entityType != null && !entityType.isBlank())
                ? entityType.trim().toUpperCase(Locale.ROOT)
                : "USER";
        Map<String, String> baseDims = extraDimensions != null ? extraDimensions : Map.of();

        // 1. Tách lưu từng mảnh có dữ liệu theo khóa BUCKET:<ENTITY>:HAS_DATA:<PART>
        if (spec.hasDataTemplate() != null && outcome != StructuredTemplateRenderer.RenderOutcome.EMPTY_RESULT) {
            var h = spec.hasDataTemplate();
            saveBucketPiece(
                    new StyleBucketRegistry.BucketKey(entity, StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.INTRO),
                    baseDims,
                    h.intro(),
                    "{{USER.fullName}}",
                    CLEAN_SINGLE_PASS_VERIFY_THRESHOLD
            );
            for (var entry : h.clauses().entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank()) {
                    String aspect = entry.getKey().trim();
                    String clauseEntity = aspect.contains(".")
                            ? aspect.substring(0, aspect.indexOf('.')).trim().toUpperCase(Locale.ROOT)
                            : entity;
                    Map<String, String> clauseDims = new LinkedHashMap<>(baseDims);
                    clauseDims.put("ASPECT", aspect);
                    saveBucketPiece(
                            new StyleBucketRegistry.BucketKey(clauseEntity, StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.CLAUSE),
                            clauseDims,
                            entry.getValue(),
                            "{{" + aspect + "}}",
                            CLEAN_SINGLE_PASS_VERIFY_THRESHOLD
                    );
                }
            }
            saveBucketPiece(
                    new StyleBucketRegistry.BucketKey(entity, StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.OUTRO),
                    baseDims,
                    h.outro(),
                    "",
                    CLEAN_SINGLE_PASS_VERIFY_THRESHOLD
            );
        }

        // 2. Lưu mảnh báo không có dữ liệu (nhóm B1 - EMPTY_RESULT)
        if (spec.noDataTemplate() != null && spec.noDataTemplate().isUsable()) {
            String emptyPiece = spec.noDataTemplate().emptyText();
            if (spec.noDataTemplate().suggestion() != null && !spec.noDataTemplate().suggestion().isBlank()) {
                emptyPiece = emptyPiece + "\n\n" + spec.noDataTemplate().suggestion();
            }
            saveBucketPiece(
                    new StyleBucketRegistry.BucketKey(entity, StyleBucketRegistry.DataState.EMPTY_RESULT, StyleBucketRegistry.TemplatePart.EMPTY_BODY),
                    baseDims,
                    emptyPiece,
                    "{{TARGET_NAME}}",
                    CLEAN_SINGLE_PASS_VERIFY_THRESHOLD
            );
        }
    }

    private void saveBucketPiece(
            StyleBucketRegistry.BucketKey bucketKey,
            Map<String, String> dimensions,
            String rawText,
            String requiredPlaceholder,
            int verifyThreshold) {
        if (rawText == null || rawText.isBlank()) return;
        String scrubbed = scrubber.scrubToPattern(rawText.trim());
        if (scrubbed == null || scrubbed.isBlank() || scrubber.containsRawPii(scrubbed)) {
            return;
        }
        // Kiểm tra biên dịch CompiledTemplate ngay trước khi lưu để đảm bảo 0% khuôn hỏng
        if (CompiledTemplate.compile(scrubbed).isMalformed()) {
            return;
        }
        String signature = StyleBucketRegistry.formatSignature(bucketKey, dimensions);
        try {
            if (patternRepository == null) {
                if (styleBucketRegistry != null) {
                    styleBucketRegistry.upsert(bucketKey, dimensions, null, scrubbed, 1.0, verifyThreshold <= 1);
                }
                return;
            }
            Optional<ChatbotResponsePattern> existingOpt =
                    patternRepository.findFirstBySituationSignatureAndTemplateTextAndIsActiveTrue(signature, scrubbed);
            ChatbotResponsePattern saved;
            if (existingOpt.isPresent()) {
                ChatbotResponsePattern p = existingOpt.get();
                int nextUsage = (p.getUsageCount() != null ? p.getUsageCount() : 0) + 1;
                int nextPos = (p.getPositiveFeedback() != null ? p.getPositiveFeedback() : 0) + 1;
                int neg = p.getNegativeFeedback() != null ? p.getNegativeFeedback() : 0;
                p.setUsageCount(nextUsage);
                p.setPositiveFeedback(nextPos);
                p.setQualityScore(computeQualityScore(nextPos, neg));
                if (nextUsage >= verifyThreshold && neg == 0) {
                    p.setIsVerified(true);
                }
                saved = patternRepository.save(p);
            } else {
                boolean autoVerifyNow = verifyThreshold <= 1;
                saved = patternRepository.save(ChatbotResponsePattern.builder()
                        .situationSignature(signature)
                        .templateText(scrubbed)
                        .requiredPlaceholders(requiredPlaceholder != null ? requiredPlaceholder : "")
                        .usageCount(1)
                        .positiveFeedback(1)
                        .negativeFeedback(0)
                        .qualityScore(1.0)
                        .isVerified(autoVerifyNow)
                        .isActive(true)
                        .build());
            }
            // Write-Through ngay lên StyleBucketRegistry trên RAM
            if (styleBucketRegistry != null && saved != null) {
                styleBucketRegistry.upsertFromEntity(saved);
            }
        } catch (Exception e) {
            log.debug("[SELF_LEARNING] Bỏ qua lưu mảnh '{}' do lỗi: {}", signature, e.getMessage());
        }
    }

    @Transactional
    public void recordNegativeFeedback(Long patternId) {
        if (patternId == null) {
            return;
        }
        if (patternRepository == null) {
            if (styleBucketRegistry != null) {
                styleBucketRegistry.penalizeOrEvict(patternId, 0.25, false, false);
            }
            return;
        }
        patternRepository.findById(patternId).ifPresent(p -> {
            int neg = (p.getNegativeFeedback() != null ? p.getNegativeFeedback() : 0) + 1;
            int pos = p.getPositiveFeedback() != null ? p.getPositiveFeedback() : 1;
            double score = computeQualityScore(pos, neg);
            p.setNegativeFeedback(neg);
            p.setQualityScore(score);
            p.setIsVerified(false);
            boolean keepActive = neg < DEACTIVATE_NEGATIVE_THRESHOLD && score >= DEACTIVATE_QUALITY_THRESHOLD;
            p.setIsActive(keepActive);
            patternRepository.save(p);
            if (styleBucketRegistry != null) {
                styleBucketRegistry.penalizeOrEvict(patternId, score, false, keepActive);
            }
        });
    }

    @Transactional
    public void recordNegativeFeedbackAll(Collection<Long> patternIds) {
        if (patternIds == null || patternIds.isEmpty()) {
            return;
        }
        for (Long id : patternIds) {
            recordNegativeFeedback(id);
        }
    }

    private String buildAbstractTemplate(CanonicalTurnBundle bundle, String modelReply) {
        String trimmed = modelReply.trim();
        String[] lines = trimmed.split("\\r?\\n");
        String opener = lines.length > 0 && lines[0].length() <= 100 && !scrubber.containsRawPii(lines[0])
                ? extractSafeGreeting(lines[0])
                : null;
        String closer = lines.length > 1 && lines[lines.length - 1].length() <= 120
                && !scrubber.containsRawPii(lines[lines.length - 1])
                ? extractSafeCloser(lines[lines.length - 1])
                : null;

        StringBuilder tpl = new StringBuilder();
        if (opener != null) {
            tpl.append(opener).append("\n\n");
        }
        boolean hasDb = !bundle.databaseFactBlocks().isEmpty();
        boolean hasPolicy = !bundle.policyChunkBlocks().isEmpty();
        boolean hasAction = bundle.actionEnvelope() != null
                && bundle.actionEnvelope().offlineFallbackText() != null
                && !bundle.actionEnvelope().offlineFallbackText().isBlank();

        if (hasAction) {
            tpl.append("{{action_reply}}");
        }
        if (hasDb) {
            if (tpl.length() > 0 && !tpl.toString().endsWith("\n\n")) tpl.append("\n\n");
            tpl.append("{{db_facts}}");
        }
        if (hasPolicy) {
            if (tpl.length() > 0 && !tpl.toString().endsWith("\n\n")) tpl.append("\n\n");
            tpl.append("{{policy_facts}}");
        }
        if (closer != null) {
            tpl.append("\n\n").append(closer);
        }
        String result = tpl.toString().trim();
        return result.isBlank() ? null : result;
    }

    private String extractSafeGreeting(String firstLine) {
        String lower = firstLine.toLowerCase();
        if (lower.startsWith("chào bạn") || lower.startsWith("dưới đây là") || lower.startsWith("theo dữ liệu")) {
            return scrubber.scrubToPattern(firstLine);
        }
        return null;
    }

    private String extractSafeCloser(String lastLine) {
        String lower = lastLine.toLowerCase();
        if (lower.contains("cần hỗ trợ thêm") || lower.contains("nhắn cho mình") || lower.contains("liên hệ")) {
            return scrubber.scrubToPattern(lastLine);
        }
        return null;
    }

    /**
     * Công thức phạt nặng khi bị bác bỏ: {@code pos / (pos + 3.0 * neg)}.
     * Chỉ 1 lần bác bỏ trên mẫu mới ({@code pos=1, neg=1}) kéo điểm xuống 0.25 và loại ngay khỏi vòng chọn.
     */
    public static double computeQualityScore(int pos, int neg) {
        double denom = pos + 3.0 * neg;
        if (denom <= 0.0) {
            return 0.0;
        }
        return (double) pos / denom;
    }
}
