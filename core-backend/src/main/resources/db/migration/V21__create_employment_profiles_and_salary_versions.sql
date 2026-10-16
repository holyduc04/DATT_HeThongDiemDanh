-- ==============================================================================
-- Flyway Migration V21: Create Employment Profiles, Salary Versions & Bank Accounts
-- ==============================================================================

-- 1. Bảng Hồ Sơ Việc Làm Nhân Sự (Employment Profiles)
-- Tách biệt trạng thái việc làm, thời hạn ESS sau thôi việc khỏi bảng định danh users
CREATE TABLE IF NOT EXISTS employment_profiles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    employment_status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE, PROBATION, SUSPENDED, TERMINATED
    start_date DATE NOT NULL,
    end_date DATE NULL,
    probation_end_date DATE NULL,
    ess_access_until DATETIME NULL,
    notes TEXT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_emp_profile_tenant_user UNIQUE (tenant_id, user_id),
    INDEX idx_emp_profile_status (tenant_id, employment_status),
    INDEX idx_emp_profile_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 2. Bảng Lịch Sử Lương Hợp Đồng & Phụ Cấp (Contract Salary Versions)
-- Phân tách lương thỏa thuận theo hợp đồng khỏi bảng lương tháng
CREATE TABLE IF NOT EXISTS contract_salary_versions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    version_number INT NOT NULL DEFAULT 1,
    base_salary DECIMAL(15,2) NOT NULL,
    allowance DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE', -- DRAFT, PENDING_APPROVAL, ACTIVE, SUPERSEDED, CANCELLED
    effective_date DATE NOT NULL,
    approved_by BIGINT NULL,
    approved_at DATETIME NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_salary_ver_tenant_user_ver UNIQUE (tenant_id, user_id, version_number),
    INDEX idx_salary_ver_status (tenant_id, user_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 3. Bảng Tài Khoản Ngân Hàng Nhân Viên (Employee Bank Accounts)
-- Lưu trữ 4 số cuối (account_last4) phục vụ mask hiển thị và tài khoản chính thức thụ hưởng
CREATE TABLE IF NOT EXISTS employee_bank_accounts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    account_number_encrypted VARCHAR(255) NULL,
    account_last4 VARCHAR(8) NOT NULL,
    account_name VARCHAR(150) NOT NULL,
    bank_name VARCHAR(120) NOT NULL,
    bank_bin VARCHAR(16) NULL,
    is_primary BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(24) NOT NULL DEFAULT 'VERIFIED', -- PENDING, VERIFIED, REJECTED
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_emp_bank_user (tenant_id, user_id, is_primary)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 4. Tự động đồng bộ (Backfill) dữ liệu từ bảng users hiện có
-- Schema legacy V19 không có users.created_at. Không suy diễn ngày onboarding;
-- backfill dùng ngày migration và phải được phân loại lại khi chuyển sang employment_spells.
INSERT IGNORE INTO employment_profiles (tenant_id, user_id, employment_status, start_date, created_at)
SELECT tenant_id, id, 
       CASE 
           WHEN status = 'INACTIVE' THEN 'TERMINATED'
           WHEN status = 'PROBATION' THEN 'PROBATION'
           ELSE 'ACTIVE'
       END,
CURRENT_DATE,
       CURRENT_TIMESTAMP
FROM users
WHERE tenant_id IS NOT NULL;

INSERT IGNORE INTO contract_salary_versions (tenant_id, user_id, version_number, base_salary, allowance, status, effective_date, approved_at)
SELECT tenant_id, id, 1, COALESCE(base_salary, 0.00), 0.00, 'ACTIVE',
CURRENT_DATE,
       CURRENT_TIMESTAMP
FROM users
WHERE tenant_id IS NOT NULL AND base_salary IS NOT NULL AND base_salary > 0;

INSERT IGNORE INTO employee_bank_accounts (tenant_id, user_id, account_last4, account_name, bank_name, bank_bin, is_primary, status)
SELECT tenant_id, id, 
       RIGHT(bank_account_number, 4),
       COALESCE(bank_account_name, full_name),
       COALESCE(bank_name, 'NGÂN HÀNG'),
       bank_bin,
       TRUE,
       'VERIFIED'
FROM users
WHERE tenant_id IS NOT NULL 
  AND bank_account_number IS NOT NULL 
  AND CHAR_LENGTH(TRIM(bank_account_number)) >= 4;
