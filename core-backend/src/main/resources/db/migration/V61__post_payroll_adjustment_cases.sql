-- An intake record for discrepancies discovered after a payroll revision was
-- approved or paid. It is deliberately not a payable/receivable: money may
-- only be recognized after a separately approved recalculation and settlement.
-- Enforce that an optional original line belongs to the same revision and user.
ALTER TABLE payroll_lines
    ADD CONSTRAINT uk_adjustment_line_revision_user UNIQUE (id, payroll_revision_id, user_id);

CREATE TABLE payroll_adjustment_cases (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    payroll_revision_id BIGINT NOT NULL,
    payroll_line_id BIGINT NULL,
    user_id BIGINT NOT NULL,
    source_kind VARCHAR(32) NOT NULL,
    source_id BIGINT NOT NULL,
    case_kind VARCHAR(32) NOT NULL,
    source_status_at_intake VARCHAR(40) NOT NULL,
    original_revision_hash CHAR(64) NULL,
    original_net_salary DECIMAL(15,2) NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'AWAITING_CALCULATION',
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_adjustment_case_revision FOREIGN KEY (payroll_revision_id) REFERENCES payroll_revisions(id),
    CONSTRAINT fk_adjustment_case_line_owner
        FOREIGN KEY (payroll_line_id, payroll_revision_id, user_id)
        REFERENCES payroll_lines(id, payroll_revision_id, user_id),
    CONSTRAINT fk_adjustment_case_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_adjustment_case_creator FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT uk_adjustment_case_source UNIQUE (payroll_revision_id, user_id, source_kind, source_id, case_kind),
    INDEX idx_adjustment_case_user (user_id, created_at),
    INDEX idx_adjustment_case_revision (payroll_revision_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
