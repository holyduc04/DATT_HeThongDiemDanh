-- Quỹ phép theo năm; opening_days là số dư còn lại tại lúc chuyển đổi từ users.leave_balance.
CREATE TABLE IF NOT EXISTS annual_leave_periods (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    leave_year INT NOT NULL,
    granted_days INT NOT NULL DEFAULT 0,
    carryover_days INT NOT NULL DEFAULT 0,
    adjustment_days INT NOT NULL DEFAULT 0,
    opening_days INT NOT NULL DEFAULT 0,
    source_note VARCHAR(500) NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_annual_leave_user_year UNIQUE (user_id, leave_year),
    CONSTRAINT fk_annual_leave_period_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_annual_leave_amount CHECK (granted_days >= 0 AND carryover_days >= 0 AND opening_days >= 0
        AND opening_days + granted_days + carryover_days + adjustment_days >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Mốc chuyển đổi của dự án là năm 2026; không dùng năm chạy migration để tránh cấp lại phép cũ ở năm sau.
INSERT INTO annual_leave_periods (user_id, leave_year, opening_days, source_note)
SELECT id, 2026, COALESCE(leave_balance, 0), 'Số dư chuyển từ users.leave_balance tại V42'
FROM users WHERE 1 = 1
ON DUPLICATE KEY UPDATE opening_days = opening_days;

-- MySQL giữ DDL đã chạy nếu migration lỗi ở câu sau; bỏ qua nhóm cột đã thêm.
SET @add_leave_columns = IF(
    EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
            AND table_name = 'leave_requests' AND column_name = 'accept_unpaid_excess'),
    'SELECT 1',
    'ALTER TABLE leave_requests ADD COLUMN accept_unpaid_excess BOOLEAN NOT NULL DEFAULT FALSE, ADD COLUMN personal_leave_event VARCHAR(40) NULL, ADD COLUMN rejection_reason VARCHAR(500) NULL, ADD COLUMN insurance_claim_status VARCHAR(32) NOT NULL DEFAULT ''NOT_APPLICABLE'', ADD COLUMN insurance_claim_reference VARCHAR(100) NULL, ADD COLUMN insurance_claim_note VARCHAR(500) NULL, ADD COLUMN insurance_benefit_amount BIGINT NULL');
PREPARE stmt FROM @add_leave_columns;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Đồng bộ CHECK cũ vốn chỉ nhận PENDING_TIER_1 với trạng thái JPA hiện hành.
SET @drop_leave_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints WHERE table_schema = DATABASE()
            AND table_name = 'leave_requests' AND constraint_name = 'chk_leave_status' AND constraint_type = 'CHECK'),
    'ALTER TABLE leave_requests DROP CHECK chk_leave_status', 'SELECT 1');
PREPARE stmt FROM @drop_leave_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
-- Schema cũ dùng ENUM ba trạng thái; mở rộng sang VARCHAR trước khi thêm CHECK mới.
ALTER TABLE leave_requests MODIFY COLUMN status VARCHAR(24) NOT NULL;
ALTER TABLE leave_requests ADD CONSTRAINT chk_leave_status
    CHECK (status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED'));

UPDATE leave_requests SET insurance_claim_status = 'DOCUMENTS_PENDING'
WHERE type IN ('NGHI_OM', 'CHAM_CON_OM', 'THAI_SAN', 'DUONG_SUC');

CREATE TABLE IF NOT EXISTS leave_request_days (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    leave_request_id BIGINT NOT NULL,
    leave_date DATE NOT NULL,
    pay_type VARCHAR(32) NOT NULL,
    leave_year INT NOT NULL,
    counts_against_period BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_leave_request_day UNIQUE (leave_request_id, leave_date),
    CONSTRAINT fk_leave_request_day_request FOREIGN KEY (leave_request_id) REFERENCES leave_requests(id) ON DELETE CASCADE,
    CONSTRAINT chk_leave_day_pay_type CHECK (pay_type IN ('PAID_ANNUAL', 'UNPAID', 'PAID_PERSONAL', 'SOCIAL_INSURANCE')),
    INDEX idx_leave_day_year_type (leave_year, pay_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Đơn lịch sử đã trừ users.leave_balance trước V42, chỉ tạo dòng chi tiết để bảng công đọc đúng.
INSERT INTO leave_request_days (leave_request_id, leave_date, pay_type, leave_year, counts_against_period)
WITH RECURSIVE dates AS (
    SELECT id AS request_id, start_date AS leave_date, end_date, type
    FROM leave_requests WHERE type IN ('NGHI_PHEP', 'NGHI_KHONG_LUONG') AND status = 'APPROVED'
    UNION ALL
    SELECT request_id, DATE_ADD(leave_date, INTERVAL 1 DAY), end_date, type
    FROM dates WHERE leave_date < end_date
)
SELECT request_id, leave_date,
       CASE WHEN type = 'NGHI_PHEP' THEN 'PAID_ANNUAL' ELSE 'UNPAID' END,
       YEAR(leave_date), FALSE
FROM dates
ON DUPLICATE KEY UPDATE counts_against_period = counts_against_period;
