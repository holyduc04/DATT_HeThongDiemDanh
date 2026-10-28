-- Historical date-only OT cannot authorize or pay an unverified time interval.
ALTER TABLE leave_requests
    ADD COLUMN request_kind VARCHAR(16) NULL,
    ADD COLUMN leave_reason VARCHAR(40) NULL,
    ADD COLUMN ot_shift_id BIGINT NULL,
    ADD COLUMN ot_start_at DATETIME NULL,
    ADD COLUMN ot_end_at DATETIME NULL,
    ADD CONSTRAINT chk_leave_ot_interval CHECK (ot_start_at IS NULL OR (ot_end_at IS NOT NULL AND ot_end_at > ot_start_at));

UPDATE leave_requests SET request_kind = CASE WHEN type IN ('OT', 'TANG_CA', 'OVERTIME')
    THEN 'OVERTIME' ELSE 'LEAVE' END,
    leave_reason = CASE WHEN type IN ('OT', 'TANG_CA', 'OVERTIME') THEN NULL ELSE type END;
ALTER TABLE leave_requests MODIFY COLUMN request_kind VARCHAR(16) NOT NULL;
ALTER TABLE leave_requests ADD CONSTRAINT chk_leave_request_kind
    CHECK ((request_kind = 'LEAVE' AND leave_reason IS NOT NULL)
        OR (request_kind = 'OVERTIME' AND leave_reason IS NULL));

CREATE TABLE overtime_rate_policies (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    day_type VARCHAR(16) NOT NULL,
    multiplier DECIMAL(5,2) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    source_note VARCHAR(500) NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_overtime_policy_creator FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT chk_overtime_policy_day_type CHECK (day_type IN ('WORKDAY', 'REST_DAY', 'HOLIDAY')),
    CONSTRAINT chk_overtime_policy_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT chk_overtime_policy_floor CHECK (
        (day_type = 'WORKDAY' AND multiplier >= 1.50) OR
        (day_type = 'REST_DAY' AND multiplier >= 2.00) OR
        (day_type = 'HOLIDAY' AND multiplier >= 4.00)),
    INDEX idx_overtime_policy_effective (day_type, effective_from, effective_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE timesheet_daily_lines
    ADD COLUMN overtime_day_type VARCHAR(16) NULL,
    ADD COLUMN overtime_policy_id BIGINT NULL,
    ADD CONSTRAINT fk_timesheet_daily_ot_policy FOREIGN KEY (overtime_policy_id) REFERENCES overtime_rate_policies(id),
    ADD CONSTRAINT chk_timesheet_daily_ot_source CHECK (
        overtime_hours = 0 OR (overtime_day_type IS NOT NULL AND overtime_policy_id IS NOT NULL));

CREATE TABLE payroll_overtime_segments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    payroll_line_id BIGINT NOT NULL,
    work_date DATE NOT NULL,
    overtime_hours DECIMAL(10,2) NOT NULL,
    day_type VARCHAR(16) NOT NULL,
    policy_id BIGINT NOT NULL,
    multiplier DECIMAL(5,2) NOT NULL,
    hourly_wage DECIMAL(15,4) NOT NULL,
    earned_amount DECIMAL(15,2) NOT NULL,
    salary_version_id BIGINT NOT NULL,
    CONSTRAINT fk_payroll_ot_line FOREIGN KEY (payroll_line_id) REFERENCES payroll_lines(id),
    CONSTRAINT fk_payroll_ot_policy FOREIGN KEY (policy_id) REFERENCES overtime_rate_policies(id),
    CONSTRAINT fk_payroll_ot_salary FOREIGN KEY (salary_version_id) REFERENCES contract_salary_versions(id),
    CONSTRAINT uq_payroll_ot_date UNIQUE (payroll_line_id, work_date),
    CONSTRAINT chk_payroll_ot_amount CHECK (overtime_hours > 0 AND hourly_wage > 0 AND earned_amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
