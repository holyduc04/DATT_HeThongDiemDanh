package com.attendance.module.chatbot.repository;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PolicyKnowledgeChunkRepository extends JpaRepository<PolicyKnowledgeChunk, Long> {

    List<PolicyKnowledgeChunk> findByPolicyIdAndIsActiveTrue(Long policyId);

    List<PolicyKnowledgeChunk> findByPolicyId(Long policyId);

    List<PolicyKnowledgeChunk> findByIsActiveTrue();

    @Query("SELECT c FROM PolicyKnowledgeChunk c WHERE c.policy.id IN :policyIds AND c.isActive = true")
    List<PolicyKnowledgeChunk> findByPolicyIdInAndIsActiveTrue(@Param("policyIds") Collection<Long> policyIds);

    Optional<PolicyKnowledgeChunk> findFirstByPolicyIdAndContentHash(Long policyId, String contentHash);

    default Optional<PolicyKnowledgeChunk> findByPolicyIdAndContentHash(Long policyId, String contentHash) {
        return findFirstByPolicyIdAndContentHash(policyId, contentHash);
    }

    boolean existsByPolicyId(Long policyId);

    void deleteByPolicyId(Long policyId);
}
