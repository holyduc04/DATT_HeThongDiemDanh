-- One auditable row per person and work date for each locked timesheet revision.
CREATE TABLE timesheet_daily_lines (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    period_id BIGINT NOT NULL,
    revision_number INT NOT NULL,
    user_id BIGINT NOT NULL,
    work_date DATE NOT NULL,
    department_id BIGINT NULL,
    standard_hours DECIMAL(10,2) NOT NULL DEFAULT 0,
    actual_hours DECIMAL(10,2) NOT NULL DEFAULT 0,
    paid_hours DECIMAL(10,2) NOT NULL DEFAULT 0,
    unpaid_hours DECIMAL(10,2) NOT NULL DEFAULT 0,
    overtime_hours DECIMAL(10,2) NOT NULL DEFAULT 0,
    unpaid_leave_workday BOOLEAN NOT NULL DEFAULT FALSE,
    late_minutes INT NOT NULL DEFAULT 0,
    early_minutes INT NOT NULL DEFAULT 0,
    source_status VARCHAR(32) NOT NULL,
    source_reference VARCHAR(1000) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_timesheet_daily_rev_user_date UNIQUE (period_id, revision_number, user_id, work_date),
    CONSTRAINT chk_timesheet_daily_hours CHECK (
        standard_hours >= 0 AND actual_hours >= 0 AND paid_hours >= 0
        AND unpaid_hours >= 0 AND overtime_hours >= 0
        AND paid_hours <= standard_hours AND unpaid_hours <= standard_hours
        AND overtime_hours <= actual_hours
        AND late_minutes >= 0 AND early_minutes >= 0
    ),
    INDEX idx_timesheet_daily_user_date (user_id, work_date),
    CONSTRAINT fk_timesheet_daily_period FOREIGN KEY (period_id) REFERENCES timesheet_periods(id),
    CONSTRAINT fk_timesheet_daily_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE timesheet_lines
    ADD COLUMN paid_hours DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER actual_hours,
    ADD COLUMN unpaid_hours DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER paid_hours,
    ADD COLUMN unpaid_leave_workdays INT NOT NULL DEFAULT 0 AFTER unpaid_hours,
    ADD COLUMN nominal_workdays INT NOT NULL DEFAULT 0 AFTER unpaid_leave_workdays;

ALTER TABLE timesheet_lines
    ADD CONSTRAINT chk_timesheet_line_daily_totals CHECK (
        standard_hours >= 0 AND actual_hours >= 0 AND paid_hours >= 0
        AND unpaid_hours >= 0 AND ot_hours >= 0
        AND paid_hours <= standard_hours AND unpaid_hours <= standard_hours
        AND unpaid_leave_workdays >= 0 AND nominal_workdays >= 0
        AND late_minutes >= 0 AND early_minutes >= 0
    );
