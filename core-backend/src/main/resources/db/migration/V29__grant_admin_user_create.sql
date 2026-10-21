-- Admin can create user accounts within the operating organization.
-- Runtime authorization reads permission_grants, so update the role bundle,
-- its scope mapping, and grants for existing Admin appointments together.

INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
JOIN `permissions` p ON p.code = 'user:create'
WHERE sr.role_code = 'ROLE_ADMIN';

INSERT IGNORE INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id, 'SCOPE_TENANT'
FROM `system_roles` sr
JOIN `permissions` p ON p.code = 'user:create'
WHERE sr.role_code = 'ROLE_ADMIN';

INSERT INTO `authority_sources` (
    `tenant_id`, `subject_id`, `source_type`, `role_assignment_ref`, `status`, `valid_from`
)
SELECT u.tenant_id, ur.user_id, 'ROLE_APPOINTMENT',
       CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id),
       'ACTIVE', CURRENT_TIMESTAMP
FROM `user_roles` ur
JOIN `users` u ON u.id = ur.user_id
JOIN `system_roles` sr ON sr.id = ur.role_id AND sr.role_code = 'ROLE_ADMIN'
WHERE NOT EXISTS (
    SELECT 1 FROM `authority_sources` src
    WHERE src.subject_id = ur.user_id
      AND src.source_type = 'ROLE_APPOINTMENT'
      AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
      AND src.status = 'ACTIVE'
);

INSERT INTO `permission_grants` (
    `tenant_id`, `subject_id`, `source_id`, `permission_id`, `scope_id`, `status`, `valid_from`
)
SELECT u.tenant_id, ur.user_id, src.id, p.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM `user_roles` ur
JOIN `users` u ON u.id = ur.user_id
JOIN `system_roles` sr ON sr.id = ur.role_id AND sr.role_code = 'ROLE_ADMIN'
JOIN `permissions` p ON p.code = 'user:create'
JOIN `authority_sources` src
  ON src.subject_id = ur.user_id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
 AND src.status = 'ACTIVE'
JOIN `authorization_scopes` scope
  ON scope.tenant_id = u.tenant_id
 AND scope.scope_type = 'SCOPE_TENANT'
 AND scope.target_kind = 'NONE'
ON DUPLICATE KEY UPDATE
    `status` = 'ACTIVE',
    `valid_from` = CURRENT_TIMESTAMP,
    `valid_to` = NULL;
