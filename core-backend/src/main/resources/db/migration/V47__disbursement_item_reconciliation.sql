-- Store the bank result and operator attestation separately for every recipient.
ALTER TABLE disbursement_items
    ADD COLUMN recipient_user_id BIGINT NULL,
    ADD COLUMN recipient_name VARCHAR(255) NULL,
    ADD COLUMN recipient_account_name VARCHAR(150) NULL,
    ADD COLUMN recipient_bank_name VARCHAR(120) NULL,
    ADD COLUMN recipient_account_last4 VARCHAR(4) NULL,
    ADD COLUMN recipient_account_hash VARCHAR(64) NULL,
    ADD COLUMN bank_transaction_id VARCHAR(100) NULL,
    ADD COLUMN evidence_reference VARCHAR(500) NULL,
    ADD COLUMN failure_reason VARCHAR(500) NULL,
    ADD COLUMN reconciled_by_user_id BIGINT NULL,
    ADD COLUMN reconciled_at DATETIME NULL;

CREATE INDEX idx_disb_item_bank_transaction ON disbursement_items (bank_transaction_id);
