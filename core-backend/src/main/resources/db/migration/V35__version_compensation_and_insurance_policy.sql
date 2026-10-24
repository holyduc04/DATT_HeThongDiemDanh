-- Company allowances are attached to a position, not supplied on a user form.
ALTER TABLE users MODIFY COLUMN base_salary BIGINT NULL DEFAULT NULL;

ALTER TABLE contract_salary_versions
    ADD COLUMN proposed_by BIGINT NULL,
    ADD COLUMN decision_reference VARCHAR(255) NULL;

-- V21 imported legacy users.base_salary without a real approver. Keep the amount
-- available for review, but require an explicit approval before payroll uses it.
UPDATE contract_salary_versions
SET status = 'PENDING_APPROVAL', approved_at = NULL,
    effective_date = CURRENT_DATE,
    decision_reference = 'LEGACY_REVIEW_REQUIRED'
WHERE status = 'ACTIVE' AND approved_by IS NULL;

CREATE TABLE compensation_policy_locks (
    id INT PRIMARY KEY
) ENGINE=InnoDB;
INSERT INTO compensation_policy_locks (id) VALUES (1);

CREATE TABLE job_title_allowance_rules (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    job_title_id BIGINT NOT NULL,
    monthly_amount DECIMAL(15,2) NOT NULL,
    included_in_insurance_basis BOOLEAN NOT NULL DEFAULT TRUE,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    decision_reference VARCHAR(255) NOT NULL,
    legal_reference VARCHAR(500) NOT NULL,
    approved_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_allowance_job_title FOREIGN KEY (job_title_id) REFERENCES job_titles(id),
    CONSTRAINT chk_allowance_amount CHECK (monthly_amount >= 0),
    CONSTRAINT chk_fixed_title_allowance_insurable CHECK (included_in_insurance_basis = TRUE),
    CONSTRAINT chk_allowance_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT uq_allowance_title_start UNIQUE (job_title_id, effective_from),
    INDEX idx_allowance_effective (job_title_id, effective_from, effective_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Demo company decision. These are internal allowance amounts, not statutory rates.
INSERT INTO job_title_allowance_rules
  (job_title_id, monthly_amount, included_in_insurance_basis, effective_from,
   decision_reference, legal_reference)
SELECT id, CASE title_code
    WHEN 'CEO' THEN 3000000.00
    WHEN 'DIR_TECH' THEN 2500000.00
    WHEN 'DIRECTOR' THEN 2500000.00
    WHEN 'CHIEF_ACCOUNTANT' THEN 2000000.00
    WHEN 'SYS_ADMIN' THEN 1000000.00
    WHEN 'PAYROLL_SPECIALIST' THEN 500000.00
    WHEN 'HR_OFFICER' THEN 500000.00
    WHEN 'BRANCH_MGR' THEN 2000000.00
    WHEN 'DEPT_HEAD' THEN 1500000.00
    WHEN 'DEPT_DEPUTY' THEN 1200000.00
    WHEN 'TEAM_LEAD' THEN 1000000.00
    WHEN 'SENIOR_STAFF' THEN 500000.00
    ELSE 0.00 END,
    TRUE, '2026-01-01', 'QD-DEMO-PC-2026-01',
    'NĐ 158/2025/NĐ-CP Điều 7; phụ cấp chức danh cố định theo quyết định công ty'
FROM job_titles
WHERE title_code IN ('CEO','DIRECTOR','DIR_TECH','SYS_ADMIN','CHIEF_ACCOUNTANT',
                     'PAYROLL_SPECIALIST','HR_OFFICER','BRANCH_MGR','DEPT_HEAD',
                     'DEPT_DEPUTY','TEAM_LEAD','SENIOR_STAFF','OFFICIAL_STAFF',
                     'PROBATION_STAFF','INTERN');

-- Rates and limits must be transcribed from an identified legal instrument.
-- Payroll refuses to calculate outside the verified version period.
CREATE TABLE statutory_insurance_rules (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    employee_social_rate DECIMAL(7,5) NOT NULL,
    employee_health_rate DECIMAL(7,5) NOT NULL,
    employee_unemployment_rate DECIMAL(7,5) NOT NULL,
    employer_social_rate DECIMAL(7,5) NOT NULL,
    employer_health_rate DECIMAL(7,5) NOT NULL,
    employer_unemployment_rate DECIMAL(7,5) NOT NULL,
    social_health_maximum_basis DECIMAL(15,2) NOT NULL,
    legal_reference VARCHAR(500) NOT NULL,
    approved_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_insurance_effective_from UNIQUE (effective_from),
    CONSTRAINT chk_insurance_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT chk_insurance_rates CHECK (
      employee_social_rate BETWEEN 0 AND 1 AND employee_health_rate BETWEEN 0 AND 1
      AND employee_unemployment_rate BETWEEN 0 AND 1 AND employer_social_rate BETWEEN 0 AND 1
      AND employer_health_rate BETWEEN 0 AND 1 AND employer_unemployment_rate BETWEEN 0 AND 1
    ),
    CONSTRAINT chk_insurance_limits CHECK (social_health_maximum_basis > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Ordinary Vietnamese employee/employer scheme. Eligibility remains employee-specific.
INSERT INTO statutory_insurance_rules
  (effective_from, effective_to, employee_social_rate, employee_health_rate,
   employee_unemployment_rate, employer_social_rate, employer_health_rate,
   employer_unemployment_rate, social_health_maximum_basis, legal_reference)
VALUES
  ('2026-01-01', '2026-06-30', 0.08000, 0.01500, 0.01000, 0.17500, 0.03000, 0.01000,
   46800000.00, 'Luật BHXH 41/2024/QH15; Luật BHYT 51/2024/QH15; Luật Việc làm 74/2025/QH15; mức tham chiếu 2.340.000'),
  ('2026-07-01', NULL, 0.08000, 0.01500, 0.01000, 0.17500, 0.03000, 0.01000,
   50600000.00, 'Luật BHXH 41/2024/QH15; Luật BHYT 51/2024/QH15; Luật Việc làm 74/2025/QH15; NĐ 161/2026/NĐ-CP');

-- Regional wage floors and unemployment caps follow the employee's workplace.
CREATE TABLE branch_wage_rules (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    branch_id BIGINT NOT NULL,
    minimum_monthly_wage DECIMAL(15,2) NOT NULL,
    unemployment_maximum_basis DECIMAL(15,2) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    legal_reference VARCHAR(500) NOT NULL,
    approved_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_branch_wage_branch FOREIGN KEY (branch_id) REFERENCES branches(id),
    CONSTRAINT uq_branch_wage_start UNIQUE (branch_id, effective_from),
    CONSTRAINT chk_branch_wage_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT chk_branch_wage_limits CHECK (minimum_monthly_wage > 0 AND unemployment_maximum_basis >= minimum_monthly_wage),
    INDEX idx_branch_wage_effective (branch_id, effective_from, effective_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Only known demo workplaces are mapped. Unknown/moved branches have no rule and
-- cannot be paid until their address is verified against Decree 293's annex.
INSERT INTO branch_wage_rules
  (branch_id, minimum_monthly_wage, unemployment_maximum_basis,
   effective_from, legal_reference)
SELECT id, 5310000.00, 106200000.00, '2026-01-01',
       'NĐ 293/2025/NĐ-CP Phụ lục: Cầu Giấy, Hà Nội, vùng I; Luật Việc làm 74/2025/QH15 trần BHTN 20x'
FROM branches WHERE branch_code IN ('HN-HQ', 'TSC', 'CNHN') AND address LIKE '%Cầu Giấy%';

INSERT INTO branch_wage_rules
  (branch_id, minimum_monthly_wage, unemployment_maximum_basis,
   effective_from, legal_reference)
SELECT id, 5310000.00, 106200000.00, '2026-01-01',
       'NĐ 293/2025/NĐ-CP Phụ lục: Hoàn Kiếm hoặc Đống Đa, Hà Nội, vùng I; Luật Việc làm 74/2025/QH15 trần BHTN 20x'
FROM branches WHERE (branch_code = 'CNHK' AND address LIKE '%Hoàn Kiếm%')
    OR (branch_code = 'PGDHB' AND address LIKE '%Hoàn Kiếm%')
    OR (branch_code = 'PGDDD' AND address LIKE '%Đống Đa%');

INSERT INTO branch_wage_rules
  (branch_id, minimum_monthly_wage, unemployment_maximum_basis,
   effective_from, legal_reference)
SELECT id, 4730000.00, 94600000.00, '2026-01-01',
       'NĐ 293/2025/NĐ-CP Phụ lục: Hải Châu, Đà Nẵng, vùng II; Luật Việc làm 74/2025/QH15 trần BHTN 20x'
FROM branches WHERE branch_code = 'DN-B1' AND address LIKE '%Hải Châu%';

INSERT INTO branch_wage_rules
  (branch_id, minimum_monthly_wage, unemployment_maximum_basis,
   effective_from, legal_reference)
SELECT id, 5310000.00, 106200000.00, '2026-01-01',
       'NĐ 293/2025/NĐ-CP Phụ lục: khu vực Quận 1 cũ, TP HCM, vùng I; Luật Việc làm 74/2025/QH15 trần BHTN 20x'
FROM branches WHERE branch_code IN ('HCM-B2', 'CNHCM') AND address LIKE '%Quận 1%';

-- Participation is established from a contract/insurance registration decision.
CREATE TABLE employee_insurance_enrollments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    contract_kind VARCHAR(32) NOT NULL,
    citizenship VARCHAR(20) NOT NULL,
    pension_recipient BOOLEAN NOT NULL,
    contract_start_date DATE NOT NULL,
    contract_end_date DATE NULL,
    social_insurance BOOLEAN NOT NULL,
    health_insurance BOOLEAN NOT NULL,
    unemployment_insurance BOOLEAN NOT NULL,
    contract_reference VARCHAR(255) NOT NULL,
    legal_reference VARCHAR(500) NOT NULL,
    approved_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_insurance_enrollment_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT uq_insurance_enrollment_start UNIQUE (user_id, effective_from),
    CONSTRAINT chk_insurance_enrollment_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT chk_insurance_contract_dates CHECK (contract_end_date IS NULL OR contract_end_date >= contract_start_date),
    CONSTRAINT chk_insurance_enrollment_class CHECK (
      (contract_kind = 'LABOR_CONTRACT' AND citizenship = 'VIETNAMESE' AND pension_recipient = FALSE
       AND social_insurance = TRUE AND health_insurance = TRUE AND unemployment_insurance = TRUE)
      OR (contract_kind = 'SEPARATE_PROBATION' AND citizenship = 'VIETNAMESE' AND pension_recipient = FALSE
       AND social_insurance = FALSE AND health_insurance = FALSE AND unemployment_insurance = FALSE)),
    INDEX idx_insurance_enrollment_effective (user_id, effective_from, effective_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Current assignment is snapshotted at cutover. Historical assignments before
-- this date are unknown and intentionally cannot be inferred for old payroll.
CREATE TABLE employment_assignment_versions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    job_title_id BIGINT NOT NULL,
    branch_id BIGINT NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    decision_reference VARCHAR(255) NOT NULL,
    recorded_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_assignment_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_assignment_title FOREIGN KEY (job_title_id) REFERENCES job_titles(id),
    CONSTRAINT fk_assignment_branch FOREIGN KEY (branch_id) REFERENCES branches(id),
    CONSTRAINT uq_assignment_user_start UNIQUE (user_id, effective_from),
    CONSTRAINT chk_assignment_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    INDEX idx_assignment_effective (user_id, effective_from, effective_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO employment_assignment_versions
  (user_id, job_title_id, branch_id, effective_from, decision_reference)
SELECT id, job_title_id, branch_id, CURRENT_DATE, 'MIGRATED_CURRENT_POSITION_ONLY'
FROM users WHERE job_title_id IS NOT NULL AND branch_id IS NOT NULL;

ALTER TABLE payroll_lines
    ADD COLUMN insurance_rule_id BIGINT NULL,
    ADD COLUMN salary_version_id BIGINT NULL,
    ADD COLUMN allowance_rule_id BIGINT NULL,
    ADD COLUMN branch_wage_rule_id BIGINT NULL,
    ADD COLUMN insurance_enrollment_id BIGINT NULL,
    ADD COLUMN assignment_version_id BIGINT NULL,
    ADD COLUMN insurance_basis DECIMAL(15,2) NOT NULL DEFAULT 0,
    ADD COLUMN employee_insurance DECIMAL(15,2) NOT NULL DEFAULT 0,
    ADD COLUMN employer_insurance DECIMAL(15,2) NOT NULL DEFAULT 0,
    ADD CONSTRAINT fk_payroll_salary_version FOREIGN KEY (salary_version_id) REFERENCES contract_salary_versions(id),
    ADD CONSTRAINT fk_payroll_allowance_rule FOREIGN KEY (allowance_rule_id) REFERENCES job_title_allowance_rules(id),
    ADD CONSTRAINT fk_payroll_wage_rule FOREIGN KEY (branch_wage_rule_id) REFERENCES branch_wage_rules(id),
    ADD CONSTRAINT fk_payroll_enrollment FOREIGN KEY (insurance_enrollment_id) REFERENCES employee_insurance_enrollments(id),
    ADD CONSTRAINT fk_payroll_assignment FOREIGN KEY (assignment_version_id) REFERENCES employment_assignment_versions(id),
    ADD CONSTRAINT fk_payroll_insurance_rule FOREIGN KEY (insurance_rule_id) REFERENCES statutory_insurance_rules(id),
    ADD CONSTRAINT chk_payroll_insurance_nonnegative CHECK (
      insurance_basis >= 0 AND employee_insurance >= 0 AND employer_insurance >= 0);

-- Assignment history is reliable only from migration day. The first complete
-- calendar month after migration is the earliest revision payroll period.
CREATE TABLE payroll_revision_cutover (
    id TINYINT PRIMARY KEY,
    migration_date DATE NOT NULL,
    first_revision_period DATE NOT NULL,
    CONSTRAINT chk_revision_cutover_singleton CHECK (id = 1),
    CONSTRAINT chk_revision_cutover_order CHECK (first_revision_period > migration_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO payroll_revision_cutover (id, migration_date, first_revision_period)
VALUES (1, CURRENT_DATE, DATE_ADD(LAST_DAY(CURRENT_DATE), INTERVAL 1 DAY));
