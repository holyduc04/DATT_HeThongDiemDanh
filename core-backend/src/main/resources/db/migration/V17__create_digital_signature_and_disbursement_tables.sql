-- ==============================================================================
-- Flyway Migration V17: Create Digital Signature & Bank Disbursement Tables
-- ==============================================================================

-- 1. Bổ sung thông tin tài khoản ngân hàng thụ hưởng cho nhân viên
ALTER TABLE users 
    ADD COLUMN bank_account_number VARCHAR(30) NULL AFTER base_salary,
    ADD COLUMN bank_account_name VARCHAR(150) NULL AFTER bank_account_number,
    ADD COLUMN bank_name VARCHAR(100) NULL AFTER bank_account_name,
    ADD COLUMN bank_bin VARCHAR(10) NULL AFTER bank_name;

-- 2. Bảng cấu hình kết nối ngân hàng của từng Tenant (Multi-Tenant Bank Configuration)
CREATE TABLE IF NOT EXISTS tenant_bank_configs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    bank_provider VARCHAR(30) NOT NULL DEFAULT 'VIETINBANK', -- VIETINBANK, VIETCOMBANK, SEPAY
    corporate_account_no VARCHAR(30) NULL,
    corporate_account_name VARCHAR(150) NULL,
    client_id VARCHAR(150) NULL,
    client_secret VARCHAR(500) NULL,       -- Mã hóa AES-256
    public_key TEXT NULL,                  -- Định dạng RSA X.509 PEM
    private_key TEXT NULL,                 -- Mã hóa AES-256
    bank_public_key TEXT NULL,             -- Khóa công khai của Ngân hàng
    api_endpoint VARCHAR(255) NULL,
    webhook_secret VARCHAR(255) NULL,      -- Mã hóa AES-256
    is_default BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_tenant_bank_provider UNIQUE (tenant_id, bank_provider),
    INDEX idx_tenant_bank_config_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 3. Bảng Lệnh chi lương & Chữ ký số (Bank Disbursement Orders)
CREATE TABLE IF NOT EXISTS bank_disbursement_orders (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL,
    order_code VARCHAR(50) NOT NULL,
    bank_provider VARCHAR(30) NOT NULL DEFAULT 'VIETINBANK',
    total_amount BIGINT NOT NULL,
    total_recipients INT NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,     -- SHA-256 canonical hash
    signature TEXT NOT NULL,                -- Base64 RSA-SHA256 digital signature
    signed_by_user_id BIGINT NOT NULL,
    signed_by_name VARCHAR(150) NOT NULL,
    signed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    bank_transaction_id VARCHAR(100) NULL,  -- FT code từ Ngân hàng
    status VARCHAR(30) NOT NULL DEFAULT 'SIGNED', -- SIGNED, PROCESSING, SUCCESS, FAILED
    error_details TEXT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_disbursement_order_code UNIQUE (order_code),
    CONSTRAINT uk_disbursement_order_period UNIQUE (tenant_id, period_id),
    CONSTRAINT fk_disbursement_order_period FOREIGN KEY (period_id) REFERENCES payroll_periods (id) ON DELETE CASCADE,
    INDEX idx_disbursement_order_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
