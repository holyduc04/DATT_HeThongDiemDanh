CREATE TABLE salary_advance_policies (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    max_per_request BIGINT NOT NULL,
    max_per_month BIGINT NOT NULL,
    source_note VARCHAR(500) NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_salary_advance_policy_creator FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT chk_salary_advance_policy_amount CHECK (max_per_request > 0 AND max_per_month >= max_per_request),
    CONSTRAINT chk_salary_advance_policy_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    INDEX idx_salary_advance_policy_dates (effective_from, effective_to)
);

ALTER TABLE salary_advances
    ADD COLUMN submitted_policy_id BIGINT NULL,
    ADD COLUMN approved_policy_id BIGINT NULL,
    ADD CONSTRAINT fk_salary_advance_submitted_policy FOREIGN KEY (submitted_policy_id) REFERENCES salary_advance_policies(id),
    ADD CONSTRAINT fk_salary_advance_approved_policy FOREIGN KEY (approved_policy_id) REFERENCES salary_advance_policies(id);

CREATE INDEX idx_salary_advance_limit ON salary_advances (user_id, year, month, status);

INSERT INTO permissions (code, name, module, description)
VALUES ('salary-advance:policy_manage', 'Ban hành hạn mức tạm ứng', 'PAYROLL',
        'Ban hành chính sách hạn mức tạm ứng theo kỳ có hiệu lực và căn cứ quyết định');

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT role.id, permission.id FROM system_roles role
JOIN permissions permission ON permission.code = 'salary-advance:policy_manage'
WHERE role.role_code = 'ROLE_EXECUTIVE';

INSERT IGNORE INTO role_permission_scope_types (role_id, permission_id, scope_type)
SELECT role.id, permission.id, 'SCOPE_TENANT' FROM system_roles role
JOIN permissions permission ON permission.code = 'salary-advance:policy_manage'
WHERE role.role_code = 'ROLE_EXECUTIVE';

INSERT IGNORE INTO permission_grants
    (subject_id, source_id, permission_id, scope_id, status, valid_from)
SELECT assignment.user_id, source.id, permission.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM user_roles assignment
JOIN system_roles role ON role.id = assignment.role_id
JOIN permissions permission ON permission.code = 'salary-advance:policy_manage'
JOIN authority_sources source
    ON source.subject_id = assignment.user_id
    AND source.source_type = 'ROLE_APPOINTMENT'
    AND source.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', assignment.user_id, ':', assignment.role_id)
    AND source.status = 'ACTIVE'
JOIN authorization_scopes scope
    ON scope.scope_type = 'SCOPE_TENANT' AND scope.target_kind = 'NONE'
WHERE role.role_code = 'ROLE_EXECUTIVE';
