-- V86: Loại bỏ hoàn toàn cột legacy leave_balance khỏi bảng users.
-- Toàn bộ nghiệp vụ phép năm đã được chuyển sang bảng riêng annual_leave_periods và AnnualLeaveService.

SET @drop_chk = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND table_name = 'users' AND constraint_name = 'chk_users_leave_balance'),
    'ALTER TABLE users DROP CHECK chk_users_leave_balance',
    'SELECT 1'
);
PREPARE stmt_chk FROM @drop_chk;
EXECUTE stmt_chk;
DEALLOCATE PREPARE stmt_chk;

SET @drop_col = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'users' AND column_name = 'leave_balance'),
    'ALTER TABLE users DROP COLUMN leave_balance',
    'SELECT 1'
);
PREPARE stmt_col FROM @drop_col;
EXECUTE stmt_col;
DEALLOCATE PREPARE stmt_col;
