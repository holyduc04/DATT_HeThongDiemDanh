-- Unify compensation policies by dynamic system_roles.id and link them to Policy documents.
-- Preserves existing IDs and historical FKs on payroll_lines, payroll_line_segments,
-- and insurance_monthly_declarations without hardcoding role codes or salary figures.

-- 1. Snapshot dynamic role_id & role_level inside employment_assignment_versions
ALTER TABLE employment_assignment_versions
    ADD COLUMN role_id BIGINT NULL AFTER job_title_id,
    ADD COLUMN role_level INT NOT NULL DEFAULT 0 AFTER role_id;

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
    MODIFY COLUMN role_id BIGINT NOT NULL,
    ADD KEY idx_assignment_role (role_id, role_level),
    ADD CONSTRAINT fk_assignment_role FOREIGN KEY (role_id) REFERENCES system_roles(id);

-- 2. Transform job_title_allowance_rules into role_compensation_policies (remove job_title_id)
ALTER TABLE job_title_allowance_rules
    ADD COLUMN role_id BIGINT NULL AFTER job_title_id,
    ADD COLUMN role_level INT NOT NULL DEFAULT 0 AFTER role_id,
    ADD COLUMN min_base_salary DECIMAL(15,2) NULL DEFAULT NULL AFTER domain,
    ADD COLUMN reference_base_salary DECIMAL(15,2) NULL DEFAULT NULL AFTER min_base_salary,
    ADD COLUMN max_base_salary DECIMAL(15,2) NULL DEFAULT NULL AFTER reference_base_salary,
    ADD COLUMN source_policy_id BIGINT NULL AFTER approved_by,
    ADD COLUMN notes VARCHAR(500) NULL AFTER source_policy_id;

UPDATE job_title_allowance_rules a
LEFT JOIN (
    SELECT job_title_id, domain, MAX(role_id) AS role_id, MAX(role_level) AS role_level
    FROM employment_assignment_versions
    GROUP BY job_title_id, domain
) by_dom ON by_dom.job_title_id = a.job_title_id AND by_dom.domain = a.domain
LEFT JOIN (
    SELECT job_title_id, MAX(role_id) AS role_id, MAX(role_level) AS role_level
    FROM employment_assignment_versions
    GROUP BY job_title_id
) by_title ON by_title.job_title_id = a.job_title_id
LEFT JOIN job_titles jt ON jt.id = a.job_title_id
LEFT JOIN system_roles sr_def ON sr_def.role_code = jt.default_role
SET a.role_id = COALESCE(by_dom.role_id, by_title.role_id, sr_def.id, (SELECT MIN(id) FROM system_roles)),
    a.role_level = COALESCE(by_dom.role_level, by_title.role_level, 0);

ALTER TABLE job_title_allowance_rules
    MODIFY COLUMN role_id BIGINT NOT NULL,
    DROP FOREIGN KEY fk_allowance_job_title,
    DROP INDEX uq_allowance_title_domain_start,
    DROP INDEX idx_allowance_effective,
    DROP COLUMN job_title_id,
    ADD UNIQUE KEY uq_role_comp_role_level_domain_start (role_id, role_level, domain, effective_from),
    ADD KEY idx_role_comp_effective (role_id, role_level, domain, effective_from, effective_to),
    ADD CONSTRAINT fk_role_comp_role FOREIGN KEY (role_id) REFERENCES system_roles(id),
    ADD CONSTRAINT fk_role_comp_source_policy FOREIGN KEY (source_policy_id) REFERENCES policies(id),
    ADD CONSTRAINT chk_role_salary_range CHECK (
        (min_base_salary IS NULL OR min_base_salary >= 0)
        AND (reference_base_salary IS NULL OR reference_base_salary >= 0)
        AND (max_base_salary IS NULL OR max_base_salary >= 0)
        AND (min_base_salary IS NULL OR reference_base_salary IS NULL OR reference_base_salary >= min_base_salary)
        AND (reference_base_salary IS NULL OR max_base_salary IS NULL OR max_base_salary >= reference_base_salary)
        AND (min_base_salary IS NULL OR max_base_salary IS NULL OR max_base_salary >= min_base_salary)
    );

RENAME TABLE job_title_allowance_rules TO role_compensation_policies;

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
