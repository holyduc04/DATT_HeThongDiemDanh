-- A late request is authorized before a paid timesheet is opened. The original
-- payroll and timesheet snapshots remain immutable.
CREATE TABLE timesheet_late_request_intakes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    attempt_no INT NOT NULL,
    period_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    source_kind VARCHAR(32) NOT NULL,
    request_kind VARCHAR(16) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    attendance_id BIGINT NULL,
    ot_shift_id BIGINT NULL,
    ot_start_at DATETIME(6) NULL,
    ot_end_at DATETIME(6) NULL,
    attendance_key BIGINT GENERATED ALWAYS AS (COALESCE(attendance_id, 0)) STORED,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'REQUESTED',
    submitted_by BIGINT NOT NULL,
    authorized_by BIGINT NULL,
    authorized_at DATETIME(6) NULL,
    expires_at DATETIME(6) NOT NULL,
    opened_revision INT NULL,
    opened_at DATETIME(6) NULL,
    source_id BIGINT NULL,
    adjustment_case_id BIGINT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_late_request_intake_source UNIQUE
        (period_id, user_id, source_kind, request_kind, start_date, end_date, attendance_key, attempt_no),
    CONSTRAINT chk_late_request_intake_kind CHECK (
        (source_kind='LEAVE' AND request_kind IN ('LEAVE','OVERTIME') AND attendance_id IS NULL)
        OR (source_kind='ATTENDANCE_CORRECTION' AND request_kind='CORRECTION'
            AND attendance_id IS NOT NULL AND start_date=end_date)
    ),
    CONSTRAINT chk_late_request_intake_state CHECK (
        status IN ('REQUESTED','AUTHORIZED','OPENED','SUBMITTED','REJECTED','EXPIRED')
    ),
    CONSTRAINT fk_late_request_intake_period FOREIGN KEY (period_id) REFERENCES timesheet_periods(id),
    CONSTRAINT fk_late_request_intake_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_late_request_intake_attendance FOREIGN KEY (attendance_id) REFERENCES attendances(id),
    CONSTRAINT fk_late_request_intake_ot_shift FOREIGN KEY (ot_shift_id) REFERENCES shifts(id),
    CONSTRAINT fk_late_request_intake_submitter FOREIGN KEY (submitted_by) REFERENCES users(id),
    CONSTRAINT fk_late_request_intake_authorizer FOREIGN KEY (authorized_by) REFERENCES users(id),
    CONSTRAINT fk_late_request_intake_case FOREIGN KEY (adjustment_case_id) REFERENCES payroll_adjustment_cases(id),
    INDEX idx_late_request_intake_status (period_id, status, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE timesheet_adjustment_openings
    ADD COLUMN pre_intake_id BIGINT NULL AFTER case_id,
    ADD CONSTRAINT fk_timesheet_adjustment_opening_pre_intake
        FOREIGN KEY (pre_intake_id) REFERENCES timesheet_late_request_intakes(id),
    ADD CONSTRAINT uk_timesheet_adjustment_opening_pre_intake UNIQUE (pre_intake_id),
    ADD CONSTRAINT chk_timesheet_adjustment_opening_source
        CHECK ((case_id IS NOT NULL AND pre_intake_id IS NULL)
            OR (case_id IS NULL AND pre_intake_id IS NOT NULL));
