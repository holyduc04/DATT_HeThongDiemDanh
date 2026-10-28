SET @drop_kind_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND table_name = 'leave_requests'
              AND constraint_name = 'chk_leave_request_kind' AND constraint_type = 'CHECK'),
    'ALTER TABLE leave_requests DROP CHECK chk_leave_request_kind', 'SELECT 1');
PREPARE stmt FROM @drop_kind_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @add_kind_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND table_name = 'leave_requests'
              AND constraint_name = 'chk_leave_request_kind' AND constraint_type = 'CHECK'),
    'SELECT 1',
    'ALTER TABLE leave_requests ADD CONSTRAINT chk_leave_request_kind CHECK ((request_kind = ''LEAVE'' AND (pay_policy IS NOT NULL OR status <> ''APPROVED'')) OR (request_kind = ''OVERTIME'' AND pay_policy IS NULL))');
PREPARE stmt FROM @add_kind_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
