-- V83: Create policy_knowledge_chunks table for RAG vector search and policy embeddings
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `policy_knowledge_chunks` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `policy_id` BIGINT NOT NULL,
    `section_code` VARCHAR(50) NOT NULL COMMENT 'Mã điều khoản chuẩn hóa (VD: DIEU_1, DIEU_2)',
    `title` VARCHAR(255) NOT NULL COMMENT 'Tiêu đề của Điều hoặc Mục',
    `chunk_content` TEXT NOT NULL COMMENT 'Nội dung văn bản hoàn chỉnh của Điều/Mục',
    `content_hash` CHAR(64) NOT NULL COMMENT 'SHA-256 của chunk_content + provider + model',
    `embedding_provider` VARCHAR(30) NOT NULL COMMENT 'GEMINI, OPENAI, MOCK, GENERIC',
    `embedding_dimension` INT NOT NULL COMMENT 'Kích thước vector (768, 1536, v.v.)',
    `embedding_vector` MEDIUMBLOB NOT NULL COMMENT 'Mảng byte nhị phân float32 IEEE 754',
    `token_estimate` INT NOT NULL DEFAULT 0 COMMENT 'Ước lượng số tokens phục vụ tính toán quota',
    `is_active` TINYINT(1) NOT NULL DEFAULT 1,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `idx_policy_chunk_hash` (`policy_id`, `content_hash`),
    KEY `idx_chunk_policy_active` (`policy_id`, `is_active`),
    KEY `idx_chunk_section` (`section_code`),
    CONSTRAINT `fk_chunk_policy` FOREIGN KEY (`policy_id`) REFERENCES `policies` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
