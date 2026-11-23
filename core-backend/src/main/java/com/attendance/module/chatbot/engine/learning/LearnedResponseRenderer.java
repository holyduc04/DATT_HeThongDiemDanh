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
