ALTER TABLE salary_advances
    ADD COLUMN bank_provider VARCHAR(30) NULL,
    ADD COLUMN bank_event_id VARCHAR(100) NULL,
    ADD COLUMN bank_transaction_id VARCHAR(120) NULL,
    ADD COLUMN bank_evidence_reference VARCHAR(500) NULL,
    ADD COLUMN bank_verified_at DATETIME NULL,
    ADD COLUMN disbursement_failure_reason VARCHAR(500) NULL;

CREATE TABLE salary_advance_bank_result_evidence (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_id VARCHAR(100) NOT NULL,
    advance_id BIGINT NOT NULL,
    bank_provider VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL,
    payload_sha256 CHAR(64) NOT NULL,
    signed_payload TEXT NOT NULL,
    signature TEXT NOT NULL,
    signing_key_sha256 CHAR(64) NOT NULL,
    received_by_user_id BIGINT NOT NULL,
    received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_salary_advance_bank_event UNIQUE (bank_provider, event_id),
    CONSTRAINT fk_salary_advance_bank_result_advance FOREIGN KEY (advance_id) REFERENCES salary_advances(id),
    CONSTRAINT fk_salary_advance_bank_result_operator FOREIGN KEY (received_by_user_id) REFERENCES users(id),
    INDEX idx_salary_advance_bank_result_advance (advance_id)
);

-- Legacy manual confirmations lack a verifiable bank response. Keep their references,
-- but exclude them from salary deductions until separately reconciled with the bank.
UPDATE salary_advances
SET disbursement_status = 'UNVERIFIED'
WHERE disbursement_status = 'DISBURSED';
