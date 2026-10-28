CREATE TABLE bank_disbursement_result_evidence (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_id VARCHAR(100) NOT NULL,
    order_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    bank_provider VARCHAR(30) NOT NULL,
    payload_sha256 CHAR(64) NOT NULL,
    signed_payload TEXT NOT NULL,
    signature TEXT NOT NULL,
    signing_key_sha256 CHAR(64) NOT NULL,
    received_by_user_id BIGINT NOT NULL,
    received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_bank_disbursement_event UNIQUE (bank_provider, event_id),
    CONSTRAINT fk_bank_disbursement_result_order FOREIGN KEY (order_id) REFERENCES bank_disbursement_orders(id),
    CONSTRAINT fk_bank_disbursement_result_item FOREIGN KEY (item_id) REFERENCES disbursement_items(id)
);

CREATE INDEX idx_bank_disbursement_result_order ON bank_disbursement_result_evidence (order_id);
