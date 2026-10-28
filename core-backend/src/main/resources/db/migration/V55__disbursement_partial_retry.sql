ALTER TABLE disbursement_items
    ADD COLUMN active_attempt BOOLEAN NOT NULL DEFAULT TRUE;

CREATE INDEX idx_disbursement_active_attempt ON disbursement_items (order_id, active_attempt);
