package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.engine.ast.StructuredQueryPlan;
import com.attendance.module.chatbot.engine.compiler.StructuredQueryPlanDecoder;
import com.attendance.module.chatbot.engine.tool.StructuredQueryTool;
import com.attendance.module.chatbot.model.ChatbotExemplar;
import com.attendance.module.chatbot.repository.ChatbotExemplarRepository;
import com.attendance.module.chatbot.service.ChatbotExemplarService;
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
 * Học chuỗi công thức gọi Tool (Tool-Recipe Distillation) từ các lượt Online thành công:
 * - Khi chưng cất {@code execute_structured_query}, dựng và lưu luôn {@code queryPlanJson} chuẩn
 *   từ tham số trục dọc ({@code entity}, {@code origin}, {@code aspects}, {@code queryOp}, {@code timeScope})
 *   để {@code QueryPlanExecutor}/{@code SemanticConditionCompiler} thực thi trực tiếp Offline.
 * - Với mẫu Online Single-Pass sạch ({@code HAS_DATA}/{@code EMPTY_RESULT}, {@code unauthorized == 0}):
 *   tự xác minh ngay ({@value #CLEAN_SINGLE_PASS_VERIFY_THRESHOLD}) và Write-Through lên RAM Index 2 tầng.
 * - Khi bị bác bỏ: phạt theo công thức {@code pos / (pos + 3 * neg)}, tắt {@code is_verified = false}
 *   và xóa khỏi RAM Index ngay lập tức.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ToolRecipeDistiller {

    static final int AUTO_VERIFY_THRESHOLD = 3;
    static final int CLEAN_SINGLE_PASS_VERIFY_THRESHOLD = 1;
    static final int DEACTIVATE_NEGATIVE_THRESHOLD = 3;
    static final double DEACTIVATE_QUALITY_THRESHOLD = 0.5;

    private final PrivacyEntityScrubber scrubber;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private ChatbotExemplarRepository exemplarRepository;

    @Autowired(required = false)
    private EmbeddingClientFactory embeddingClientFactory;

    @Autowired(required = false)
    private StructuredQueryPlanDecoder planDecoder;

    @Autowired(required = false)
    private ChatbotExemplarService chatbotExemplarService;

    @Transactional
    public void distill(String rawQuery, List<ToolCall> toolCalls, String situationSignature) {
        distill(rawQuery, toolCalls, situationSignature, false);
    }

    @Transactional
    public void distill(String rawQuery, List<ToolCall> toolCalls, String situationSignature, boolean cleanSinglePass) {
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
                    tc.arguments().forEach((k, v) -> {
                        if ("responseTemplate".equals(k)) {
                            return; // Văn phong lưu riêng ở StyleBucketRegistry / chatbot_response_patterns
                        }
                        scrubbedArgs.put(k, v instanceof String sv ? scrubber.scrubToPattern(sv) : v);
                    });
                }
                scrubbedCalls.add(Map.of("tool", tc.name(), "args", scrubbedArgs));
            }
            String recipeJson = objectMapper.writeValueAsString(scrubbedCalls);
            String queryPlanJson = extractStructuredQueryPlanJson(toolCalls, normalizedPattern);
            int verifyThreshold = cleanSinglePass ? CLEAN_SINGLE_PASS_VERIFY_THRESHOLD : AUTO_VERIFY_THRESHOLD;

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
                if (queryPlanJson != null && !"{}".equals(queryPlanJson)) {
                    ex.setQueryPlanJson(queryPlanJson);
                }
                if (nextUsage >= verifyThreshold && neg == 0) {
                    ex.setIsVerified(true);
                }
                ChatbotExemplar saved = exemplarRepository.save(ex);
                syncToMemoryIndex(saved != null ? saved : ex);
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

            boolean autoVerifyNow = verifyThreshold <= 1;
            ChatbotExemplar created = ChatbotExemplar.builder()
                    .naturalQuery(normalizedPattern)
                    .normalizedPattern(normalizedPattern)
                    .domain(resolveDomainFromCalls(toolCalls))
                    .intentLabel(situationSignature != null ? situationSignature : "ONLINE_RECIPE")
                    .recipeType("TOOL_RECIPE")
                    .queryPlanJson(queryPlanJson != null ? queryPlanJson : "{}")
                    .toolRecipeJson(recipeJson)
                    .embeddingProvider(client.getProviderName())
                    .embeddingDimension(client.getDimension())
                    .embeddingVector(vector)
                    .usageCount(1)
                    .positiveFeedback(1)
                    .negativeFeedback(0)
                    .isVerified(autoVerifyNow)
                    .isActive(true)
                    .build();
            ChatbotExemplar saved = exemplarRepository.save(created);
            syncToMemoryIndex(saved != null ? saved : created);
            log.debug("[SELF_LEARNING] Distilled ToolRecipe for pattern='{}' (verified={}, hasPlan={})",
                    normalizedPattern, autoVerifyNow, queryPlanJson != null && !"{}".equals(queryPlanJson));
        } catch (Exception e) {
            log.debug("[SELF_LEARNING] Bỏ qua distill ToolRecipe do lỗi: {}", e.getMessage());
        }
    }

    @Transactional
    public void recordNegativeFeedback(Long exemplarId) {
        if (exemplarId == null) {
            return;
        }
        // Luôn loại ngay khỏi RAM Index trước để chặn tái sử dụng tức thì
        if (chatbotExemplarService != null) {
            chatbotExemplarService.evictFromMemoryIndex(exemplarId);
        }
        if (exemplarRepository == null) {
            return;
        }
        exemplarRepository.findById(exemplarId).ifPresent(ex -> {
            int neg = (ex.getNegativeFeedback() != null ? ex.getNegativeFeedback() : 0) + 1;
            int pos = ex.getPositiveFeedback() != null ? ex.getPositiveFeedback() : 1;
            double score = ResponseStyleDistiller.computeQualityScore(pos, neg);
            ex.setNegativeFeedback(neg);
            ex.setIsVerified(false);
            if (neg >= DEACTIVATE_NEGATIVE_THRESHOLD || score < DEACTIVATE_QUALITY_THRESHOLD) {
                ex.setIsActive(false);
            }
            exemplarRepository.save(ex);
        });
    }

    private String extractStructuredQueryPlanJson(List<ToolCall> toolCalls, String normalizedPattern) {
        if (toolCalls == null || toolCalls.size() != 1) {
            return "{}";
        }
        ToolCall tc = toolCalls.get(0);
        if (tc == null || !StructuredQueryTool.TOOL_NAME.equals(tc.name()) || tc.arguments() == null) {
            return "{}";
        }
        try {
            StructuredQueryPlanDecoder decoder = planDecoder != null
                    ? planDecoder
                    : new StructuredQueryPlanDecoder(objectMapper);
            Map<String, Object> args = tc.arguments();
            if (args.get("plan") instanceof Map<?, ?> planMap) {
                String rawJson = objectMapper.writeValueAsString(planMap);
                StructuredQueryPlan decoded = decoder.decode(rawJson, normalizedPattern);
                if (decoded != null && !decoded.isCannotParse()) {
                    String encoded = decoder.encode(decoded);
                    if (encoded != null && !encoded.isBlank()) {
                        return encoded;
                    }
                }
            }
            if (args.containsKey("entity") || args.containsKey("aspects")) {
                StructuredQueryPlan directPlan = StructuredQueryTool.buildPlanFromStructuredArgs(args, normalizedPattern);
                if (directPlan != null && !directPlan.isCannotParse()) {
                    String encoded = decoder.encode(directPlan);
                    if (encoded != null && !encoded.isBlank()) {
                        return encoded;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("[SELF_LEARNING] Không thể mã hóa StructuredQueryPlan từ ToolCall: {}", e.getMessage());
        }
        return "{}";
    }

    private static String resolveDomainFromCalls(List<ToolCall> toolCalls) {
        if (toolCalls != null && !toolCalls.isEmpty()) {
            ToolCall first = toolCalls.get(0);
            if (first != null && StructuredQueryTool.TOOL_NAME.equals(first.name())
                    && first.arguments() != null && first.arguments().get("entity") != null) {
                return String.valueOf(first.arguments().get("entity")).trim().toUpperCase(Locale.ROOT);
            }
        }
        return "TOOL_RECIPE";
    }

    private void syncToMemoryIndex(ChatbotExemplar ex) {
        if (chatbotExemplarService != null && ex != null) {
            chatbotExemplarService.upsertInMemoryIndex(ex);
        }
    }
}
