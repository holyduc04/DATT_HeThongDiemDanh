package com.attendance.module.chatbot.repository;

import com.attendance.module.chatbot.model.ChatbotExemplar;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ChatbotExemplarRepository extends JpaRepository<ChatbotExemplar, Long> {

    List<ChatbotExemplar> findByIsActiveTrue();

    List<ChatbotExemplar> findByIsActiveTrueAndIsVerifiedTrue();

    List<ChatbotExemplar> findByDomainAndIsActiveTrue(String domain);

    Optional<ChatbotExemplar> findFirstByNaturalQueryAndIsActiveTrue(String naturalQuery);
}
