package com.attendance.module.chatbot.repository;

import com.attendance.module.chatbot.model.ChatbotResponsePattern;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ChatbotResponsePatternRepository extends JpaRepository<ChatbotResponsePattern, Long> {

    List<ChatbotResponsePattern> findBySituationSignatureAndIsVerifiedTrueAndIsActiveTrueOrderByQualityScoreDesc(
            String situationSignature);

    Optional<ChatbotResponsePattern> findFirstBySituationSignatureAndTemplateTextAndIsActiveTrue(
            String situationSignature, String templateText);

    List<ChatbotResponsePattern> findByIsActiveTrue();
}
