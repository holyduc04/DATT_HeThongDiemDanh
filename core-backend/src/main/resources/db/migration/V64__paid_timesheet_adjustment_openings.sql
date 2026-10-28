-- A paid regular revision stays immutable. Each reopened timesheet revision has
-- one structured authorization and can be traced back to its original payroll.
CREATE TABLE timesheet_adjustment_openings (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    period_id BIGINT NOT NULL,
    revision_number INT NOT NULL,
    previous_revision_number INT NOT NULL,
    original_paid_revision_id BIGINT NOT NULL,
    case_id BIGINT NULL,
    reason VARCHAR(500) NOT NULL,
    opened_by BIGINT NOT NULL,
    opened_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_timesheet_adjustment_opening_revision UNIQUE (period_id, revision_number),
    CONSTRAINT fk_timesheet_adjustment_opening_revision
        FOREIGN KEY (period_id, revision_number) REFERENCES timesheet_revisions(period_id, revision_number),
    CONSTRAINT fk_timesheet_adjustment_opening_paid
        FOREIGN KEY (original_paid_revision_id) REFERENCES payroll_revisions(id),
    CONSTRAINT fk_timesheet_adjustment_opening_case
        FOREIGN KEY (case_id) REFERENCES payroll_adjustment_cases(id),
    CONSTRAINT fk_timesheet_adjustment_opening_actor
        FOREIGN KEY (opened_by) REFERENCES users(id),
    INDEX idx_timesheet_adjustment_opening_case (case_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
