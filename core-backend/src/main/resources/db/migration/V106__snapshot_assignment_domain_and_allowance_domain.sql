-- Keep compensation policy scoped when several historical demo titles
-- converge on a single canonical job title. Data cleanup is a guarded
-- local demo operation, not a global Flyway deletion of custom titles.
ALTER TABLE employment_assignment_versions
    ADD COLUMN domain VARCHAR(50) NULL AFTER branch_id;

UPDATE employment_assignment_versions e
LEFT JOIN users u ON u.id = e.user_id
LEFT JOIN departments d ON d.id = u.department_id
SET e.domain = COALESCE(NULLIF(TRIM(d.domain), ''), 'GENERAL');

ALTER TABLE employment_assignment_versions
    MODIFY COLUMN domain VARCHAR(50) NOT NULL;

ALTER TABLE job_title_allowance_rules
    ADD COLUMN domain VARCHAR(50) NOT NULL DEFAULT 'ALL' AFTER job_title_id,
    DROP INDEX uq_allowance_title_start,
    ADD UNIQUE KEY uq_allowance_title_domain_start (job_title_id, domain, effective_from);
