package com.attendance.module.chatbot.repository;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PolicyKnowledgeChunkRepository extends JpaRepository<PolicyKnowledgeChunk, Long> {

    List<PolicyKnowledgeChunk> findByPolicyIdAndIsActiveTrue(Long policyId);

    List<PolicyKnowledgeChunk> findByPolicyId(Long policyId);

    List<PolicyKnowledgeChunk> findByIsActiveTrue();

    List<PolicyKnowledgeChunk> findByEmbeddingProvider(String embeddingProvider);

    List<PolicyKnowledgeChunk> findBySupersededByChunkIdIn(Collection<Long> chunkIds);

    @Query("SELECT c FROM PolicyKnowledgeChunk c WHERE c.policy.id IN :policyIds AND c.isActive = true")
    List<PolicyKnowledgeChunk> findByPolicyIdInAndIsActiveTrue(@Param("policyIds") Collection<Long> policyIds);

    @Query("SELECT c FROM PolicyKnowledgeChunk c WHERE c.policy.id IN :policyIds AND c.isActive = true AND c.lifecycleStage = :lifecycleStage")
    List<PolicyKnowledgeChunk> findByPolicyIdInAndIsActiveTrueAndLifecycleStage(
            @Param("policyIds") Collection<Long> policyIds,
            @Param("lifecycleStage") String lifecycleStage);

    @Query("SELECT c FROM PolicyKnowledgeChunk c WHERE c.lifecycleStage = :lifecycleStage AND c.policy.effectiveFrom <= :targetDate AND c.policy.isActive = true")
    List<PolicyKnowledgeChunk> findPendingActivationChunks(
            @Param("lifecycleStage") String lifecycleStage,
            @Param("targetDate") LocalDate targetDate);

    List<PolicyKnowledgeChunk> findByLifecycleStage(String lifecycleStage);

    Optional<PolicyKnowledgeChunk> findFirstByPolicyIdAndContentHash(Long policyId, String contentHash);

    default Optional<PolicyKnowledgeChunk> findByPolicyIdAndContentHash(Long policyId, String contentHash) {
        return findFirstByPolicyIdAndContentHash(policyId, contentHash);
    }

    boolean existsByPolicyId(Long policyId);

    void deleteByPolicyId(Long policyId);
}
