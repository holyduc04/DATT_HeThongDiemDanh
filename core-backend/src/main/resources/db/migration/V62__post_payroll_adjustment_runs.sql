-- A source timesheet revision is needed to prove that an adjustment comparison
-- was calculated from a new locked snapshot rather than from the paid one.
ALTER TABLE payroll_revisions
    ADD COLUMN timesheet_revision_number INT NULL;

-- Shift definitions are mutable under the same ID. Old snapshots cannot be
-- backfilled from today's shift values without inventing historical evidence.
ALTER TABLE timesheet_daily_lines
    ADD COLUMN shift_snapshot_sha256 CHAR(64) NULL,
    ADD COLUMN calendar_snapshot_sha256 CHAR(64) NULL,
    ADD COLUMN employment_snapshot_sha256 CHAR(64) NULL;

-- Capture the whole effective salary/insurance/overtime policy chain, including
-- intra-month changes that the final PayrollLine policy IDs cannot represent.
ALTER TABLE payroll_lines
    ADD COLUMN policy_input_sha256 CHAR(64) NULL;

CREATE TABLE timesheet_attendance_inputs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    period_id BIGINT NOT NULL,
    revision_number INT NOT NULL,
    user_id BIGINT NOT NULL,
    work_date DATE NOT NULL,
    attendance_id BIGINT NOT NULL,
    input_sha256 CHAR(64) NOT NULL,
    base_input_sha256 CHAR(64) NOT NULL,
    context_sha256 CHAR(64) NOT NULL,
    attendance_status VARCHAR(50) NULL,
    check_in_at DATETIME(6) NULL,
    check_out_at DATETIME(6) NULL,
    total_minutes INT NULL,
    overtime_minutes INT NULL,
    CONSTRAINT uk_ts_attendance_input UNIQUE (period_id, revision_number, user_id, attendance_id),
    CONSTRAINT fk_ts_attendance_input_period FOREIGN KEY (period_id) REFERENCES timesheet_periods(id),
    CONSTRAINT fk_ts_attendance_input_user FOREIGN KEY (user_id) REFERENCES users(id),
    INDEX idx_ts_attendance_input_revision (period_id, revision_number, user_id, work_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- A period that is still on revision 1 has never been reopened. Other legacy
-- revisions remain unknown and must not be used as a proven adjustment base.
UPDATE payroll_revisions r
JOIN payroll_runs run ON run.id = r.run_id
JOIN timesheet_periods p ON p.id = run.timesheet_period_id
SET r.timesheet_revision_number = 1
WHERE p.current_revision = 1;

CREATE TABLE payroll_adjustment_runs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    case_id BIGINT NOT NULL,
    attempt_no INT NOT NULL,
    original_revision_id BIGINT NOT NULL,
    baseline_revision_id BIGINT NOT NULL,
    comparison_revision_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    original_line_id BIGINT NOT NULL,
    comparison_line_id BIGINT NOT NULL,
    source_timesheet_revision INT NOT NULL,
    source_decision_id BIGINT NOT NULL,
    source_status_at_calculation VARCHAR(40) NOT NULL,
    original_net_salary DECIMAL(15,2) NOT NULL,
    baseline_net_salary DECIMAL(15,2) NOT NULL,
    comparison_net_salary DECIMAL(15,2) NOT NULL,
    delta_amount DECIMAL(15,2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    content_hash CHAR(64) NOT NULL,
    state VARCHAR(24) NOT NULL DEFAULT 'CALCULATED',
    maker_id BIGINT NOT NULL,
    hr_confirmer_id BIGINT NULL,
    hr_confirmed_at DATETIME(6) NULL,
    approver_id BIGINT NULL,
    approved_at DATETIME(6) NULL,
    rejected_by BIGINT NULL,
    rejection_reason VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_adjustment_run_case FOREIGN KEY (case_id) REFERENCES payroll_adjustment_cases(id),
    CONSTRAINT fk_adjustment_run_original FOREIGN KEY (original_revision_id) REFERENCES payroll_revisions(id),
    CONSTRAINT fk_adjustment_run_baseline FOREIGN KEY (baseline_revision_id) REFERENCES payroll_revisions(id),
    CONSTRAINT fk_adjustment_run_comparison FOREIGN KEY (comparison_revision_id) REFERENCES payroll_revisions(id),
    CONSTRAINT fk_adjustment_run_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_adjustment_run_original_line
        FOREIGN KEY (original_line_id, original_revision_id, user_id)
        REFERENCES payroll_lines(id, payroll_revision_id, user_id),
    CONSTRAINT fk_adjustment_run_comparison_line
        FOREIGN KEY (comparison_line_id, comparison_revision_id, user_id)
        REFERENCES payroll_lines(id, payroll_revision_id, user_id),
    CONSTRAINT fk_adjustment_run_maker FOREIGN KEY (maker_id) REFERENCES users(id),
    CONSTRAINT fk_adjustment_run_source_decision FOREIGN KEY (source_decision_id) REFERENCES approval_decisions(id),
    CONSTRAINT uk_adjustment_run_case_attempt UNIQUE (case_id, attempt_no),
    CONSTRAINT uk_adjustment_run_comparison UNIQUE (original_revision_id, user_id, comparison_revision_id),
    INDEX idx_adjustment_run_chain (original_revision_id, user_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
