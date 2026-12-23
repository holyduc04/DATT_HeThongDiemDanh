package com.attendance.module.chatbot.repository;

import com.attendance.module.chatbot.model.ChatbotActionJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

@Repository
public interface ChatbotActionJobRepository extends JpaRepository<ChatbotActionJob, Long> {

    Optional<ChatbotActionJob> findByTrackingId(String trackingId);

    List<ChatbotActionJob> findByUserIdAndStatus(Long userId, String status);

    Optional<ChatbotActionJob> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    List<ChatbotActionJob> findByStatusAndNextRetryAtLessThanEqual(String status, Timestamp time);
}
