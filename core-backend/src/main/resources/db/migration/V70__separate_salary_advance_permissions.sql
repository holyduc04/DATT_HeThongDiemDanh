-- Separate salary advance submission, visibility and approval from payroll adjustment permissions.

INSERT IGNORE INTO permissions (code, name, module, description) VALUES
    ('salary-advance:submit_own', 'Gửi đơn tạm ứng của bản thân', 'PAYROLL',
     'Người lao động xem chính sách, gửi và xem đơn tạm ứng của chính mình'),
    ('salary-advance:read', 'Xem đơn tạm ứng', 'PAYROLL',
     'Xem danh sách đơn tạm ứng trong phạm vi dữ liệu được giao'),
    ('salary-advance:approve', 'Duyệt đơn tạm ứng', 'PAYROLL',
     'Phê duyệt hoặc từ chối đơn tạm ứng trong phạm vi dữ liệu được giao'),
    ('salary-advance:create_for_employee', 'Lập đơn tạm ứng cho nhân viên', 'PAYROLL',
     'Lập đơn tạm ứng thay nhân viên trong phạm vi dữ liệu được giao');

-- Every business user can submit a request for their own account.
INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT role.id, permission.id
FROM system_roles role
JOIN permissions permission ON permission.code = 'salary-advance:submit_own'
WHERE role.role_code IN (
    'ROLE_EMPLOYEE', 'ROLE_LINE_MANAGER', 'ROLE_MANAGER', 'ROLE_HR_OFFICER',
    'ROLE_PAYROLL_OFFICER', 'ROLE_HR_PAYROLL', 'ROLE_EXECUTIVE'
);

INSERT IGNORE INTO role_permission_scope_types (role_id, permission_id, scope_type)
SELECT role.id, permission.id, 'SCOPE_SELF'
FROM system_roles role
JOIN permissions permission ON permission.code = 'salary-advance:submit_own'
WHERE role.role_code IN (
    'ROLE_EMPLOYEE', 'ROLE_LINE_MANAGER', 'ROLE_MANAGER', 'ROLE_HR_OFFICER',
    'ROLE_PAYROLL_OFFICER', 'ROLE_HR_PAYROLL', 'ROLE_EXECUTIVE'
);

-- HR validates eligibility and may create a request for an employee. Payroll and
-- executives only receive the visibility required for their later workflow steps.
INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT role.id, permission.id
FROM system_roles role
JOIN permissions permission ON
       (role.role_code = 'ROLE_HR_OFFICER'
        AND permission.code IN ('salary-advance:read', 'salary-advance:approve',
                                'salary-advance:create_for_employee'))
    OR (role.role_code IN ('ROLE_PAYROLL_OFFICER', 'ROLE_HR_PAYROLL', 'ROLE_EXECUTIVE')
        AND permission.code = 'salary-advance:read');

INSERT IGNORE INTO role_permission_scope_types (role_id, permission_id, scope_type)
SELECT role.id, permission.id, 'SCOPE_TENANT'
FROM system_roles role
JOIN permissions permission ON
       (role.role_code = 'ROLE_HR_OFFICER'
        AND permission.code IN ('salary-advance:read', 'salary-advance:approve',
                                'salary-advance:create_for_employee'))
    OR (role.role_code IN ('ROLE_PAYROLL_OFFICER', 'ROLE_HR_PAYROLL', 'ROLE_EXECUTIVE')
        AND permission.code = 'salary-advance:read');

-- Materialize grants for appointments that already exist (V28 model).
INSERT IGNORE INTO permission_grants
    (subject_id, source_id, permission_id, scope_id, status, valid_from)
SELECT assignment.user_id, source.id, permission.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM user_roles assignment
JOIN system_roles role ON role.id = assignment.role_id
JOIN permissions permission ON permission.code = 'salary-advance:submit_own'
JOIN authority_sources source
  ON source.subject_id = assignment.user_id
 AND source.source_type = 'ROLE_APPOINTMENT'
 AND source.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', assignment.user_id, ':', assignment.role_id)
 AND source.status = 'ACTIVE'
JOIN authorization_scopes scope
  ON scope.scope_type = 'SCOPE_SELF'
 AND scope.target_kind = 'NONE'
WHERE role.role_code IN (
    'ROLE_EMPLOYEE', 'ROLE_LINE_MANAGER', 'ROLE_MANAGER', 'ROLE_HR_OFFICER',
    'ROLE_PAYROLL_OFFICER', 'ROLE_HR_PAYROLL', 'ROLE_EXECUTIVE'
);

INSERT IGNORE INTO permission_grants
    (subject_id, source_id, permission_id, scope_id, status, valid_from)
SELECT assignment.user_id, source.id, permission.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM user_roles assignment
JOIN system_roles role ON role.id = assignment.role_id
JOIN permissions permission ON
       (role.role_code = 'ROLE_HR_OFFICER'
        AND permission.code IN ('salary-advance:read', 'salary-advance:approve',
                                'salary-advance:create_for_employee'))
    OR (role.role_code IN ('ROLE_PAYROLL_OFFICER', 'ROLE_HR_PAYROLL', 'ROLE_EXECUTIVE')
        AND permission.code = 'salary-advance:read')
JOIN authority_sources source
  ON source.subject_id = assignment.user_id
 AND source.source_type = 'ROLE_APPOINTMENT'
 AND source.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', assignment.user_id, ':', assignment.role_id)
 AND source.status = 'ACTIVE'
JOIN authorization_scopes scope
  ON scope.scope_type = 'SCOPE_TENANT'
 AND scope.target_kind = 'NONE';
