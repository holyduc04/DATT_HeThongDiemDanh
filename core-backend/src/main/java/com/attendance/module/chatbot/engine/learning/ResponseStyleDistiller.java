package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.model.ChatbotResponsePattern;
import com.attendance.module.chatbot.repository.ChatbotResponsePatternRepository;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Học khuôn diễn đạt câu trả lời từ Model (Response Style Distillation).
 * Chỉ trích xuất khuôn mẫu trừu tượng (không chứa dữ kiện sống / PII) khi Model giữ đủ dữ kiện của CanonicalTurnBundle.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ResponseStyleDistiller {

    static final int AUTO_VERIFY_THRESHOLD = 3;

    private final PrivacyEntityScrubber scrubber;

    @Autowired(required = false)
    private ChatbotResponsePatternRepository patternRepository;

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
        if (patternRepository == null || spec == null
                || outcome == StructuredTemplateRenderer.RenderOutcome.BYPASSED_SAFETY) {
            return;
        }
        String entity = (entityType != null && !entityType.isBlank()) ? entityType.trim().toUpperCase() : "USER";

        // 1. Tách lưu từng mảnh có dữ liệu: intro, từng clause theo aspect, outro
        if (spec.hasDataTemplate() != null && outcome != StructuredTemplateRenderer.RenderOutcome.EMPTY_RESULT) {
            var h = spec.hasDataTemplate();
            savePiece("PIECE_INTRO:" + entity, h.intro(), "{{USER.fullName}}");
            for (var entry : h.clauses().entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank()) {
                    savePiece("PIECE_CLAUSE:" + entry.getKey().trim(), entry.getValue(), "{{" + entry.getKey().trim() + "}}");
                }
            }
            savePiece("PIECE_OUTRO:" + entity, h.outro(), "");
        }

        // 2. Lưu mảnh báo không có dữ liệu (nhóm B1 - EMPTY_RESULT)
        if (spec.noDataTemplate() != null && spec.noDataTemplate().isUsable()) {
            String emptyPiece = spec.noDataTemplate().emptyText();
            if (spec.noDataTemplate().suggestion() != null && !spec.noDataTemplate().suggestion().isBlank()) {
                emptyPiece = emptyPiece + "\n\n" + spec.noDataTemplate().suggestion();
            }
            savePiece("PIECE_EMPTY:" + entity, emptyPiece, "{{TARGET_NAME}}");
        }
    }

    private void savePiece(String signature, String rawText, String requiredPlaceholder) {
        if (rawText == null || rawText.isBlank()) return;
        String scrubbed = scrubber.scrubToPattern(rawText.trim());
        if (scrubbed == null || scrubbed.isBlank() || scrubber.containsRawPii(scrubbed)) {
            return;
        }
        try {
            Optional<ChatbotResponsePattern> existingOpt =
                    patternRepository.findFirstBySituationSignatureAndTemplateTextAndIsActiveTrue(signature, scrubbed);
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
            patternRepository.save(ChatbotResponsePattern.builder()
                    .situationSignature(signature)
                    .templateText(scrubbed)
                    .requiredPlaceholders(requiredPlaceholder != null ? requiredPlaceholder : "")
                    .usageCount(1)
                    .positiveFeedback(1)
                    .negativeFeedback(0)
                    .qualityScore(1.0)
                    .isVerified(false)
                    .isActive(true)
                    .build());
        } catch (Exception e) {
            log.debug("[SELF_LEARNING] Bỏ qua lưu mảnh '{}' do lỗi: {}", signature, e.getMessage());
        }
    }

    @Transactional
    public void recordNegativeFeedback(Long patternId) {
        if (patternRepository == null || patternId == null) {
            return;
        }
        patternRepository.findById(patternId).ifPresent(p -> {
            int neg = (p.getNegativeFeedback() != null ? p.getNegativeFeedback() : 0) + 1;
            int pos = p.getPositiveFeedback() != null ? p.getPositiveFeedback() : 1;
            p.setNegativeFeedback(neg);
            p.setQualityScore(computeQualityScore(pos, neg));
            p.setIsVerified(false);
            patternRepository.save(p);
        });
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

    private static double computeQualityScore(int pos, int neg) {
        return (double) (pos + 1) / (double) (pos + neg + 2);
    }
}
