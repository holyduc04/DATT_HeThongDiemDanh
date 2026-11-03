-- Keep job-title metadata compatible with the canonical roles used by RBAC.
-- Normalize legacy aliases before recreating the check so existing databases
-- can upgrade without MySQL rejecting the new constraint.

SET @drop_job_title_role_check = IF(
    EXISTS (
        SELECT 1
        FROM information_schema.table_constraints
        WHERE table_schema = DATABASE()
          AND table_name = 'job_titles'
          AND constraint_name = 'chk_job_title_role'
          AND constraint_type = 'CHECK'
    ),
    'ALTER TABLE job_titles DROP CHECK chk_job_title_role',
    'SELECT 1'
);
PREPARE stmt FROM @drop_job_title_role_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE job_titles
SET default_role = CASE default_role
    WHEN 'ROLE_HR_PAYROLL' THEN 'ROLE_PAYROLL_OFFICER'
    WHEN 'ROLE_LINE_MANAGER' THEN 'ROLE_MANAGER'
    ELSE default_role
END
WHERE default_role IN ('ROLE_HR_PAYROLL', 'ROLE_LINE_MANAGER');

ALTER TABLE job_titles
    ADD CONSTRAINT chk_job_title_role CHECK (
        default_role IN (
            'ROLE_ADMIN',
            'ROLE_EXECUTIVE',
            'ROLE_DIRECTOR',
            'ROLE_MANAGER',
            'ROLE_SPECIALIST',
            'ROLE_STAFF',
            'ROLE_HR_OFFICER',
            'ROLE_PAYROLL_OFFICER',
            'ROLE_EMPLOYEE'
        )
    );
