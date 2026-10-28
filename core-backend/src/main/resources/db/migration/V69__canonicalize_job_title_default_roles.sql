-- Job title is the source of the initial system role during account creation.
-- Replace legacy aliases and fix the HR title that was incorrectly mapped to Employee.

SET @drop_job_title_role_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND table_name = 'job_titles'
              AND constraint_name = 'chk_job_title_role' AND constraint_type = 'CHECK'),
    'ALTER TABLE job_titles DROP CHECK chk_job_title_role', 'SELECT 1');
PREPARE stmt FROM @drop_job_title_role_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE job_titles
SET default_role = CASE title_code
    WHEN 'HR_OFFICER' THEN 'ROLE_HR_OFFICER'
    WHEN 'PAYROLL_SPECIALIST' THEN 'ROLE_PAYROLL_OFFICER'
    WHEN 'CHIEF_ACCOUNTANT' THEN 'ROLE_PAYROLL_OFFICER'
    WHEN 'DEPT_HEAD' THEN 'ROLE_MANAGER'
    ELSE CASE default_role
        WHEN 'ROLE_HR_PAYROLL' THEN 'ROLE_PAYROLL_OFFICER'
        WHEN 'ROLE_LINE_MANAGER' THEN 'ROLE_MANAGER'
        ELSE default_role
    END
END;

ALTER TABLE job_titles ADD CONSTRAINT chk_job_title_role CHECK (
    default_role IN (
        'ROLE_ADMIN',
        'ROLE_EXECUTIVE',
        'ROLE_HR_OFFICER',
        'ROLE_PAYROLL_OFFICER',
        'ROLE_MANAGER',
        'ROLE_EMPLOYEE'
    )
);
