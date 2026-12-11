ALTER TABLE bank_reconciliation_jobs
    ADD COLUMN expected_settlement_at TIMESTAMP NULL AFTER started_at;
