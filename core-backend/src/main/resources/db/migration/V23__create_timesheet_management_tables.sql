-- ==============================================================================
-- Migration V23: Phân hệ Bảng công & Xác nhận Phòng ban (Timesheet Management)
-- Quản lý kỳ công, revision, xác nhận cấp phòng ban và bản chụp công tổng hợp
-- ==============================================================================

CREATE TABLE IF NOT EXISTS timesheet_periods (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    month INT NOT NULL,
    year INT NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'OPEN',
    current_revision INT NOT NULL DEFAULT 1,
    locked_at DATETIME NULL,
    locked_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_timesheet_period_tenant_month_year UNIQUE (tenant_id, month, year),
    INDEX idx_timesheet_period_tenant_status (tenant_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timesheet_revisions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL,
    revision_number INT NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
    content_hash VARCHAR(64) NULL,
    locked_at DATETIME NULL,
    locked_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_timesheet_rev_period_rev UNIQUE (tenant_id, period_id, revision_number),
    INDEX idx_timesheet_rev_period (period_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timesheet_dept_confirmations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL,
    revision_number INT NOT NULL DEFAULT 1,
    department_id BIGINT NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    confirmed_by BIGINT NULL,
    confirmed_at DATETIME NULL,
    note VARCHAR(500) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_timesheet_dept_conf UNIQUE (tenant_id, period_id, revision_number, department_id),
    INDEX idx_timesheet_conf_dept (department_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timesheet_lines (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL,
    revision_number INT NOT NULL DEFAULT 1,
    user_id BIGINT NOT NULL,
    department_id BIGINT NULL,
    standard_hours DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    actual_hours DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    late_minutes INT NOT NULL DEFAULT 0,
    early_minutes INT NOT NULL DEFAULT 0,
    leave_days DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    ot_hours DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_timesheet_line_rev_user UNIQUE (tenant_id, period_id, revision_number, user_id),
    INDEX idx_timesheet_line_dept (department_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
