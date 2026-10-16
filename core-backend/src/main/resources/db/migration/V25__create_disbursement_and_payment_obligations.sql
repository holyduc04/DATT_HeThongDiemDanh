-- ==============================================================================
-- Migration V25: Phân hệ Lệnh chi, Nghĩa vụ thanh toán & Chống chi trùng (Disbursement)
-- ==============================================================================

ALTER TABLE bank_disbursement_orders
    ADD COLUMN created_by_user_id BIGINT NULL AFTER signed_by_name,
    ADD COLUMN payroll_revision_id BIGINT NULL AFTER period_id;

CREATE TABLE IF NOT EXISTS payment_obligations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    payroll_line_id BIGINT NOT NULL,
    payroll_revision_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    amount DECIMAL(15,2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING', -- PENDING, RESERVED, PAID, CANCELLED
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_obligation_line_rev UNIQUE (tenant_id, payroll_line_id, payroll_revision_id),
    INDEX idx_obligation_tenant_status (tenant_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS disbursement_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    obligation_id BIGINT NOT NULL,
    amount DECIMAL(15,2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    status VARCHAR(24) NOT NULL DEFAULT 'RESERVED', -- RESERVED, EXPORTED, SUCCESS, FAILED
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_disb_item_obligation UNIQUE (tenant_id, obligation_id),
    INDEX idx_disb_item_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
