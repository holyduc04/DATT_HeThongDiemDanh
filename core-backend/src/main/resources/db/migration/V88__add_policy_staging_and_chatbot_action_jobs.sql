-- V88: Phân lô RAG (Lifecycle Stage & Cluster Namespace) và Hàng đợi Job Tác vụ Chatbot (Chatbot Action Jobs)
SET NAMES utf8mb4;

-- 1. Bổ sung trường phân lô (lifecycle_stage: ACTIVE, STAGING, ARCHIVED) và phân cụm (cluster_namespace) vào policy_knowledge_chunks
ALTER TABLE `policy_knowledge_chunks`
    ADD COLUMN `lifecycle_stage` VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, STAGING, ARCHIVED',
    ADD COLUMN `cluster_namespace` VARCHAR(50) NOT NULL DEFAULT 'CHẤM CÔNG' COMMENT 'Phân cụm nghiệp vụ theo danh mục',
    ADD KEY `idx_chunk_lifecycle_cluster` (`lifecycle_stage`, `cluster_namespace`, `is_active`);

-- 2. Tạo bảng lưu trữ và theo dõi Job thực thi tác vụ do Chatbot khởi tạo
CREATE TABLE IF NOT EXISTS `chatbot_action_jobs` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `tracking_id` VARCHAR(64) NOT NULL COMMENT 'Mã UUID định danh chống click đúp (Idempotency Key)',
    `user_id` BIGINT NOT NULL COMMENT 'ID nhân viên yêu cầu',
    `action_type` VARCHAR(50) NOT NULL COMMENT 'CREATE_LEAVE_REQUEST, CREATE_SHIFT_CHANGE, etc.',
    `payload` JSON NOT NULL COMMENT 'Thông tin bóc tách: {startDate, endDate, reason...}',
    `status` VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING, PROCESSING, COMPLETED, FAILED, RETRY_PENDING',
    `result_id` BIGINT NULL COMMENT 'ID bản ghi vừa tạo thành công (leave_request_id, v.v.)',
    `error_message` TEXT NULL COMMENT 'Mô tả lỗi nếu thất bại',
    `retry_count` INT NOT NULL DEFAULT 0,
    `max_retries` INT NOT NULL DEFAULT 3,
    `next_retry_at` TIMESTAMP NULL,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_action_tracking` (`tracking_id`),
    KEY `idx_action_user_status` (`user_id`, `status`),
    KEY `idx_action_retry` (`status`, `next_retry_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 3. Cập nhật ngày hiệu lực cho Policy 5 nếu đang bị NULL
UPDATE `policies`
SET `effective_from` = '2026-11-05'
WHERE `id` = 5 AND `effective_from` IS NULL;
