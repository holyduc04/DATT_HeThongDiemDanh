-- ==============================================================================
-- Migration V24: Phân hệ Tính lương & Phê duyệt Tiền lương (Payroll SoD)
-- Maker (Tính lương) - Checker (Thẩm tra) - Approver (Phê duyệt)
-- ==============================================================================

CREATE TABLE IF NOT EXISTS payroll_runs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    timesheet_period_id BIGINT NOT NULL,
    run_type VARCHAR(24) NOT NULL DEFAULT 'REGULAR',
    run_no INT NOT NULL DEFAULT 1,
    status VARCHAR(24) NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_payroll_run_period_type_no UNIQUE (tenant_id, timesheet_period_id, run_type, run_no),
    INDEX idx_payroll_run_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS payroll_revisions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    run_id BIGINT NOT NULL,
    revision_number INT NOT NULL,
    state VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
    content_hash VARCHAR(64) NULL,
    maker_id BIGINT NULL,
    checker_id BIGINT NULL,
    approver_id BIGINT NULL,
    verified_at DATETIME NULL,
    approved_at DATETIME NULL,
    rejection_reason VARCHAR(500) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_payroll_rev_run_rev UNIQUE (tenant_id, run_id, revision_number),
    INDEX idx_payroll_rev_run (run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS payroll_lines (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    payroll_revision_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    base_salary DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    allowance DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    ot_salary DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    deductions DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    net_salary DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_payroll_line_rev_user UNIQUE (tenant_id, payroll_revision_id, user_id),
    INDEX idx_payroll_line_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
