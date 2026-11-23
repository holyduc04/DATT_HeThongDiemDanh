package com.attendance.module.chatbot.model;

import com.attendance.module.chatbot.model.converter.FloatArrayBlobConverter;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

/**
 * Lưu trữ mẫu câu hỏi và giải pháp suy luận (Query Plan) tương ứng
 * phục vụ cơ chế tự làm giàu kho tri thức (Dynamic Solution Enrichment)
 * tương tự như Solution Set Expansion của Duolingo.
 */
@Entity
@Table(name = "chatbot_exemplars")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatbotExemplar {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "natural_query", nullable = false, length = 500)
    private String naturalQuery;

    @Column(name = "normalized_pattern", length = 500)
    private String normalizedPattern;

    @Column(nullable = false, length = 50)
    private String domain;

    @Column(name = "intent_label", length = 100)
    private String intentLabel;

    @Builder.Default
    @Column(name = "recipe_type", nullable = false, length = 30)
    private String recipeType = "QUERY_PLAN";

    @Column(name = "query_plan_json", nullable = false, columnDefinition = "TEXT")
    private String queryPlanJson;

    @Column(name = "tool_recipe_json", columnDefinition = "TEXT")
    private String toolRecipeJson;

    @Column(name = "embedding_provider", nullable = false, length = 30)
    private String embeddingProvider;

    @Column(name = "embedding_dimension", nullable = false)
    private Integer embeddingDimension;

    @Convert(converter = FloatArrayBlobConverter.class)
    @Column(name = "embedding_vector", nullable = false, columnDefinition = "MEDIUMBLOB")
    private float[] embeddingVector;

    @Builder.Default
    @Column(name = "usage_count", nullable = false)
    private Integer usageCount = 1;

    @Builder.Default
    @Column(name = "positive_feedback", nullable = false)
    private Integer positiveFeedback = 1;

    @Builder.Default
    @Column(name = "negative_feedback", nullable = false)
    private Integer negativeFeedback = 0;

    @Builder.Default
    @Column(name = "is_verified", nullable = false)
    private Boolean isVerified = true;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;
}
