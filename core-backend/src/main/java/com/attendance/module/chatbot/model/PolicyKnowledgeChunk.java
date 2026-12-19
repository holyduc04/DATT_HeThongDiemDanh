package com.attendance.module.chatbot.model;

import com.attendance.module.chatbot.model.converter.FloatArrayBlobConverter;
import com.attendance.module.system.model.Policy;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

@Entity
@Table(name = "policy_knowledge_chunks")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PolicyKnowledgeChunk {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "policy_id", nullable = false)
    private Policy policy;

    @Column(name = "section_code", nullable = false, length = 50)
    private String sectionCode;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "chunk_content", nullable = false, columnDefinition = "TEXT")
    private String chunkContent;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "embedding_provider", nullable = false, length = 120)
    private String embeddingProvider;

    @Column(name = "embedding_dimension", nullable = false)
    private Integer embeddingDimension;

    @Convert(converter = FloatArrayBlobConverter.class)
    @Column(name = "embedding_vector", nullable = false, columnDefinition = "MEDIUMBLOB")
    private float[] embeddingVector;

    @Builder.Default
    @Column(name = "token_estimate", nullable = false)
    private Integer tokenEstimate = 0;

    @Builder.Default
    @Column(name = "lifecycle_stage", nullable = false, length = 20)
    private String lifecycleStage = "ACTIVE";

    @Builder.Default
    @Column(name = "cluster_namespace", nullable = false, length = 50)
    private String clusterNamespace = "CHẤM CÔNG";

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    /**
     * Con trỏ liên kết phả hệ điều khoản (Clause Supersession Pointer):
     * Khi điều khoản này bị sửa đổi/thay thế bởi một điều khoản mới hơn cùng danh mục,
     * trường này lưu ID của chunk mới thay thế nó (tạo chuỗi liên kết bắc cầu từ quy định cũ -> quy định hiện hành).
     */
    @Column(name = "superseded_by_chunk_id")
    private Long supersededByChunkId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;
}
