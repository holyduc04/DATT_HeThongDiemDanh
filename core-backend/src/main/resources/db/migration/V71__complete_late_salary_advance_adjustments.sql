-- A payroll adjustment run may be proved by either an approval decision or a
-- signed bank event. Keep the two evidence domains explicit.
ALTER TABLE payroll_adjustment_runs
    DROP FOREIGN KEY fk_adjustment_run_source_decision,
    MODIFY source_decision_id BIGINT NULL,
    ADD COLUMN source_bank_evidence_id BIGINT NULL AFTER source_decision_id,
    ADD CONSTRAINT fk_adjustment_run_source_decision_v71
        FOREIGN KEY (source_decision_id) REFERENCES approval_decisions(id),
    ADD CONSTRAINT fk_adjustment_run_bank_evidence
        FOREIGN KEY (source_bank_evidence_id) REFERENCES salary_advance_bank_result_evidence(id),
    ADD CONSTRAINT chk_adjustment_run_evidence CHECK (
        (source_decision_id IS NOT NULL AND source_bank_evidence_id IS NULL)
        OR (source_decision_id IS NULL AND source_bank_evidence_id IS NOT NULL)
    );
