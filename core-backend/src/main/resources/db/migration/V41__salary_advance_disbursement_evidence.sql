ALTER TABLE salary_advances
    ADD COLUMN disbursement_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN disbursement_reference VARCHAR(120) NULL,
    ADD COLUMN disbursement_evidence VARCHAR(500) NULL,
    ADD COLUMN disbursed_by BIGINT NULL,
    ADD COLUMN disbursed_at TIMESTAMP NULL;

CREATE INDEX idx_salary_advance_disbursement ON salary_advances (year, month, disbursement_status);

ALTER TABLE attendance_corrections ADD COLUMN rejection_reason VARCHAR(500) NULL;

SET @drop_correction_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND table_name = 'attendance_corrections'
              AND constraint_name = 'chk_correction_status' AND constraint_type = 'CHECK'),
    'ALTER TABLE attendance_corrections DROP CHECK chk_correction_status', 'SELECT 1');
PREPARE stmt FROM @drop_correction_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
ALTER TABLE attendance_corrections ADD CONSTRAINT chk_correction_status
    CHECK (status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED'));

SET @drop_change_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND table_name = 'shift_change_requests'
              AND constraint_name = 'chk_change_status' AND constraint_type = 'CHECK'),
    'ALTER TABLE shift_change_requests DROP CHECK chk_change_status', 'SELECT 1');
PREPARE stmt FROM @drop_change_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
ALTER TABLE shift_change_requests ADD CONSTRAINT chk_change_status
    CHECK (status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED'));

SET @drop_attendance_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND table_name = 'attendances'
              AND constraint_name = 'chk_attendance_status' AND constraint_type = 'CHECK'),
    'ALTER TABLE attendances DROP CHECK chk_attendance_status', 'SELECT 1');
PREPARE stmt FROM @drop_attendance_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
ALTER TABLE attendances ADD CONSTRAINT chk_attendance_status
    CHECK (status IN ('ON_TIME', 'LATE', 'EARLY_LEAVE', 'LATE_AND_EARLY_LEAVE',
                     'HALF_DAY', 'FORGOT_CHECKOUT', 'ABSENT', 'APPROVED_LEAVE',
                     'REMOTE', 'PENDING_REMOTE', 'OUT_TIME', 'REJECTED', 'BUSINESS_TRIP'));
