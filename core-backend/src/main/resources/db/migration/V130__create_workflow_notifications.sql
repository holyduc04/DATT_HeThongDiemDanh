-- Bang luu thong bao luong nghiep vu (realtime STOMP + luu ben cho nguoi dung offline)
CREATE TABLE IF NOT EXISTS workflow_notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recipient_user_id BIGINT NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    module VARCHAR(32) NOT NULL,
    title VARCHAR(200) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    action_url VARCHAR(255) NULL,
    entity_type VARCHAR(64) NULL,
    entity_id BIGINT NULL,
    severity VARCHAR(20) NOT NULL DEFAULT 'INFO',
    is_read TINYINT(1) NOT NULL DEFAULT 0,
    read_at TIMESTAMP NULL DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_workflow_notif_recipient FOREIGN KEY (recipient_user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_workflow_notif_recipient_read_created
    ON workflow_notifications (recipient_user_id, is_read, created_at DESC);
