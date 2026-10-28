-- Recovery can settle an approved adjustment only after a second accountant
-- verifies an amount-bearing document. Existing V63 evidence remains
-- unverified because its amount and occurrence time cannot be inferred.
ALTER TABLE payroll_adjustment_recovery_evidence
    ADD COLUMN recovered_amount DECIMAL(15,2) NULL AFTER document_sha256,
    ADD COLUMN currency VARCHAR(10) NULL AFTER recovered_amount,
    ADD COLUMN occurred_at DATETIME(6) NULL AFTER currency,
    ADD COLUMN verified_by BIGINT NULL AFTER reported_at,
    ADD COLUMN verified_at DATETIME(6) NULL AFTER verified_by,
    ADD COLUMN verification_note VARCHAR(500) NULL AFTER verified_at,
    ADD CONSTRAINT fk_adjustment_recovery_verifier FOREIGN KEY (verified_by) REFERENCES users(id),
    ADD CONSTRAINT ck_adjustment_recovery_amount CHECK (recovered_amount IS NULL OR recovered_amount > 0);

CREATE INDEX idx_adjustment_recovery_status
    ON payroll_adjustment_recovery_evidence (obligation_id, status);
