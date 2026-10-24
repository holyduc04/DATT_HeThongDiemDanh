-- A payroll revision snapshots approved advances once per employee. Recalculation
-- creates a new revision; only an approved revision can be disbursed.
ALTER TABLE payroll_lines
    ADD COLUMN advance_amount DECIMAL(15,2) NOT NULL DEFAULT 0 AFTER deductions,
    ADD CONSTRAINT chk_payroll_advance_nonnegative CHECK (advance_amount >= 0);

-- Revision orders do not belong to the retired payroll_periods table. Preserve
-- period_id for historical orders; new orders are keyed by payroll_revision_id.
ALTER TABLE bank_disbursement_orders
    MODIFY COLUMN period_id BIGINT NULL,
    ADD CONSTRAINT fk_disbursement_payroll_revision
        FOREIGN KEY (payroll_revision_id) REFERENCES payroll_revisions(id),
    ADD CONSTRAINT uk_disbursement_payroll_revision UNIQUE (payroll_revision_id);
