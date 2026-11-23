package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.model.ChatbotExemplar;
import com.attendance.module.chatbot.repository.ChatbotExemplarRepository;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Học chuỗi công thức gọi Tool (Tool-Recipe Distillation) từ các lượt Online thành công.
 * Chỉ lưu mẫu đã ẩn danh PII vào {@code chatbot_exemplars} với {@code recipe_type = 'TOOL_RECIPE'};
 * tự động nâng cấp lên {@code is_verified = true} khi đạt ngưỡng usageCount >= 3 và negativeFeedback == 0.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ToolRecipeDistiller {

    static final int AUTO_VERIFY_THRESHOLD = 3;

    private final PrivacyEntityScrubber scrubber;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private ChatbotExemplarRepository exemplarRepository;

    @Autowired(required = false)
    private EmbeddingClientFactory embeddingClientFactory;

    @Transactional
    public void distill(String rawQuery, List<ToolCall> toolCalls, String situationSignature) {
        if (exemplarRepository == null || rawQuery == null || rawQuery.isBlank()
                || toolCalls == null || toolCalls.isEmpty()) {
            return;
        }
        try {
            String normalizedPattern = scrubber.scrubToPattern(rawQuery);
            if (normalizedPattern.isBlank() || scrubber.containsRawPii(normalizedPattern)) {
                return;
            }
            List<Map<String, Object>> scrubbedCalls = new ArrayList<>();
            for (ToolCall tc : toolCalls) {
                Map<String, Object> scrubbedArgs = new LinkedHashMap<>();
                if (tc.arguments() != null) {
                    tc.arguments().forEach((k, v) -> scrubbedArgs.put(k,
                            v instanceof String sv ? scrubber.scrubToPattern(sv) : v));
                }
                scrubbedCalls.add(Map.of("tool", tc.name(), "args", scrubbedArgs));
            }
            String recipeJson = objectMapper.writeValueAsString(scrubbedCalls);

            Optional<ChatbotExemplar> existingOpt =
                    exemplarRepository.findFirstByNaturalQueryAndIsActiveTrue(normalizedPattern);
            if (existingOpt.isPresent()) {
                ChatbotExemplar ex = existingOpt.get();
                int nextUsage = (ex.getUsageCount() != null ? ex.getUsageCount() : 0) + 1;
                int nextPos = (ex.getPositiveFeedback() != null ? ex.getPositiveFeedback() : 0) + 1;
                int neg = ex.getNegativeFeedback() != null ? ex.getNegativeFeedback() : 0;
                ex.setUsageCount(nextUsage);
                ex.setPositiveFeedback(nextPos);
                ex.setRecipeType("TOOL_RECIPE");
                ex.setToolRecipeJson(recipeJson);
                if (nextUsage >= AUTO_VERIFY_THRESHOLD && neg == 0) {
                    ex.setIsVerified(true);
                }
                exemplarRepository.save(ex);
                return;
            }

            EmbeddingClient client = embeddingClientFactory != null ? embeddingClientFactory.getClient() : null;
            if (client == null || !client.isAvailable()) {
                return;
            }
            float[] vector = client.embedQuery(normalizedPattern);
            if (vector == null || vector.length == 0) {
                return;
            }

            ChatbotExemplar created = ChatbotExemplar.builder()
                    .naturalQuery(normalizedPattern)
                    .normalizedPattern(normalizedPattern)
                    .domain("TOOL_RECIPE")
                    .intentLabel(situationSignature != null ? situationSignature : "ONLINE_RECIPE")
                    .recipeType("TOOL_RECIPE")
                    .queryPlanJson("{}")
                    .toolRecipeJson(recipeJson)
                    .embeddingProvider(client.getProviderName())
                    .embeddingDimension(client.getDimension())
                    .embeddingVector(vector)
                    .usageCount(1)
                    .positiveFeedback(1)
                    .negativeFeedback(0)
                    .isVerified(false)
                    .isActive(true)
                    .build();
            exemplarRepository.save(created);
            log.debug("[SELF_LEARNING] Distilled candidate ToolRecipe for pattern='{}'", normalizedPattern);
        } catch (Exception e) {
            log.debug("[SELF_LEARNING] Bỏ qua distill ToolRecipe do lỗi: {}", e.getMessage());
        }
    }

    @Transactional
    public void recordNegativeFeedback(Long exemplarId) {
        if (exemplarRepository == null || exemplarId == null) {
            return;
        }
        exemplarRepository.findById(exemplarId).ifPresent(ex -> {
            int neg = (ex.getNegativeFeedback() != null ? ex.getNegativeFeedback() : 0) + 1;
            ex.setNegativeFeedback(neg);
            ex.setIsVerified(false);
            exemplarRepository.save(ex);
        });
    }
}
