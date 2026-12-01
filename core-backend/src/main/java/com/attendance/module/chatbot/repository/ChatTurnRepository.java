package com.attendance.module.chatbot.repository;

import com.attendance.module.chatbot.model.ChatTurn;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface ChatTurnRepository extends JpaRepository<ChatTurn, Long> {
    List<ChatTurn> findByConversationIdOrderByIdAsc(String conversationId);

    @Query("""
            SELECT t FROM ChatTurn t
            JOIN ChatConversation c ON t.conversationId = c.id
            WHERE c.ownerUserId = :ownerUserId
              AND (:fromInstant IS NULL OR t.createdAt >= :fromInstant)
              AND (:toInstant IS NULL OR t.createdAt < :toInstant)
              AND (:keyword IS NULL OR LOWER(t.userMessage) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(t.botReply) LIKE LOWER(CONCAT('%', :keyword, '%')))
            ORDER BY t.createdAt DESC, t.id DESC
            """)
    List<ChatTurn> searchUserHistory(
            @Param("ownerUserId") Long ownerUserId,
            @Param("fromInstant") Instant fromInstant,
            @Param("toInstant") Instant toInstant,
            @Param("keyword") String keyword,
            Pageable pageable);
}
