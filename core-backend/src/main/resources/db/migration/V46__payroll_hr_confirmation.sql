-- HR confirms a specific, checked payroll revision before executive approval.
ALTER TABLE payroll_revisions
    ADD COLUMN hr_confirmer_id BIGINT NULL,
    ADD COLUMN hr_confirmed_at DATETIME NULL,
    ADD COLUMN hr_confirmed_hash VARCHAR(64) NULL;

INSERT INTO permissions (code, name, module, description)
VALUES ('payroll:hr_confirm', 'Xác nhận bảng lương của nhân sự', 'PAYROLL',
        'HR xác nhận hoặc trả lại bản lương đã được thẩm tra trước khi giám đốc duyệt');

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT role.id, permission.id
FROM system_roles role
JOIN permissions permission ON permission.code = 'payroll:hr_confirm'
WHERE role.role_code = 'ROLE_HR_OFFICER';

INSERT IGNORE INTO role_permission_scope_types (role_id, permission_id, scope_type)
SELECT role.id, permission.id, 'SCOPE_TENANT'
FROM system_roles role
JOIN permissions permission ON permission.code = 'payroll:hr_confirm'
WHERE role.role_code = 'ROLE_HR_OFFICER';

-- V28 materialized grants, so backfill existing active HR appointments as well.
INSERT IGNORE INTO permission_grants
    (subject_id, source_id, permission_id, scope_id, status, valid_from)
SELECT assignment.user_id, source.id, permission.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM user_roles assignment
JOIN system_roles role ON role.id = assignment.role_id
JOIN permissions permission ON permission.code = 'payroll:hr_confirm'
JOIN authority_sources source
    ON source.subject_id = assignment.user_id
    AND source.source_type = 'ROLE_APPOINTMENT'
    AND source.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', assignment.user_id, ':', assignment.role_id)
    AND source.status = 'ACTIVE'
JOIN authorization_scopes scope
    ON scope.scope_type = 'SCOPE_TENANT' AND scope.target_kind = 'NONE'
WHERE role.role_code = 'ROLE_HR_OFFICER';
