-- Batch bank reconciliation jobs processed asynchronously via RabbitMQ + DLQ.
CREATE TABLE IF NOT EXISTS bank_reconciliation_jobs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    file_name VARCHAR(255) NULL,
    status VARCHAR(32) NOT NULL,
    total_items INT NOT NULL DEFAULT 0,
    processed_items INT NOT NULL DEFAULT 0,
    succeeded_items INT NOT NULL DEFAULT 0,
    skipped_duplicate_items INT NOT NULL DEFAULT 0,
    failed_items INT NOT NULL DEFAULT 0,
    error_message VARCHAR(1000) NULL,
    submitted_by_user_id BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at TIMESTAMP NULL,
    completed_at TIMESTAMP NULL,
    CONSTRAINT fk_bank_recon_job_order FOREIGN KEY (order_id) REFERENCES bank_disbursement_orders (id),
    CONSTRAINT fk_bank_recon_job_user FOREIGN KEY (submitted_by_user_id) REFERENCES users (id),
    INDEX idx_bank_recon_jobs_order_created (order_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS bank_reconciliation_job_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    job_id BIGINT NOT NULL,
    item_index INT NOT NULL,
    order_id BIGINT NOT NULL,
    disbursement_item_id BIGINT NULL,
    event_id VARCHAR(120) NULL,
    signed_payload TEXT NOT NULL,
    signature VARCHAR(2000) NOT NULL,
    status VARCHAR(32) NOT NULL,
    error_message VARCHAR(1000) NULL,
    processed_at TIMESTAMP NULL,
    CONSTRAINT fk_bank_recon_item_job FOREIGN KEY (job_id) REFERENCES bank_reconciliation_jobs (id) ON DELETE CASCADE,
    UNIQUE KEY uk_bank_recon_job_item_idx (job_id, item_index),
    INDEX idx_bank_recon_job_items_status (job_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
