package com.attendance.module.chatbot.repository;

import com.attendance.module.chatbot.model.ChatbotHandoff;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChatbotHandoffRepository extends JpaRepository<ChatbotHandoff, Long> {

    List<ChatbotHandoff> findByAssigneeIdAndStatusOrderByCreatedAtDesc(Long assigneeId, String status);

    List<ChatbotHandoff> findByAssigneeIdOrderByCreatedAtDesc(Long assigneeId);

    List<ChatbotHandoff> findByRequesterIdOrderByCreatedAtDesc(Long requesterId);

    List<ChatbotHandoff> findByRequesterIdAndStatusOrderByCreatedAtDesc(Long requesterId, String status);

    List<ChatbotHandoff> findByRequesterIdAndStatusInAndRequesterSeenAtIsNullOrderByResolvedAtDesc(
            Long requesterId, List<String> statuses);

    long countByAssigneeIdAndStatus(Long assigneeId, String status);

    boolean existsByRequesterIdAndAssigneeIdAndTargetFieldAndStatus(
            Long requesterId, Long assigneeId, String targetField, String status);
}
