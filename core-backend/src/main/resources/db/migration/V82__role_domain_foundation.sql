-- Role and department domain are the authorization foundation. Job title is
-- descriptive metadata plus a separately bounded permission extension.
-- Existing title data is used once to backfill director level, never at runtime.

CREATE TABLE `user_role_levels` (
    `id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    `user_id` BIGINT NOT NULL,
    `role_id` BIGINT NOT NULL,
    `level` INT NOT NULL DEFAULT 0,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY `uq_user_role_level` (`user_id`, `role_id`),
    CONSTRAINT `fk_url_assignment` FOREIGN KEY (`user_id`, `role_id`)
        REFERENCES `user_roles` (`user_id`, `role_id`) ON DELETE CASCADE,
    CONSTRAINT `chk_user_role_level` CHECK (`level` BETWEEN 0 AND 2)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO `user_role_levels` (`user_id`, `role_id`, `level`)
SELECT ur.user_id, ur.role_id,
       CASE
           WHEN sr.role_code = 'ROLE_DIRECTOR' AND jt.title_code = 'CEO' THEN 2
           WHEN sr.role_code IN ('ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER') THEN 1
           ELSE 0
       END
FROM `user_roles` ur
JOIN `system_roles` sr ON sr.id = ur.role_id
JOIN `users` u ON u.id = ur.user_id
LEFT JOIN `job_titles` jt ON jt.id = u.job_title_id;

INSERT INTO `system_roles` (`role_code`, `role_name`, `description`, `is_system_default`)
VALUES ('ROLE_INTERN', 'Thực tập sinh', 'Vai trò nghiệp vụ giới hạn cho nhân sự thực tập', TRUE)
ON DUPLICATE KEY UPDATE `role_name` = VALUES(`role_name`);

INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id FROM `system_roles` sr CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_INTERN'
  AND p.code IN ('attendance:checkin', 'attendance:read_own',
                 'schedule:read_own', 'user:read_own', 'policy:read');

INSERT IGNORE INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id,
       CASE WHEN p.code = 'policy:read' THEN 'SCOPE_TENANT' ELSE 'SCOPE_SELF' END
FROM `system_roles` sr JOIN `role_permissions` rp ON rp.role_id = sr.id
JOIN `permissions` p ON p.id = rp.permission_id
WHERE sr.role_code = 'ROLE_INTERN';

INSERT INTO `job_titles` (`title_code`, `title_name`, `level`, `default_role`, `status`, `description`)
VALUES ('HR_SPECIALIST', 'Chuyên viên nhân sự', 1, 'ROLE_STAFF', 'ACTIVE', 'Nghiệp vụ nhân sự thuộc domain HR'),
       ('PAYROLL_SPECIALIST', 'Chuyên viên tiền lương', 1, 'ROLE_STAFF', 'ACTIVE', 'Nghiệp vụ tiền lương thuộc domain PAYROLL'),
       ('INTERN', 'Thực tập sinh', 1, 'ROLE_STAFF', 'ACTIVE', 'Chức danh thực tập; vai trò cấp riêng khi phân công')
ON DUPLICATE KEY UPDATE `title_name` = VALUES(`title_name`), `description` = VALUES(`description`);

INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE (jt.title_code = 'HR_SPECIALIST' AND p.code IN ('user:onboard', 'face:manage', 'attendance:export'))
   OR (jt.title_code = 'PAYROLL_SPECIALIST' AND p.code IN ('payroll:calculate', 'payroll:export'));
