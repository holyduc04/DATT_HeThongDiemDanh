package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.model.ChatbotResponsePattern;
import com.attendance.module.chatbot.repository.ChatbotResponsePatternRepository;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Kết xuất câu trả lời từ {@link CanonicalTurnBundle} sử dụng khuôn diễn đạt đã học và đã xác minh
 * ({@code is_verified = true}). Luôn đổ 100% dữ kiện thật từ Core; fallback về {@code bundle.canonicalReply()}
 * nếu chưa có khuôn phù hợp.
 */
@Slf4j
@Component
public class LearnedResponseRenderer {

    public record RenderedResult(String reply, Long usedPatternId) {}

    private final ChatbotResponsePatternRepository patternRepository;

    @Autowired
    public LearnedResponseRenderer(@Autowired(required = false) ChatbotResponsePatternRepository patternRepository) {
        this.patternRepository = patternRepository;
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
     * Ghép câu trả lời linh hoạt cho Offline từ các mảnh ý đã học và đã xác minh ({@code PIECE_INTRO},
     * {@code PIECE_CLAUSE:<aspect>}, {@code PIECE_OUTRO}, {@code PIECE_EMPTY}), xoay vòng biến thể theo {@code variantSeed}.
     */
    public Optional<String> composeFromLearnedPieces(
            String entityType,
            java.util.Map<String, String> facts,
            boolean isEmpty,
            int variantSeed) {
        if (patternRepository == null) {
            return Optional.empty();
        }
        String entity = (entityType != null && !entityType.isBlank()) ? entityType.trim().toUpperCase() : "USER";
        java.util.Map<String, String> safeFacts = facts != null ? facts : java.util.Collections.emptyMap();

        try {
            if (isEmpty) {
                Optional<String> emptyTpl = pickVerifiedVariant("PIECE_EMPTY:" + entity, variantSeed);
                if (emptyTpl.isEmpty()) return Optional.empty();
                String rendered = replaceVars(emptyTpl.get(), safeFacts);
                return (rendered != null && !rendered.contains("{{")) ? Optional.of(rendered) : Optional.empty();
            }

            if (safeFacts.isEmpty()) {
                return Optional.empty();
            }
            StringBuilder out = new StringBuilder();
            Optional<String> introOpt = pickVerifiedVariant("PIECE_INTRO:" + entity, variantSeed);
            if (introOpt.isPresent()) {
                String intro = replaceVars(introOpt.get(), safeFacts);
                if (intro != null && !intro.contains("{{")) {
                    out.append(intro.trim()).append("\n");
                }
            }

            int clauseCount = 0;
            for (var entry : safeFacts.entrySet()) {
                String aspect = entry.getKey();
                if ("TARGET_NAME".equals(aspect) || "TIME_WINDOW".equals(aspect) || "db_facts".equals(aspect)) {
                    continue;
                }
                Optional<String> clauseOpt = pickVerifiedVariant("PIECE_CLAUSE:" + aspect, variantSeed + clauseCount);
                if (clauseOpt.isPresent()) {
                    String clause = replaceVars(clauseOpt.get(), safeFacts);
                    if (clause != null && !clause.contains("{{")) {
                        String line = clause.trim();
                        if (!line.startsWith("-") && !line.startsWith("•")) {
                            line = "- " + line;
                        }
                        out.append(line).append("\n");
                        clauseCount++;
                    }
                }
            }
            if (clauseCount == 0) {
                return Optional.empty();
            }

            Optional<String> outroOpt = pickVerifiedVariant("PIECE_OUTRO:" + entity, variantSeed);
            if (outroOpt.isPresent()) {
                String outro = replaceVars(outroOpt.get(), safeFacts);
                if (outro != null && !outro.contains("{{")) {
                    out.append("\n").append(outro.trim());
                }
            }
            String result = out.toString().replaceAll("\\n{3,}", "\n\n").trim();
            return (!result.isBlank() && !result.contains("{{")) ? Optional.of(result) : Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private Optional<String> pickVerifiedVariant(String signature, int seed) {
        List<ChatbotResponsePattern> list =
                patternRepository.findBySituationSignatureAndIsVerifiedTrueAndIsActiveTrueOrderByQualityScoreDesc(signature);
        if (list == null || list.isEmpty()) {
            return Optional.empty();
        }
        int pool = Math.min(list.size(), 3);
        int idx = Math.floorMod(seed, pool);
        return Optional.ofNullable(list.get(idx).getTemplateText());
    }

    private String replaceVars(String template, java.util.Map<String, String> vars) {
        if (template == null) return null;
        String out = template;
        for (var e : vars.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                out = out.replace("{{" + e.getKey() + "}}", e.getValue());
            }
        }
        return out;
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
        return out.replaceAll("\\n{3,}", "\n\n").trim();
    }
}
