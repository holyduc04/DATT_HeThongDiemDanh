package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.model.ChatbotExemplar;
import com.attendance.module.chatbot.repository.ChatbotExemplarRepository;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Quản lý kho tri thức giải pháp mẫu (Dynamic Solution Store),
 * hỗ trợ tự làm giàu tập nghiệm (Solution Set Expansion) qua cơ chế:
 * 1. Thu thập và số hóa các biến thể câu hỏi kèm cấu trúc Query Plan chuẩn.
 * 2. Tìm kiếm Cosine Similarity để trích xuất các ví dụ tương đồng nhất đưa vào Dynamic Prompt của LLM.
 * 3. Tự động tích lũy kinh nghiệm mỗi khi người dùng hỏi hoặc phản hồi thành công.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatbotExemplarService {

    private final ChatbotExemplarRepository exemplarRepository;
    private final EmbeddingClientFactory embeddingClientFactory;
    private final ObjectMapper objectMapper;

    public record ScoredExemplar(ChatbotExemplar exemplar, double score) {}

    @PostConstruct
    public void initSeedExemplarsIfEmpty() {
        try {
            if (exemplarRepository.count() == 0) {
                log.info("[DYNAMIC_EXEMPLAR] Khởi tạo các mẫu hạt giống ban đầu (Canonical Seed Exemplars)...");
                seedInitialKnowledge();
            }
        } catch (Exception e) {
            log.warn("[DYNAMIC_EXEMPLAR] Không thể khởi tạo seed exemplars (có thể do DB chưa migrate): {}", e.getMessage());
        }
    }

    /**
     * Tự động làm giàu lời giải (Solution Enrichment):
     * Lưu lại hoặc cập nhật số lần giải thành công của một biến thể câu hỏi.
     */
    @Transactional
    public void recordOrEnrichSolution(String query, String planJson, String domain, String intentLabel) {
        if (query == null || query.isBlank() || planJson == null || planJson.isBlank()) {
            return;
        }

        try {
            String trimmedQuery = query.trim();
            Optional<ChatbotExemplar> existingOpt = exemplarRepository.findFirstByNaturalQueryAndIsActiveTrue(trimmedQuery);
            if (existingOpt.isPresent()) {
                ChatbotExemplar existing = existingOpt.get();
                existing.setUsageCount(existing.getUsageCount() + 1);
                existing.setPositiveFeedback(existing.getPositiveFeedback() + 1);
                existing.setQueryPlanJson(planJson);
                exemplarRepository.save(existing);
                log.info("[DYNAMIC_EXEMPLAR] Tăng điểm giải pháp thành công cho câu: '{}' (Usage: {})", trimmedQuery, existing.getUsageCount());
                return;
            }

            EmbeddingClient client = embeddingClientFactory.getClient();
            if (client == null || !client.isAvailable()) {
                log.debug("[DYNAMIC_EXEMPLAR] Embedding client không khả dụng, bỏ qua lưu vector.");
                return;
            }

            float[] vector = client.embedQuery(trimmedQuery);
            if (vector == null || vector.length == 0) {
                return;
            }

            ChatbotExemplar newExemplar = ChatbotExemplar.builder()
                    .naturalQuery(trimmedQuery)
                    .domain(domain != null ? domain : "GENERAL")
                    .intentLabel(intentLabel)
                    .queryPlanJson(planJson)
                    .embeddingProvider(client.getProviderName())
                    .embeddingDimension(client.getDimension())
                    .embeddingVector(vector)
                    .usageCount(1)
                    .positiveFeedback(1)
                    .isVerified(true)
                    .isActive(true)
                    .build();

            exemplarRepository.save(newExemplar);
            log.info("[DYNAMIC_EXEMPLAR] Tự động học & làm giàu thêm 1 giải pháp mẫu: '{}' (Domain: {})", trimmedQuery, domain);
        } catch (Exception e) {
            log.warn("[DYNAMIC_EXEMPLAR] Lỗi khi lưu solution exemplar: {}", e.getMessage());
        }
    }

    /**
     * Tìm kiếm các ví dụ tương đồng nhất trong kho tri thức dựa trên Cosine Similarity.
     */
    @Transactional(readOnly = true)
    public List<ScoredExemplar> findSimilarExemplars(String query, int topK, double minThreshold) {
        if (query == null || query.isBlank()) {
            return Collections.emptyList();
        }

        try {
            EmbeddingClient client = embeddingClientFactory.getClient();
            if (client == null || !client.isAvailable()) {
                return Collections.emptyList();
            }

            float[] queryVector = client.embedQuery(query.trim());
            if (queryVector == null || queryVector.length == 0) {
                return Collections.emptyList();
            }

            List<ChatbotExemplar> candidates = exemplarRepository.findByIsActiveTrueAndIsVerifiedTrue();
            if (candidates == null || candidates.isEmpty()) {
                candidates = exemplarRepository.findByIsActiveTrue();
            }
            if (candidates.isEmpty()) {
                return Collections.emptyList();
            }

            List<ScoredExemplar> scored = new ArrayList<>();
            for (ChatbotExemplar ex : candidates) {
                double sim = computeCosineSimilarity(queryVector, ex.getEmbeddingVector());
                if (sim >= minThreshold) {
                    scored.add(new ScoredExemplar(ex, sim));
                }
            }

            scored.sort((a, b) -> Double.compare(b.score(), a.score()));
            return scored.stream().limit(topK).collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("[DYNAMIC_EXEMPLAR] Lỗi khi tìm kiếm exemplars tương đồng: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * Format danh sách Exemplars tìm được thành khối hướng dẫn sinh động cho LLM Prompt.
     */
    public String formatExemplarsForPrompt(List<ScoredExemplar> exemplars) {
        if (exemplars == null || exemplars.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder("\n=== VÍ DỤ TƯƠNG ĐỒNG TỰ ĐỘNG TRÍCH XUẤT TỪ KHO TRI THỨC (DYNAMIC EXEMPLARS) ===\n");
        sb.append("Dưới đây là các cấu trúc tương đồng đã được thẩm định thành công trong quá khứ:\n");
        for (int i = 0; i < exemplars.size(); i++) {
            var sc = exemplars.get(i);
            sb.append(String.format("- Mẫu %d: \"%s\" (Độ tương đồng: %.2f)\n", i + 1, sc.exemplar().getNaturalQuery(), sc.score()));
            sb.append("  JSON Plan: ").append(sc.exemplar().getQueryPlanJson()).append("\n");
        }
        sb.append("Hãy tham khảo các cấu trúc mẫu trên để tự suy luận cấu trúc chính xác cho câu hỏi hiện tại.\n");
        return sb.toString();
    }

    private void seedInitialKnowledge() {
        List<SeedDto> seeds = List.of(
                new SeedDto(
                        "cho tôi xin lịch làm việc từ ngày 01/11 đến ngày 08/11/2026",
                        "SCHEDULE",
                        "QUERY_SCHEDULE_RANGE",
                        "{\"seedType\":\"SELF\",\"seedName\":null,\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"ASSIGNED_SHIFT\",\"queryOp\":\"ASK\",\"claimedValue\":null,\"timeWindow\":{\"scope\":\"RANGE\",\"date\":\"2026-11-01\",\"startDate\":\"2026-11-01\",\"endDate\":\"2026-11-08\"},\"topLimit\":1}]}"
                ),
                new SeedDto(
                        "cho tôi xin thông tin của trụ sở chính",
                        "AUTH",
                        "QUERY_BRANCH_INFO",
                        "{\"seedType\":\"NAMED_BRANCH\",\"seedName\":\"Trụ sở chính\",\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"BRANCH_NAME\",\"queryOp\":\"ASK\",\"claimedValue\":null,\"timeWindow\":null,\"topLimit\":1}]}"
                ),
                new SeedDto(
                        "thông tin các phòng ban trong này",
                        "AUTH",
                        "QUERY_BRANCH_DEPARTMENTS",
                        "{\"seedType\":\"CONTEXT_BRANCH\",\"seedName\":null,\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[{\"fromType\":\"BRANCH\",\"operator\":\"IN\",\"relation\":\"DEPARTMENTS\",\"toType\":\"DEPARTMENT\"}],\"conditionTree\":null,\"projections\":[{\"attribute\":\"DEPARTMENT_NAME\",\"queryOp\":\"LIST\",\"claimedValue\":null,\"timeWindow\":null,\"topLimit\":10}]}"
                ),
                new SeedDto(
                        "hôm nay tôi có đi muộn không",
                        "ATTENDANCE",
                        "QUERY_TODAY_CHECKIN_STATUS",
                        "{\"seedType\":\"SELF\",\"seedName\":null,\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"CHECKIN_STATUS\",\"queryOp\":\"ASK\",\"claimedValue\":null,\"timeWindow\":{\"scope\":\"TODAY\"},\"topLimit\":1}]}"
                ),
                new SeedDto(
                        "phòng ban ??",
                        "AUTH",
                        "QUERY_DEPARTMENTS_SHORT",
                        "{\"seedType\":\"CONTEXT_BRANCH\",\"seedName\":null,\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[{\"fromType\":\"BRANCH\",\"operator\":\"IN\",\"relation\":\"DEPARTMENTS\",\"toType\":\"DEPARTMENT\"}],\"conditionTree\":null,\"projections\":[{\"attribute\":\"DEPARTMENT_NAME\",\"queryOp\":\"LIST\",\"claimedValue\":null,\"timeWindow\":null,\"topLimit\":10}]}"
                )
        );

        EmbeddingClient client = embeddingClientFactory.getClient();
        if (client == null || !client.isAvailable()) {
            return;
        }

        for (SeedDto s : seeds) {
            try {
                float[] v = client.embedQuery(s.query);
                if (v != null && v.length > 0) {
                    exemplarRepository.save(ChatbotExemplar.builder()
                            .naturalQuery(s.query)
                            .domain(s.domain)
                            .intentLabel(s.intent)
                            .queryPlanJson(s.planJson)
                            .embeddingProvider(client.getProviderName())
                            .embeddingDimension(client.getDimension())
                            .embeddingVector(v)
                            .usageCount(1)
                            .positiveFeedback(1)
                            .isVerified(true)
                            .isActive(true)
                            .build());
                }
            } catch (Exception e) {
                log.warn("[DYNAMIC_EXEMPLAR] Không thể embed seed: {}", s.query);
            }
        }
        log.info("[DYNAMIC_EXEMPLAR] Đã khởi tạo thành công kho hạt giống ban đầu với {} giải pháp mẫu.", seeds.size());
    }

    private record SeedDto(String query, String domain, String intent, String planJson) {}

    private static double computeCosineSimilarity(float[] v1, float[] v2) {
        if (v1 == null || v2 == null || v1.length == 0 || v1.length != v2.length) {
            return 0.0;
        }
        double dotProduct = 0.0;
        double norm1 = 0.0;
        double norm2 = 0.0;
        for (int i = 0; i < v1.length; i++) {
            dotProduct += v1[i] * v2[i];
            norm1 += v1[i] * v1[i];
            norm2 += v2[i] * v2[i];
        }
        if (norm1 <= 0.0 || norm2 <= 0.0) {
            return 0.0;
        }
        return dotProduct / (Math.sqrt(norm1) * Math.sqrt(norm2));
    }
}
