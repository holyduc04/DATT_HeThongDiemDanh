-- V111: Drop legacy leave_type_id FK/column on employee_requests and drop leave_types table
-- System uses a single unified leave request model (annual leave first, unpaid excess on consent).
SET NAMES utf8mb4;

SET @has_fk := (
    SELECT COUNT(*)
    FROM information_schema.TABLE_CONSTRAINTS
    WHERE CONSTRAINT_SCHEMA = DATABASE()
      AND TABLE_NAME = 'employee_requests'
      AND CONSTRAINT_NAME = 'fk_employee_requests_leave_type_id'
      AND CONSTRAINT_TYPE = 'FOREIGN KEY'
);
SET @sql_drop_fk := IF(
    @has_fk > 0,
    'ALTER TABLE `employee_requests` DROP FOREIGN KEY `fk_employee_requests_leave_type_id`',
    'SELECT 1'
);
PREPARE stmt_fk FROM @sql_drop_fk;
EXECUTE stmt_fk;
DEALLOCATE PREPARE stmt_fk;

SET @has_col := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'employee_requests'
      AND COLUMN_NAME = 'leave_type_id'
);
SET @sql_drop_col := IF(
    @has_col > 0,
    'ALTER TABLE `employee_requests` DROP COLUMN `leave_type_id`',
    'SELECT 1'
);
PREPARE stmt_col FROM @sql_drop_col;
EXECUTE stmt_col;
DEALLOCATE PREPARE stmt_col;

DROP TABLE IF EXISTS `leave_types`;
