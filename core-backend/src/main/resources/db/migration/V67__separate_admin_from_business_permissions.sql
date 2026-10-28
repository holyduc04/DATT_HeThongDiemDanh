-- Keep ROLE_ADMIN limited to technical administration and account provisioning.
-- Business permissions belong to HR, line managers, executives and payroll roles.

SET NAMES utf8mb4;

-- Revoke active grants that came from a ROLE_ADMIN appointment. Direct grants and
-- grants from a second business role are intentionally preserved.
DELETE pg
FROM permission_grants pg
JOIN permissions p ON p.id = pg.permission_id
JOIN authority_sources src
  ON src.id = pg.source_id
 AND src.source_type = 'ROLE_APPOINTMENT'
JOIN user_roles ur
  ON ur.user_id = pg.subject_id
 AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
JOIN system_roles sr
  ON sr.id = ur.role_id
 AND sr.role_code = 'ROLE_ADMIN'
WHERE p.code NOT IN (
    'user:create',
    'face:manage',
    'system:config',
    'role:manage',
    'role:assign_standard',
    'audit:read',
    'audit:read_tenant'
);

DELETE rpst
FROM role_permission_scope_types rpst
JOIN system_roles sr ON sr.id = rpst.role_id AND sr.role_code = 'ROLE_ADMIN'
JOIN permissions p ON p.id = rpst.permission_id
WHERE p.code NOT IN (
    'user:create',
    'face:manage',
    'system:config',
    'role:manage',
    'role:assign_standard',
    'audit:read',
    'audit:read_tenant'
);

DELETE rp
FROM role_permissions rp
JOIN system_roles sr ON sr.id = rp.role_id AND sr.role_code = 'ROLE_ADMIN'
JOIN permissions p ON p.id = rp.permission_id
WHERE p.code NOT IN (
    'user:create',
    'face:manage',
    'system:config',
    'role:manage',
    'role:assign_standard',
    'audit:read',
    'audit:read_tenant'
);

-- Face extraction is part of initial account provisioning in the Admin form.
INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT sr.id, p.id
FROM system_roles sr
JOIN permissions p ON p.code IN (
    'user:create',
    'face:manage',
    'system:config',
    'role:manage',
    'role:assign_standard',
    'audit:read',
    'audit:read_tenant'
)
WHERE sr.role_code = 'ROLE_ADMIN';

INSERT IGNORE INTO role_permission_scope_types (role_id, permission_id, scope_type)
SELECT sr.id, p.id, 'SCOPE_TENANT'
FROM system_roles sr
JOIN permissions p ON p.code = 'face:manage'
WHERE sr.role_code = 'ROLE_ADMIN';

INSERT IGNORE INTO permission_grants (
    subject_id, source_id, permission_id, scope_id, status, valid_from
)
SELECT ur.user_id, src.id, p.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM user_roles ur
JOIN system_roles sr ON sr.id = ur.role_id AND sr.role_code = 'ROLE_ADMIN'
JOIN permissions p ON p.code = 'face:manage'
JOIN authority_sources src
  ON src.subject_id = ur.user_id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
 AND src.status = 'ACTIVE'
JOIN authorization_scopes scope
  ON scope.scope_type = 'SCOPE_TENANT'
 AND scope.target_kind = 'NONE'
ON DUPLICATE KEY UPDATE
    status = 'ACTIVE',
    valid_from = CURRENT_TIMESTAMP,
    valid_to = NULL;

-- Shift definitions are an HR business responsibility, not a system operation.
INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT sr.id, p.id
FROM system_roles sr
JOIN permissions p ON p.code = 'shift:write'
WHERE sr.role_code = 'ROLE_HR_OFFICER';

INSERT IGNORE INTO role_permission_scope_types (role_id, permission_id, scope_type)
SELECT sr.id, p.id, 'SCOPE_TENANT'
FROM system_roles sr
JOIN permissions p ON p.code = 'shift:write'
WHERE sr.role_code = 'ROLE_HR_OFFICER';

INSERT IGNORE INTO permission_grants (
    subject_id, source_id, permission_id, scope_id, status, valid_from
)
SELECT ur.user_id, src.id, p.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM user_roles ur
JOIN system_roles sr ON sr.id = ur.role_id AND sr.role_code = 'ROLE_HR_OFFICER'
JOIN permissions p ON p.code = 'shift:write'
JOIN authority_sources src
  ON src.subject_id = ur.user_id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
 AND src.status = 'ACTIVE'
JOIN authorization_scopes scope
  ON scope.scope_type = 'SCOPE_TENANT'
 AND scope.target_kind = 'NONE'
ON DUPLICATE KEY UPDATE
    status = 'ACTIVE',
    valid_from = CURRENT_TIMESTAMP,
    valid_to = NULL;
