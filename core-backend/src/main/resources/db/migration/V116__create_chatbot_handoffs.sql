-- Hàng đợi điều phối hỗ trợ trung gian của Chatbot (Agent-Mediated Handoff)
-- Lưu bền vững yêu cầu hỗ trợ để người phụ trách nhận được cả khi offline (Store-and-Forward).

CREATE TABLE IF NOT EXISTS chatbot_handoffs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    requester_id BIGINT NOT NULL,
    assignee_id BIGINT NOT NULL,
    domain_code VARCHAR(40) NOT NULL,
    target_field VARCHAR(50) NULL,
    current_value VARCHAR(255) NULL,
    proposed_value VARCHAR(255) NULL,
    summary TEXT NOT NULL,
    auto_updatable BOOLEAN NOT NULL DEFAULT FALSE,
    management_route VARCHAR(120) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    resolution_note TEXT NULL,
    resolved_by BIGINT NULL,
    read_at DATETIME NULL,
    resolved_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_chatbot_handoffs_requester FOREIGN KEY (requester_id) REFERENCES users (id),
    CONSTRAINT fk_chatbot_handoffs_assignee FOREIGN KEY (assignee_id) REFERENCES users (id),
    CONSTRAINT fk_chatbot_handoffs_resolved_by FOREIGN KEY (resolved_by) REFERENCES users (id),
    INDEX idx_chatbot_handoffs_assignee_status (assignee_id, status, created_at),
    INDEX idx_chatbot_handoffs_requester_status (requester_id, status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
