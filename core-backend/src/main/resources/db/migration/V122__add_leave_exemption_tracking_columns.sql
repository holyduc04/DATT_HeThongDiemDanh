-- V122: Bổ sung cột liên kết miễn trừ cho leave_request_days để không bao giờ ghi đè pay_type gốc (Non-Destructive Overlay)
-- Tương thích ngược 100% với MySQL 8 và idempotent khi chạy lại.

DELIMITER $$

DROP PROCEDURE IF EXISTS migrate_v122_leave_exemption_tracking $$
CREATE PROCEDURE migrate_v122_leave_exemption_tracking()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'leave_request_days'
          AND COLUMN_NAME = 'exempted_by_exception_id'
    ) THEN
        ALTER TABLE leave_request_days
            ADD COLUMN exempted_by_exception_id BIGINT NULL COMMENT 'ID calendar_exceptions đã miễn trừ ngày nghỉ này để hỗ trợ hoàn tác nguyên trạng';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'leave_request_days'
          AND INDEX_NAME = 'idx_leave_request_days_exempted_exception'
    ) THEN
        CREATE INDEX idx_leave_request_days_exempted_exception
            ON leave_request_days (exempted_by_exception_id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE CONSTRAINT_SCHEMA = DATABASE()
          AND TABLE_NAME = 'leave_request_days'
          AND CONSTRAINT_NAME = 'fk_leave_request_days_exempted_exception'
    ) THEN
        ALTER TABLE leave_request_days
            ADD CONSTRAINT fk_leave_request_days_exempted_exception
                FOREIGN KEY (exempted_by_exception_id) REFERENCES calendar_exceptions(id)
                ON DELETE SET NULL;
    END IF;
END $$

CALL migrate_v122_leave_exemption_tracking() $$
DROP PROCEDURE IF EXISTS migrate_v122_leave_exemption_tracking $$

DELIMITER ;
