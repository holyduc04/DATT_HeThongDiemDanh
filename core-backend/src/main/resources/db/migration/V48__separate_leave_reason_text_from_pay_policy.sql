-- reason is free text entered by the employee. The old leave_reason column was
-- a payroll/benefit classification, so give it a name that cannot be mistaken
-- for the employee's reason. Existing values are retained for historical pay.
-- MySQL cannot rename a column while a CHECK expression still references it.
-- Each DDL can commit independently, so allow the migration to resume safely.
SET @drop_kind_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND table_name = 'leave_requests'
              AND constraint_name = 'chk_leave_request_kind' AND constraint_type = 'CHECK'),
    'ALTER TABLE leave_requests DROP CHECK chk_leave_request_kind', 'SELECT 1');
PREPARE stmt FROM @drop_kind_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @rename_pay_policy = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'leave_requests'
              AND column_name = 'leave_reason'),
    'ALTER TABLE leave_requests RENAME COLUMN leave_reason TO pay_policy', 'SELECT 1');
PREPARE stmt FROM @rename_pay_policy;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE leave_requests ADD CONSTRAINT chk_leave_request_kind
    CHECK ((request_kind = 'LEAVE' AND pay_policy IS NOT NULL)
        OR (request_kind = 'OVERTIME' AND pay_policy IS NULL));
