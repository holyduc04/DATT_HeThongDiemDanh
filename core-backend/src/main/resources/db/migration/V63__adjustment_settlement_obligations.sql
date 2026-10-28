-- Adjustment obligations are separate from regular payroll payment_obligations.
-- A negative delta is a receivable, never a bank disbursement.
CREATE TABLE payroll_adjustment_obligations (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    run_id BIGINT NOT NULL,
    direction VARCHAR(10) NOT NULL,
    amount DECIMAL(15,2) NOT NULL,
    currency VARCHAR(10) NOT NULL,
    state VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    settled_at DATETIME(6) NULL,
    CONSTRAINT uk_adjustment_obligation_run UNIQUE (run_id),
    CONSTRAINT fk_adjustment_obligation_run FOREIGN KEY (run_id) REFERENCES payroll_adjustment_runs(id),
    CONSTRAINT fk_adjustment_obligation_creator FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT ck_adjustment_obligation_direction CHECK (direction IN ('PAY', 'RECOVER')),
    CONSTRAINT ck_adjustment_obligation_amount CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- One immutable transfer attempt per row; failed attempts remain available for audit.
CREATE TABLE payroll_adjustment_bank_orders (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    obligation_id BIGINT NOT NULL,
    attempt_number INT NOT NULL,
    order_code VARCHAR(80) NOT NULL,
    bank_provider VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    recipient_name VARCHAR(255) NOT NULL,
    recipient_account_name VARCHAR(150) NOT NULL,
    recipient_bank_name VARCHAR(120) NOT NULL,
    recipient_account_last4 CHAR(4) NOT NULL,
    recipient_account_hash CHAR(64) NOT NULL,
    amount DECIMAL(15,2) NOT NULL,
    currency VARCHAR(10) NOT NULL,
    payload_hash CHAR(64) NULL,
    signature TEXT NULL,
    created_by BIGINT NOT NULL,
    signed_by BIGINT NULL,
    signed_at DATETIME(6) NULL,
    exported_by BIGINT NULL,
    exported_at DATETIME(6) NULL,
    bank_transaction_id VARCHAR(100) NULL,
    evidence_reference VARCHAR(500) NULL,
    failure_reason VARCHAR(500) NULL,
    reconciled_by BIGINT NULL,
    reconciled_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_adjustment_bank_attempt UNIQUE (obligation_id, attempt_number),
    CONSTRAINT uk_adjustment_bank_order_code UNIQUE (order_code),
    CONSTRAINT fk_adjustment_bank_obligation FOREIGN KEY (obligation_id) REFERENCES payroll_adjustment_obligations(id),
    CONSTRAINT fk_adjustment_bank_creator FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT ck_adjustment_bank_amount CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payroll_adjustment_bank_evidence (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    event_id VARCHAR(100) NOT NULL,
    bank_provider VARCHAR(30) NOT NULL,
    bank_transaction_id VARCHAR(100) NOT NULL,
    event_status VARCHAR(10) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    payload_sha256 CHAR(64) NOT NULL,
    signed_payload TEXT NOT NULL,
    signature TEXT NOT NULL,
    signing_key_sha256 CHAR(64) NOT NULL,
    received_by BIGINT NOT NULL,
    received_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_adjustment_bank_event UNIQUE (bank_provider, event_id),
    CONSTRAINT uk_adjustment_bank_transaction UNIQUE (bank_provider, bank_transaction_id),
    CONSTRAINT uk_adjustment_bank_order_result UNIQUE (order_id),
    CONSTRAINT fk_adjustment_bank_evidence_order FOREIGN KEY (order_id) REFERENCES payroll_adjustment_bank_orders(id),
    CONSTRAINT fk_adjustment_bank_evidence_receiver FOREIGN KEY (received_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Human-supplied recovery documents are leads for manual reconciliation, not proof of receipt.
CREATE TABLE payroll_adjustment_recovery_evidence (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    obligation_id BIGINT NOT NULL,
    evidence_kind VARCHAR(24) NOT NULL,
    reference_code VARCHAR(150) NOT NULL,
    document_sha256 CHAR(64) NOT NULL,
    note VARCHAR(500) NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'UNVERIFIED',
    reported_by BIGINT NOT NULL,
    reported_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_adjustment_recovery_reference UNIQUE (obligation_id, reference_code),
    CONSTRAINT fk_adjustment_recovery_obligation FOREIGN KEY (obligation_id) REFERENCES payroll_adjustment_obligations(id),
    CONSTRAINT fk_adjustment_recovery_reporter FOREIGN KEY (reported_by) REFERENCES users(id),
    CONSTRAINT ck_adjustment_recovery_kind CHECK (evidence_kind IN ('BANK_CREDIT', 'SET_OFF'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
