SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `policies` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `title` VARCHAR(200) NOT NULL,
    `category` VARCHAR(80) NOT NULL,
    `summary` VARCHAR(500) NULL,
    `content` MEDIUMTEXT NOT NULL,
    `visibility` ENUM('PUBLIC', 'PRIVATE') NOT NULL DEFAULT 'PRIVATE',
    `required_permission_id` BIGINT NULL,
    `department_id` BIGINT NULL,
    `effective_from` DATE NULL,
    `effective_to` DATE NULL,
    `is_active` TINYINT(1) NOT NULL DEFAULT 1,
    `created_by` BIGINT NOT NULL,
    `updated_by` BIGINT NOT NULL,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_policy_visibility_active_dates` (`visibility`, `is_active`, `effective_from`, `effective_to`),
    KEY `idx_policy_department` (`department_id`),
    CONSTRAINT `fk_policy_required_permission` FOREIGN KEY (`required_permission_id`) REFERENCES `permissions` (`id`),
    CONSTRAINT `fk_policy_department` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`),
    CONSTRAINT `fk_policy_created_by` FOREIGN KEY (`created_by`) REFERENCES `users` (`id`),
    CONSTRAINT `fk_policy_updated_by` FOREIGN KEY (`updated_by`) REFERENCES `users` (`id`),
    CONSTRAINT `chk_policy_visibility_access` CHECK (
      (`visibility` = 'PUBLIC' AND `required_permission_id` IS NULL AND `department_id` IS NULL)
      OR (`visibility` = 'PRIVATE' AND `required_permission_id` IS NOT NULL)
    ),
    CONSTRAINT `chk_policy_effective_dates` CHECK (`effective_to` IS NULL OR `effective_from` IS NULL OR `effective_to` >= `effective_from`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO `permissions` (`code`, `name`, `module`, `description`)
VALUES
    ('policy:read', 'Xem chính sách công khai', 'POLICY', 'Xem các chính sách được công khai cho nhân viên'),
    ('policy:manage', 'Quản lý chính sách', 'POLICY', 'Tạo, cập nhật và ngừng áp dụng chính sách')
ON DUPLICATE KEY UPDATE `name` = VALUES(`name`), `module` = VALUES(`module`), `description` = VALUES(`description`);

INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN (
    'ROLE_ADMIN', 'ROLE_DIRECTOR', 'ROLE_EMPLOYEE', 'ROLE_EXECUTIVE', 'ROLE_HR_OFFICER',
    'ROLE_LINE_MANAGER', 'ROLE_MANAGER', 'ROLE_PAYROLL_OFFICER', 'ROLE_SPECIALIST', 'ROLE_STAFF', 'ROLE_HR_PAYROLL'
)
AND p.code = 'policy:read';

INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN ('ROLE_HR_OFFICER', 'ROLE_EXECUTIVE')
  AND p.code = 'policy:manage';

INSERT INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id, 'SCOPE_TENANT'
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN (
    'ROLE_ADMIN', 'ROLE_DIRECTOR', 'ROLE_EMPLOYEE', 'ROLE_EXECUTIVE', 'ROLE_HR_OFFICER',
    'ROLE_LINE_MANAGER', 'ROLE_MANAGER', 'ROLE_PAYROLL_OFFICER', 'ROLE_SPECIALIST', 'ROLE_STAFF', 'ROLE_HR_PAYROLL'
)
AND p.code = 'policy:read'
ON DUPLICATE KEY UPDATE `scope_type` = 'SCOPE_TENANT';

INSERT INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id, 'SCOPE_TENANT'
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN ('ROLE_HR_OFFICER', 'ROLE_EXECUTIVE')
  AND p.code = 'policy:manage'
ON DUPLICATE KEY UPDATE `scope_type` = 'SCOPE_TENANT';

INSERT IGNORE INTO `permission_grants` (`subject_id`, `source_id`, `permission_id`, `scope_id`, `status`, `valid_from`)
SELECT u.id, src.id, p.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM `users` u
JOIN `user_roles` ur ON ur.user_id = u.id
JOIN `system_roles` sr ON sr.id = ur.role_id
JOIN `authority_sources` src
  ON src.subject_id = u.id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.status = 'ACTIVE'
CROSS JOIN `permissions` p
JOIN `authorization_scopes` scope
  ON scope.scope_type = 'SCOPE_TENANT'
 AND scope.target_key = 'TENANT'
WHERE sr.role_code IN (
    'ROLE_ADMIN', 'ROLE_DIRECTOR', 'ROLE_EMPLOYEE', 'ROLE_EXECUTIVE', 'ROLE_HR_OFFICER',
    'ROLE_LINE_MANAGER', 'ROLE_MANAGER', 'ROLE_PAYROLL_OFFICER', 'ROLE_SPECIALIST', 'ROLE_STAFF', 'ROLE_HR_PAYROLL'
)
AND p.code = 'policy:read';

INSERT IGNORE INTO `permission_grants` (`subject_id`, `source_id`, `permission_id`, `scope_id`, `status`, `valid_from`)
SELECT u.id, src.id, p.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM `users` u
JOIN `user_roles` ur ON ur.user_id = u.id
JOIN `system_roles` sr ON sr.id = ur.role_id
JOIN `authority_sources` src
  ON src.subject_id = u.id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.status = 'ACTIVE'
CROSS JOIN `permissions` p
JOIN `authorization_scopes` scope
  ON scope.scope_type = 'SCOPE_TENANT'
 AND scope.target_key = 'TENANT'
WHERE sr.role_code IN ('ROLE_HR_OFFICER', 'ROLE_EXECUTIVE')
  AND p.code = 'policy:manage';
