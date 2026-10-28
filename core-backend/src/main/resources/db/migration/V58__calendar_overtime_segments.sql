-- Historical policy rows describe daytime overtime. Night rates need a separate
-- company decision; no rate is inferred or seeded here.
ALTER TABLE overtime_rate_policies
    ADD COLUMN time_band VARCHAR(16) NOT NULL DEFAULT 'DAY',
    ADD CONSTRAINT chk_overtime_policy_time_band CHECK (time_band IN ('DAY', 'NIGHT'));

CREATE INDEX idx_overtime_policy_band_effective
    ON overtime_rate_policies (day_type, time_band, effective_from, effective_to);

-- A work-date summary can contain several day types and time bands. Preserve
-- exact source minutes and the rate selected for each calendar slice.
CREATE TABLE timesheet_overtime_segments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    period_id BIGINT NOT NULL,
    revision_number INT NOT NULL,
    user_id BIGINT NOT NULL,
    work_date DATE NOT NULL,
    source_anchor_date DATE NOT NULL,
    leave_request_id BIGINT NOT NULL,
    attendance_id BIGINT NOT NULL,
    segment_start_at DATETIME NOT NULL,
    segment_end_at DATETIME NOT NULL,
    overtime_minutes INT NOT NULL,
    day_type VARCHAR(16) NOT NULL,
    time_band VARCHAR(16) NOT NULL,
    policy_id BIGINT NOT NULL,
    CONSTRAINT fk_timesheet_ot_request FOREIGN KEY (leave_request_id) REFERENCES leave_requests(id),
    CONSTRAINT fk_timesheet_ot_attendance FOREIGN KEY (attendance_id) REFERENCES attendances(id),
    CONSTRAINT fk_timesheet_ot_policy FOREIGN KEY (policy_id) REFERENCES overtime_rate_policies(id),
    CONSTRAINT chk_timesheet_ot_minutes CHECK (overtime_minutes > 0),
    CONSTRAINT chk_timesheet_ot_range CHECK (segment_end_at > segment_start_at),
    CONSTRAINT chk_timesheet_ot_band CHECK (time_band IN ('DAY', 'NIGHT')),
    CONSTRAINT uq_timesheet_ot_source UNIQUE (period_id, revision_number, attendance_id, leave_request_id, segment_start_at),
    INDEX idx_timesheet_ot_period_user (period_id, revision_number, user_id, work_date)
);

ALTER TABLE timesheet_daily_lines DROP CHECK chk_timesheet_daily_ot_source;

ALTER TABLE payroll_overtime_segments
    DROP INDEX uq_payroll_ot_date,
    ADD COLUMN source_segment_id BIGINT NULL,
    ADD COLUMN source_anchor_date DATE NULL,
    ADD COLUMN segment_start_at DATETIME NULL,
    ADD COLUMN segment_end_at DATETIME NULL,
    ADD COLUMN overtime_minutes INT NULL,
    ADD COLUMN time_band VARCHAR(16) NOT NULL DEFAULT 'DAY',
    ADD CONSTRAINT fk_payroll_ot_source_segment FOREIGN KEY (source_segment_id) REFERENCES timesheet_overtime_segments(id),
    ADD CONSTRAINT chk_payroll_ot_band CHECK (time_band IN ('DAY', 'NIGHT')),
    ADD CONSTRAINT uq_payroll_ot_source UNIQUE (payroll_line_id, source_segment_id);
