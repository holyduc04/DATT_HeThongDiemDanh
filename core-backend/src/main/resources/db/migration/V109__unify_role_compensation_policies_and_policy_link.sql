-- Unify compensation policies by dynamic system_roles.id and link them to Policy documents.
-- Preserves existing IDs and historical FKs on payroll_lines, payroll_line_segments,
-- and insurance_monthly_declarations without hardcoding role codes or salary figures.

-- 1. Snapshot dynamic role_id & role_level inside employment_assignment_versions
-- MySQL keeps DDL that completed before a later migration failure. Guard each
-- column separately so a retry can resume from a partially prepared schema.
SET @add_assignment_role_id_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'employment_assignment_versions'
       AND column_name = 'role_id') = 0,
    'ALTER TABLE employment_assignment_versions ADD COLUMN role_id BIGINT NULL AFTER job_title_id',
    'SELECT 1'
);
PREPARE add_assignment_role_id_stmt FROM @add_assignment_role_id_sql;
EXECUTE add_assignment_role_id_stmt;
DEALLOCATE PREPARE add_assignment_role_id_stmt;

SET @add_assignment_role_level_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'employment_assignment_versions'
       AND column_name = 'role_level') = 0,
    'ALTER TABLE employment_assignment_versions ADD COLUMN role_level INT NOT NULL DEFAULT 0 AFTER role_id',
    'SELECT 1'
);
PREPARE add_assignment_role_level_stmt FROM @add_assignment_role_level_sql;
EXECUTE add_assignment_role_level_stmt;
DEALLOCATE PREPARE add_assignment_role_level_stmt;

UPDATE employment_assignment_versions e
LEFT JOIN (
    SELECT ur.user_id, ur.role_id, ur.level
    FROM user_roles ur
    JOIN (
        SELECT user_id, MAX(role_id) AS max_role_id
        FROM user_roles
        GROUP BY user_id
    ) latest ON latest.user_id = ur.user_id AND latest.max_role_id = ur.role_id
) active_role ON active_role.user_id = e.user_id
LEFT JOIN users u ON u.id = e.user_id
LEFT JOIN system_roles sr_user ON sr_user.role_code = u.role
SET e.role_id = COALESCE(active_role.role_id, sr_user.id, (SELECT MIN(id) FROM system_roles)),
    e.role_level = COALESCE(active_role.level, 0);

ALTER TABLE employment_assignment_versions
    MODIFY COLUMN role_id BIGINT NOT NULL;

SET @add_assignment_role_index_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE()
       AND table_name = 'employment_assignment_versions'
       AND index_name = 'idx_assignment_role') = 0,
    'ALTER TABLE employment_assignment_versions ADD KEY idx_assignment_role (role_id, role_level)',
    'SELECT 1'
);
PREPARE add_assignment_role_index_stmt FROM @add_assignment_role_index_sql;
EXECUTE add_assignment_role_index_stmt;
DEALLOCATE PREPARE add_assignment_role_index_stmt;

SET @add_assignment_role_fk_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints
     WHERE constraint_schema = DATABASE()
       AND table_name = 'employment_assignment_versions'
       AND constraint_name = 'fk_assignment_role'
       AND constraint_type = 'FOREIGN KEY') = 0,
    'ALTER TABLE employment_assignment_versions ADD CONSTRAINT fk_assignment_role FOREIGN KEY (role_id) REFERENCES system_roles(id)',
    'SELECT 1'
);
PREPARE add_assignment_role_fk_stmt FROM @add_assignment_role_fk_sql;
EXECUTE add_assignment_role_fk_stmt;
DEALLOCATE PREPARE add_assignment_role_fk_stmt;

-- 2. Transform job_title_allowance_rules into role_compensation_policies (remove job_title_id)
-- Add each column independently: MySQL may retain earlier ALTERs after a failed retry.
SET @add_comp_role_id_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND column_name = 'role_id') = 0,
    'ALTER TABLE job_title_allowance_rules ADD COLUMN role_id BIGINT NULL AFTER job_title_id', 'SELECT 1'
);
PREPARE add_comp_role_id_stmt FROM @add_comp_role_id_sql; EXECUTE add_comp_role_id_stmt; DEALLOCATE PREPARE add_comp_role_id_stmt;

SET @add_comp_role_level_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND column_name = 'role_level') = 0,
    'ALTER TABLE job_title_allowance_rules ADD COLUMN role_level INT NOT NULL DEFAULT 0 AFTER role_id', 'SELECT 1'
);
PREPARE add_comp_role_level_stmt FROM @add_comp_role_level_sql; EXECUTE add_comp_role_level_stmt; DEALLOCATE PREPARE add_comp_role_level_stmt;

SET @add_comp_min_salary_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND column_name = 'min_base_salary') = 0,
    'ALTER TABLE job_title_allowance_rules ADD COLUMN min_base_salary DECIMAL(15,2) NULL DEFAULT NULL AFTER domain', 'SELECT 1'
);
PREPARE add_comp_min_salary_stmt FROM @add_comp_min_salary_sql; EXECUTE add_comp_min_salary_stmt; DEALLOCATE PREPARE add_comp_min_salary_stmt;

SET @add_comp_reference_salary_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND column_name = 'reference_base_salary') = 0,
    'ALTER TABLE job_title_allowance_rules ADD COLUMN reference_base_salary DECIMAL(15,2) NULL DEFAULT NULL AFTER min_base_salary', 'SELECT 1'
);
PREPARE add_comp_reference_salary_stmt FROM @add_comp_reference_salary_sql; EXECUTE add_comp_reference_salary_stmt; DEALLOCATE PREPARE add_comp_reference_salary_stmt;

SET @add_comp_max_salary_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND column_name = 'max_base_salary') = 0,
    'ALTER TABLE job_title_allowance_rules ADD COLUMN max_base_salary DECIMAL(15,2) NULL DEFAULT NULL AFTER reference_base_salary', 'SELECT 1'
);
PREPARE add_comp_max_salary_stmt FROM @add_comp_max_salary_sql; EXECUTE add_comp_max_salary_stmt; DEALLOCATE PREPARE add_comp_max_salary_stmt;

SET @add_comp_source_policy_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND column_name = 'source_policy_id') = 0,
    'ALTER TABLE job_title_allowance_rules ADD COLUMN source_policy_id BIGINT NULL AFTER approved_by', 'SELECT 1'
);
PREPARE add_comp_source_policy_stmt FROM @add_comp_source_policy_sql; EXECUTE add_comp_source_policy_stmt; DEALLOCATE PREPARE add_comp_source_policy_stmt;

SET @add_comp_notes_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND column_name = 'notes') = 0,
    'ALTER TABLE job_title_allowance_rules ADD COLUMN notes VARCHAR(500) NULL AFTER source_policy_id', 'SELECT 1'
);
PREPARE add_comp_notes_stmt FROM @add_comp_notes_sql; EXECUTE add_comp_notes_stmt; DEALLOCATE PREPARE add_comp_notes_stmt;

-- Backfill only while the legacy join key remains. A prior partial run may
-- already have dropped job_title_id after copying role data.
SET @backfill_allowance_roles_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND column_name = 'job_title_id') > 0,
    'UPDATE job_title_allowance_rules a LEFT JOIN (SELECT job_title_id, domain, MAX(role_id) AS role_id, MAX(role_level) AS role_level FROM employment_assignment_versions GROUP BY job_title_id, domain) by_dom ON by_dom.job_title_id = a.job_title_id AND by_dom.domain = a.domain LEFT JOIN (SELECT job_title_id, MAX(role_id) AS role_id, MAX(role_level) AS role_level FROM employment_assignment_versions GROUP BY job_title_id) by_title ON by_title.job_title_id = a.job_title_id LEFT JOIN job_titles jt ON jt.id = a.job_title_id LEFT JOIN system_roles sr_def ON sr_def.role_code = jt.default_role SET a.role_id = COALESCE(by_dom.role_id, by_title.role_id, sr_def.id, (SELECT MIN(id) FROM system_roles)), a.role_level = COALESCE(by_dom.role_level, by_title.role_level, 0)',
    'SELECT 1'
);
PREPARE backfill_allowance_roles_stmt FROM @backfill_allowance_roles_sql;
EXECUTE backfill_allowance_roles_stmt;
DEALLOCATE PREPARE backfill_allowance_roles_stmt;

ALTER TABLE job_title_allowance_rules MODIFY COLUMN role_id BIGINT NOT NULL;

SET @drop_allowance_job_title_fk_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND constraint_name = 'fk_allowance_job_title' AND constraint_type = 'FOREIGN KEY') > 0,
    'ALTER TABLE job_title_allowance_rules DROP FOREIGN KEY fk_allowance_job_title', 'SELECT 1'
);
PREPARE drop_allowance_job_title_fk_stmt FROM @drop_allowance_job_title_fk_sql; EXECUTE drop_allowance_job_title_fk_stmt; DEALLOCATE PREPARE drop_allowance_job_title_fk_stmt;

SET @drop_allowance_title_index_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND index_name = 'uq_allowance_title_domain_start') > 0,
    'ALTER TABLE job_title_allowance_rules DROP INDEX uq_allowance_title_domain_start', 'SELECT 1'
);
PREPARE drop_allowance_title_index_stmt FROM @drop_allowance_title_index_sql; EXECUTE drop_allowance_title_index_stmt; DEALLOCATE PREPARE drop_allowance_title_index_stmt;

SET @drop_allowance_effective_index_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND index_name = 'idx_allowance_effective') > 0,
    'ALTER TABLE job_title_allowance_rules DROP INDEX idx_allowance_effective', 'SELECT 1'
);
PREPARE drop_allowance_effective_index_stmt FROM @drop_allowance_effective_index_sql; EXECUTE drop_allowance_effective_index_stmt; DEALLOCATE PREPARE drop_allowance_effective_index_stmt;

SET @drop_allowance_job_title_column_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND column_name = 'job_title_id') > 0,
    'ALTER TABLE job_title_allowance_rules DROP COLUMN job_title_id', 'SELECT 1'
);
PREPARE drop_allowance_job_title_column_stmt FROM @drop_allowance_job_title_column_sql; EXECUTE drop_allowance_job_title_column_stmt; DEALLOCATE PREPARE drop_allowance_job_title_column_stmt;

SET @add_role_comp_effective_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND index_name = 'idx_role_comp_effective') = 0,
    'ALTER TABLE job_title_allowance_rules ADD KEY idx_role_comp_effective (role_id, role_level, domain, effective_from, effective_to)', 'SELECT 1'
);
PREPARE add_role_comp_effective_stmt FROM @add_role_comp_effective_sql; EXECUTE add_role_comp_effective_stmt; DEALLOCATE PREPARE add_role_comp_effective_stmt;

-- Several legacy titles can collapse to the same role policy. Merge only rows
-- identical in every policy field except monthly_amount; retain the highest
-- amount and the lowest ID. Conflicting policy metadata remains visible and
-- will fail the unique-key creation instead of being discarded.
CREATE TEMPORARY TABLE tmp_v109_allowance_merge AS
SELECT candidate.id AS obsolete_id, grouped.keep_id, grouped.max_monthly_amount
FROM job_title_allowance_rules candidate
JOIN (
    SELECT MIN(id) AS keep_id, MAX(monthly_amount) AS max_monthly_amount,
           role_id, role_level, domain, min_base_salary, reference_base_salary,
           max_base_salary, included_in_insurance_basis, effective_from,
           effective_to, decision_reference, legal_reference, approved_by,
           source_policy_id, notes
    FROM job_title_allowance_rules
    GROUP BY role_id, role_level, domain, min_base_salary, reference_base_salary,
             max_base_salary, included_in_insurance_basis, effective_from,
             effective_to, decision_reference, legal_reference, approved_by,
             source_policy_id, notes
    HAVING COUNT(*) > 1
) grouped
  ON candidate.role_id <=> grouped.role_id
 AND candidate.role_level <=> grouped.role_level
 AND candidate.domain <=> grouped.domain
 AND candidate.min_base_salary <=> grouped.min_base_salary
 AND candidate.reference_base_salary <=> grouped.reference_base_salary
 AND candidate.max_base_salary <=> grouped.max_base_salary
 AND candidate.included_in_insurance_basis <=> grouped.included_in_insurance_basis
 AND candidate.effective_from <=> grouped.effective_from
 AND candidate.effective_to <=> grouped.effective_to
 AND candidate.decision_reference <=> grouped.decision_reference
 AND candidate.legal_reference <=> grouped.legal_reference
 AND candidate.approved_by <=> grouped.approved_by
 AND candidate.source_policy_id <=> grouped.source_policy_id
 AND candidate.notes <=> grouped.notes
WHERE candidate.id <> grouped.keep_id;

UPDATE job_title_allowance_rules keeper
JOIN (SELECT keep_id, MAX(max_monthly_amount) AS max_amount
      FROM tmp_v109_allowance_merge GROUP BY keep_id) merged
  ON merged.keep_id = keeper.id
SET keeper.monthly_amount = merged.max_amount;

UPDATE payroll_lines history
JOIN tmp_v109_allowance_merge merged ON merged.obsolete_id = history.allowance_rule_id
SET history.allowance_rule_id = merged.keep_id;
UPDATE payroll_line_segments history
JOIN tmp_v109_allowance_merge merged ON merged.obsolete_id = history.allowance_rule_id
SET history.allowance_rule_id = merged.keep_id;
UPDATE insurance_monthly_declarations history
JOIN tmp_v109_allowance_merge merged ON merged.obsolete_id = history.allowance_rule_id
SET history.allowance_rule_id = merged.keep_id;

DELETE obsolete FROM job_title_allowance_rules obsolete
JOIN tmp_v109_allowance_merge merged ON merged.obsolete_id = obsolete.id;
DROP TEMPORARY TABLE tmp_v109_allowance_merge;

SET @add_role_comp_unique_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND index_name = 'uq_role_comp_role_level_domain_start') = 0,
    'ALTER TABLE job_title_allowance_rules ADD UNIQUE KEY uq_role_comp_role_level_domain_start (role_id, role_level, domain, effective_from)', 'SELECT 1'
);
PREPARE add_role_comp_unique_stmt FROM @add_role_comp_unique_sql; EXECUTE add_role_comp_unique_stmt; DEALLOCATE PREPARE add_role_comp_unique_stmt;

SET @add_role_comp_fk_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND constraint_name = 'fk_role_comp_role' AND constraint_type = 'FOREIGN KEY') = 0,
    'ALTER TABLE job_title_allowance_rules ADD CONSTRAINT fk_role_comp_role FOREIGN KEY (role_id) REFERENCES system_roles(id)', 'SELECT 1'
);
PREPARE add_role_comp_fk_stmt FROM @add_role_comp_fk_sql; EXECUTE add_role_comp_fk_stmt; DEALLOCATE PREPARE add_role_comp_fk_stmt;

SET @add_role_comp_source_fk_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND constraint_name = 'fk_role_comp_source_policy' AND constraint_type = 'FOREIGN KEY') = 0,
    'ALTER TABLE job_title_allowance_rules ADD CONSTRAINT fk_role_comp_source_policy FOREIGN KEY (source_policy_id) REFERENCES policies(id)', 'SELECT 1'
);
PREPARE add_role_comp_source_fk_stmt FROM @add_role_comp_source_fk_sql; EXECUTE add_role_comp_source_fk_stmt; DEALLOCATE PREPARE add_role_comp_source_fk_stmt;

SET @add_role_salary_check_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'job_title_allowance_rules' AND constraint_name = 'chk_role_salary_range' AND constraint_type = 'CHECK') = 0,
    'ALTER TABLE job_title_allowance_rules ADD CONSTRAINT chk_role_salary_range CHECK ((min_base_salary IS NULL OR min_base_salary >= 0) AND (reference_base_salary IS NULL OR reference_base_salary >= 0) AND (max_base_salary IS NULL OR max_base_salary >= 0) AND (min_base_salary IS NULL OR reference_base_salary IS NULL OR reference_base_salary >= min_base_salary) AND (reference_base_salary IS NULL OR max_base_salary IS NULL OR max_base_salary >= reference_base_salary) AND (min_base_salary IS NULL OR max_base_salary IS NULL OR max_base_salary >= min_base_salary))', 'SELECT 1'
);
PREPARE add_role_salary_check_stmt FROM @add_role_salary_check_sql; EXECUTE add_role_salary_check_stmt; DEALLOCATE PREPARE add_role_salary_check_stmt;

SET @rename_allowance_table_sql = IF(
    (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'job_title_allowance_rules') > 0
    AND (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'role_compensation_policies') = 0,
    'RENAME TABLE job_title_allowance_rules TO role_compensation_policies', 'SELECT 1'
);
PREPARE rename_allowance_table_stmt FROM @rename_allowance_table_sql; EXECUTE rename_allowance_table_stmt; DEALLOCATE PREPARE rename_allowance_table_stmt;

-- 3. Restore active policy:manage grant for HR Manager (level 1, HR) and Top Director (level 2, GENERAL)
INSERT INTO permission_grants (
    user_id, permission_id, source_type, source_ref, scope_type, scope_key, status, valid_from, valid_to
)
SELECT
    u.id,
    p.id,
    'ROLE',
    CONCAT('ROLE_ASSIGNMENT:', u.id, ':', sr.id),
    'SCOPE_TENANT',
    'TENANT',
    'ACTIVE',
    NOW(),
    NULL
FROM users u
JOIN user_roles ur ON ur.user_id = u.id
JOIN system_roles sr ON sr.id = ur.role_id
JOIN departments d ON d.id = u.department_id
JOIN permissions p ON p.code = 'policy:manage'
WHERE (sr.role_code IN ('ROLE_MANAGER', 'ROLE_LINE_MANAGER') AND ur.level = 1 AND d.domain = 'HR')
   OR (sr.role_code IN ('ROLE_DIRECTOR', 'ROLE_EXECUTIVE') AND ur.level = 2 AND d.domain = 'GENERAL')
ON DUPLICATE KEY UPDATE
    status = 'ACTIVE',
    scope_type = 'SCOPE_TENANT',
    source_ref = VALUES(source_ref),
    valid_from = NOW(),
    valid_to = NULL;
