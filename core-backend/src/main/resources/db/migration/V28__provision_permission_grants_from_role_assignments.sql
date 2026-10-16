-- V28: Cut over runtime authorization to permission grants.
-- Roles remain configurable bundles only; each effective permission is stored
-- with an explicit scope in permission_grants.

CREATE TABLE IF NOT EXISTS `role_permission_scope_types` (
    `role_id` BIGINT NOT NULL,
    `permission_id` BIGINT NOT NULL,
    `scope_type` VARCHAR(32) NOT NULL,
    PRIMARY KEY (`role_id`, `permission_id`),
    CONSTRAINT `fk_rpst_role` FOREIGN KEY (`role_id`) REFERENCES `system_roles` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_rpst_permission` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Ensure the concrete scopes used by grant provisioning exist for the one
-- operating organization. No platform scope is created or used.
INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `target_key`)
SELECT t.id, 'SCOPE_SELF', 'NONE', 'SELF' FROM `tenants` t;

INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `target_key`)
SELECT t.id, 'SCOPE_TENANT', 'NONE', 'TENANT' FROM `tenants` t;

INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `department_id`, `target_key`)
SELECT d.tenant_id, 'SCOPE_DEPT_DIRECT', 'DEPARTMENT', d.id, CONCAT('DEPARTMENT:', d.id)
FROM `departments` d
WHERE d.tenant_id IS NOT NULL;

INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `department_id`, `target_key`)
SELECT d.tenant_id, 'SCOPE_UNIT_TREE', 'DEPARTMENT', d.id, CONCAT('DEPARTMENT_TREE:', d.id)
FROM `departments` d
WHERE d.tenant_id IS NOT NULL;

INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `branch_id`, `target_key`)
SELECT b.tenant_id, 'SCOPE_ASSIGNED_BRANCH', 'BRANCH', b.id, CONCAT('BRANCH:', b.id)
FROM `branches` b
WHERE b.tenant_id IS NOT NULL;

-- Preserve existing role bundles as data and give every role-permission pair
-- one explicit default scope. Personal actions are SELF. Line-manager
-- bundles are restricted to the directly managed department; all other
-- existing standard bundles are scoped to the operating organization.
INSERT IGNORE INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT rp.role_id,
       rp.permission_id,
       CASE
           WHEN p.code IN (
               'attendance:checkin', 'attendance:read_own',
               'leave:submit', 'leave:submit_own', 'leave:read_own', 'leave:cancel_own',
               'correction:submit', 'payroll:read_own',
               'user:read_own', 'user:update_contact_own', 'user:request_info_change', 'user:update_bank_own',
               'face:register_first', 'face:request_reregister',
               'schedule:read_own', 'shift:swap_propose', 'shift:swap_accept'
           ) THEN 'SCOPE_SELF'
           WHEN sr.role_code IN ('ROLE_LINE_MANAGER', 'ROLE_MANAGER') THEN 'SCOPE_DEPT_DIRECT'
           ELSE 'SCOPE_TENANT'
       END
FROM `role_permissions` rp
JOIN `system_roles` sr ON sr.id = rp.role_id
JOIN `permissions` p ON p.id = rp.permission_id;

-- Legacy users are attached to an existing role bundle once. Unknown legacy
-- role values intentionally receive no role and therefore no permission.
INSERT IGNORE INTO `user_roles` (`user_id`, `role_id`)
SELECT u.id,
       sr.id
FROM `users` u
JOIN `system_roles` sr
  ON sr.tenant_id = u.tenant_id
 AND sr.role_code COLLATE utf8mb4_unicode_ci =
     (CASE u.role
         WHEN 'ROLE_MANAGER' THEN 'ROLE_LINE_MANAGER'
         ELSE u.role
      END) COLLATE utf8mb4_unicode_ci
WHERE u.tenant_id IS NOT NULL
  AND u.role IS NOT NULL
  AND u.role <> '';

-- One authority source is created per persisted user-role assignment.
INSERT INTO `authority_sources` (
    `tenant_id`, `subject_id`, `source_type`, `role_assignment_ref`, `status`, `valid_from`
)
SELECT u.tenant_id,
       ur.user_id,
       'ROLE_APPOINTMENT',
       CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id),
       'ACTIVE',
       CURRENT_TIMESTAMP
FROM `user_roles` ur
JOIN `users` u ON u.id = ur.user_id
LEFT JOIN `authority_sources` existing
  ON existing.subject_id = ur.user_id
 AND existing.source_type = 'ROLE_APPOINTMENT'
 AND existing.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
WHERE u.tenant_id IS NOT NULL
  AND existing.id IS NULL;

-- SELF and organization-wide grants.
INSERT IGNORE INTO `permission_grants` (
    `tenant_id`, `subject_id`, `source_id`, `permission_id`, `scope_id`, `status`, `valid_from`
)
SELECT u.tenant_id, ur.user_id, src.id, rpst.permission_id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM `user_roles` ur
JOIN `users` u ON u.id = ur.user_id
JOIN `role_permission_scope_types` rpst ON rpst.role_id = ur.role_id
JOIN `authority_sources` src
  ON src.subject_id = ur.user_id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
JOIN `authorization_scopes` scope
  ON scope.tenant_id = u.tenant_id
 AND scope.scope_type = rpst.scope_type
 AND scope.target_kind = 'NONE'
WHERE rpst.scope_type IN ('SCOPE_SELF', 'SCOPE_TENANT');

-- Department and unit-tree grants are materialized only for departments that
-- the user is explicitly assigned to manage.
INSERT IGNORE INTO `permission_grants` (
    `tenant_id`, `subject_id`, `source_id`, `permission_id`, `scope_id`, `status`, `valid_from`
)
SELECT u.tenant_id, ur.user_id, src.id, rpst.permission_id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM `user_roles` ur
JOIN `users` u ON u.id = ur.user_id
JOIN `role_permission_scope_types` rpst ON rpst.role_id = ur.role_id
JOIN `authority_sources` src
  ON src.subject_id = ur.user_id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
JOIN `departments` d ON d.tenant_id = u.tenant_id AND d.manager_id = u.id
JOIN `authorization_scopes` scope
  ON scope.tenant_id = u.tenant_id
 AND scope.scope_type = rpst.scope_type
 AND scope.department_id = d.id
WHERE rpst.scope_type IN ('SCOPE_DEPT_DIRECT', 'SCOPE_UNIT_TREE');

INSERT IGNORE INTO `permission_grants` (
    `tenant_id`, `subject_id`, `source_id`, `permission_id`, `scope_id`, `status`, `valid_from`
)
SELECT u.tenant_id, ur.user_id, src.id, rpst.permission_id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM `user_roles` ur
JOIN `users` u ON u.id = ur.user_id
JOIN `role_permission_scope_types` rpst ON rpst.role_id = ur.role_id
JOIN `authority_sources` src
  ON src.subject_id = ur.user_id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
JOIN `branches` b ON b.tenant_id = u.tenant_id AND b.manager_id = u.id
JOIN `authorization_scopes` scope
  ON scope.tenant_id = u.tenant_id
 AND scope.scope_type = 'SCOPE_ASSIGNED_BRANCH'
 AND scope.branch_id = b.id
WHERE rpst.scope_type = 'SCOPE_ASSIGNED_BRANCH';
