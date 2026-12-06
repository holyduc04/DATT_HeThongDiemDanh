ALTER TABLE chatbot_exemplars
    ADD COLUMN recipe_type VARCHAR(30) NOT NULL DEFAULT 'QUERY_PLAN',
    ADD COLUMN tool_recipe_json TEXT NULL,
    ADD COLUMN negative_feedback INT NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS chatbot_response_patterns (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    situation_signature VARCHAR(200) NOT NULL,
    template_text TEXT NOT NULL,
    required_placeholders TEXT NULL,
    usage_count INT NOT NULL DEFAULT 1,
    positive_feedback INT NOT NULL DEFAULT 1,
    negative_feedback INT NOT NULL DEFAULT 0,
    quality_score DOUBLE NOT NULL DEFAULT 1.0,
    is_verified BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_crp_signature_verified (situation_signature, is_verified, is_active)
);
