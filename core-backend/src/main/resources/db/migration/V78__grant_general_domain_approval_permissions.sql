-- V78: Ánh xạ quyền phê duyệt cấp công ty cho miền GENERAL và ROLE_EXECUTIVE

SET NAMES utf8mb4;

INSERT IGNORE INTO `domain_permissions` (`domain`, `permission_id`, `description`)
SELECT 'GENERAL', p.id, 'Quyền phê duyệt và giám sát cấp công ty của Ban Giám đốc'
FROM `permissions` p
WHERE p.code IN (
    'attendance:read_scope',
    'leave:read_scope',
    'leave:approve',
    'leave:approve_ot',
    'correction:approve',
    'report:executive',
    'salary:change_approve',
    'payroll:read_all',
    'payroll:approve',
    'payroll:reject',
    'disbursement:sign_approve',
    'allowance:policy_approve',
    'insurance:declaration_approve',
    'leave:policy_manage',
    'org:structure_approve'
);

INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_EXECUTIVE'
  AND p.code IN (
      'attendance:read_scope',
      'leave:read_scope',
      'leave:approve',
      'leave:approve_ot',
      'correction:approve',
      'report:executive',
      'salary:change_approve',
      'payroll:read_all',
      'payroll:approve',
      'payroll:reject',
      'disbursement:sign_approve',
      'allowance:policy_approve',
      'insurance:declaration_approve',
      'leave:policy_manage',
      'org:structure_approve'
  );

INSERT INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id, 'SCOPE_TENANT'
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_EXECUTIVE'
  AND p.code IN (
      'attendance:read_scope',
      'leave:read_scope',
      'leave:approve',
      'leave:approve_ot',
      'correction:approve',
      'report:executive',
      'salary:change_approve',
      'payroll:read_all',
      'payroll:approve',
      'payroll:reject',
      'disbursement:sign_approve',
      'allowance:policy_approve',
      'insurance:declaration_approve',
      'leave:policy_manage',
      'org:structure_approve'
  )
ON DUPLICATE KEY UPDATE `scope_type` = 'SCOPE_TENANT';

INSERT IGNORE INTO `permission_grants` (
    `subject_id`, `source_id`, `permission_id`, `scope_id`, `status`, `valid_from`
)
SELECT u.id, src.id, p.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM `users` u
JOIN `user_roles` ur ON ur.user_id = u.id
JOIN `system_roles` sr ON sr.id = ur.role_id AND sr.role_code = 'ROLE_EXECUTIVE'
JOIN `authority_sources` src
  ON src.subject_id = u.id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.status = 'ACTIVE'
CROSS JOIN `permissions` p
JOIN `authorization_scopes` scope
  ON scope.scope_type = 'SCOPE_TENANT'
 AND scope.target_key = 'TENANT'
WHERE p.code IN (
    'attendance:read_scope',
    'leave:read_scope',
    'leave:approve',
    'leave:approve_ot',
    'correction:approve',
    'report:executive',
    'salary:change_approve',
    'payroll:read_all',
    'payroll:approve',
    'payroll:reject',
    'disbursement:sign_approve',
    'allowance:policy_approve',
    'insurance:declaration_approve',
    'leave:policy_manage',
    'org:structure_approve'
);
