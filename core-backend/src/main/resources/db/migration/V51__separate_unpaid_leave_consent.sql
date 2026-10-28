-- Consent for an entirely unpaid leave is a different decision from accepting
-- only the portion of annual leave that exceeds the available balance.
SET @add_unpaid_leave_consent = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'leave_requests'
              AND column_name = 'accept_unpaid_leave'),
    'SELECT 1',
    'ALTER TABLE leave_requests ADD COLUMN accept_unpaid_leave BOOLEAN NOT NULL DEFAULT FALSE');
PREPARE stmt FROM @add_unpaid_leave_consent;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
