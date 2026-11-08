-- V87: Tạo bảng chatbot_exemplars phục vụ cơ chế Dynamic Solution Enrichment (Tự làm giàu giải pháp mẫu câu hỏi & kế hoạch truy vấn)
CREATE TABLE IF NOT EXISTS `chatbot_exemplars` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `natural_query` VARCHAR(500) NOT NULL,
    `normalized_pattern` VARCHAR(500) NULL,
    `domain` VARCHAR(50) NOT NULL,
    `intent_label` VARCHAR(100) NULL,
    `query_plan_json` TEXT NOT NULL,
    `embedding_provider` VARCHAR(30) NOT NULL,
    `embedding_dimension` INT NOT NULL,
    `embedding_vector` MEDIUMBLOB NOT NULL,
    `usage_count` INT NOT NULL DEFAULT 1,
    `positive_feedback` INT NOT NULL DEFAULT 1,
    `is_verified` BOOLEAN NOT NULL DEFAULT TRUE,
    `is_active` BOOLEAN NOT NULL DEFAULT TRUE,
    `created_at` TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX `idx_exemplar_domain_active` (`domain`, `is_active`),
    INDEX `idx_exemplar_verified` (`is_verified`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
