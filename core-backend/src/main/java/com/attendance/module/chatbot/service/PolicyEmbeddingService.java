package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PolicyEmbeddingService {

    private final PolicyRepository policyRepository;
    private final PolicyKnowledgeChunkRepository chunkRepository;
    private final PolicyChunkingService chunkingService;
    private final EmbeddingClientFactory clientFactory;

    @Getter
    @Builder
    public static class ScoredChunk {
        private Long chunkId;
        private Long policyId;
        private String sectionCode;
        private String title;
        private String content;
        private double score;
    }

    /**
     * Parse and index a policy into vector knowledge chunks.
     * Uses SHA-256 hash caching to prevent redundant API calls, and automatically
     * deactivates stale chunks when a policy document is edited or removed.
     */
    @Transactional
    public int indexPolicy(Policy policy) {
        if (policy == null || policy.getContent() == null || policy.getContent().isBlank()) {
            return 0;
        }

        EmbeddingClient client = clientFactory.getClient();
        String provider = client.getProviderName();
        int dimension = client.getDimension();

        List<PolicyChunkingService.RawChunk> rawChunks =
                chunkingService.splitIntoChunks(policy.getTitle(), policy.getContent(), provider, "default");

        if (rawChunks.isEmpty()) {
            return 0;
        }

        List<PolicyKnowledgeChunk> toSave = new ArrayList<>();
        List<PolicyChunkingService.RawChunk> needEmbedding = new ArrayList<>();
        Set<String> activeHashes = rawChunks.stream()
                .map(PolicyChunkingService.RawChunk::getContentHash)
                .collect(Collectors.toSet());

        // Deactivate stale chunks for this policy that no longer match the new content
        List<PolicyKnowledgeChunk> existingAll = chunkRepository.findByPolicyId(policy.getId());
        for (PolicyKnowledgeChunk existingChunk : existingAll) {
            if (!activeHashes.contains(existingChunk.getContentHash()) && Boolean.TRUE.equals(existingChunk.getIsActive())) {
                existingChunk.setIsActive(false);
                toSave.add(existingChunk);
            }
        }

        for (PolicyChunkingService.RawChunk raw : rawChunks) {
            Optional<PolicyKnowledgeChunk> existing =
                    chunkRepository.findFirstByPolicyIdAndContentHash(policy.getId(), raw.getContentHash());

            if (existing.isPresent()) {
                // Cache Hit: reuse existing chunk and vector
                PolicyKnowledgeChunk chunk = existing.get();
                chunk.setTitle(raw.getTitle());
                chunk.setSectionCode(raw.getSectionCode());
                chunk.setIsActive(true);
                toSave.add(chunk);
            } else {
                needEmbedding.add(raw);
            }
        }

        if (!needEmbedding.isEmpty()) {
            List<String> textsToEmbed = needEmbedding.stream()
                    .map(PolicyChunkingService.RawChunk::getEnrichedContent)
                    .toList();

            log.info("Generating embeddings for policy [{}] - {} new chunks via provider {}",
                    policy.getTitle(), needEmbedding.size(), provider);

            List<float[]> vectors = client.embedBatch(textsToEmbed);

            for (int i = 0; i < needEmbedding.size(); i++) {
                PolicyChunkingService.RawChunk raw = needEmbedding.get(i);
                float[] vector = (i < vectors.size()) ? vectors.get(i) : new float[dimension];

                PolicyKnowledgeChunk chunk = PolicyKnowledgeChunk.builder()
                        .policy(policy)
                        .sectionCode(raw.getSectionCode())
                        .title(raw.getTitle())
                        .chunkContent(raw.getEnrichedContent())
                        .contentHash(raw.getContentHash())
                        .embeddingProvider(provider)
                        .embeddingDimension(dimension)
                        .embeddingVector(vector)
                        .tokenEstimate(raw.getTokenEstimate())
                        .isActive(true)
                        .build();

                toSave.add(chunk);
            }
        }

        chunkRepository.saveAll(toSave);
        log.info("Indexed {} chunks for policy id={} ({})", toSave.size(), policy.getId(), policy.getTitle());
        return toSave.size();
    }

    /**
     * Re-index all active policies in the database.
     */
    @Transactional
    public int reindexAllPolicies() {
        List<Policy> policies = policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc();
        int totalChunks = 0;
        for (Policy p : policies) {
            totalChunks += indexPolicy(p);
        }
        log.info("Completed reindexing {} policies, total {} chunks.", policies.size(), totalChunks);
        return totalChunks;
    }

    /**
     * Search for Top-K most relevant chunks using Cosine Similarity in-memory.
     * Enforces Document-Level Security (RBAC): Only searches chunks belonging to authorizedPolicyIds.
     */
    @Transactional(readOnly = true)
    public List<ScoredChunk> searchRelevantChunks(
            String query,
            Collection<Long> authorizedPolicyIds,
            int topK,
            double minThreshold) {

        if (query == null || query.isBlank() || authorizedPolicyIds == null || authorizedPolicyIds.isEmpty()) {
            return Collections.emptyList();
        }

        EmbeddingClient client = clientFactory.getClient();
        float[] queryVector = client.embedQuery(query);

        List<PolicyKnowledgeChunk> candidateChunks =
                chunkRepository.findByPolicyIdInAndIsActiveTrue(authorizedPolicyIds);

        if (candidateChunks.isEmpty()) {
            return Collections.emptyList();
        }

        List<ScoredChunk> scoredList = new ArrayList<>();
        for (PolicyKnowledgeChunk chunk : candidateChunks) {
            double score = computeCosineSimilarity(queryVector, chunk.getEmbeddingVector());
            if (score >= minThreshold) {
                scoredList.add(ScoredChunk.builder()
                        .chunkId(chunk.getId())
                        .policyId(chunk.getPolicy().getId())
                        .sectionCode(chunk.getSectionCode())
                        .title(chunk.getTitle())
                        .content(chunk.getChunkContent())
                        .score(score)
                        .build());
            }
        }

        scoredList.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));

        if (scoredList.size() > topK) {
            return scoredList.subList(0, topK);
        }
        return scoredList;
    }

    /**
     * Cosine similarity between two float vectors.
     */
    public double computeCosineSimilarity(float[] vectorA, float[] vectorB) {
        if (vectorA == null || vectorB == null || vectorA.length == 0 || vectorB.length == 0) {
            return 0.0;
        }

        int length = Math.min(vectorA.length, vectorB.length);
        double dotProduct = 0.0;
        double normA = 0.0;
        double normB = 0.0;

        for (int i = 0; i < length; i++) {
            dotProduct += vectorA[i] * vectorB[i];
            normA += vectorA[i] * vectorA[i];
            normB += vectorB[i] * vectorB[i];
        }

        if (normA <= 0.0 || normB <= 0.0) {
            return 0.0;
        }

        return dotProduct / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
