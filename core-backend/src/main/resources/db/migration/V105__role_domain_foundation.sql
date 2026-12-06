-- Role and department domain are the authorization foundation. Job title is
-- descriptive HR metadata only (job_title_permissions retired in V94).
-- Level is stored directly on user_roles (0=staff/intern, 1=manager/branch director, 2=CEO).

DROP PROCEDURE IF EXISTS `sp_v105_add_user_role_level`;
DELIMITER //
CREATE PROCEDURE `sp_v105_add_user_role_level`()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_roles' AND COLUMN_NAME = 'level'
    ) THEN
        ALTER TABLE `user_roles` ADD COLUMN `level` INT NOT NULL DEFAULT 0;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_roles'
          AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = 'chk_user_role_level'
    ) THEN
        ALTER TABLE `user_roles` ADD CONSTRAINT `chk_user_role_level` CHECK (`level` BETWEEN 0 AND 2);
    END IF;
END //
DELIMITER ;
CALL `sp_v105_add_user_role_level`();
DROP PROCEDURE IF EXISTS `sp_v105_add_user_role_level`;

UPDATE `user_roles` ur
JOIN `system_roles` sr ON sr.id = ur.role_id
JOIN `users` u ON u.id = ur.user_id
LEFT JOIN `job_titles` jt ON jt.id = u.job_title_id
SET ur.level = CASE
    WHEN sr.role_code = 'ROLE_DIRECTOR' AND jt.title_code = 'CEO' THEN 2
    WHEN sr.role_code IN ('ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER') THEN 1
    ELSE 0
END;

INSERT INTO `system_roles` (`role_code`, `role_name`, `description`, `is_system_default`)
VALUES ('ROLE_INTERN', 'Thực tập sinh', 'Vai trò nghiệp vụ giới hạn cho nhân sự thực tập', TRUE)
ON DUPLICATE KEY UPDATE `role_name` = VALUES(`role_name`);

INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id,
       CASE WHEN p.code = 'policy:read' THEN 'SCOPE_TENANT' ELSE 'SCOPE_SELF' END
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_INTERN'
  AND p.code IN ('attendance:checkin', 'attendance:read_own',
                 'schedule:read_own', 'user:read_own', 'policy:read');

INSERT INTO `job_titles` (`title_code`, `title_name`, `level`, `default_role`, `status`, `description`)
VALUES ('HR_SPECIALIST', 'Chuyên viên nhân sự', 1, 'ROLE_EMPLOYEE', 'ACTIVE', 'Nghiệp vụ nhân sự thuộc domain HR'),
       ('PAYROLL_SPECIALIST', 'Chuyên viên tiền lương', 1, 'ROLE_EMPLOYEE', 'ACTIVE', 'Nghiệp vụ tiền lương thuộc domain PAYROLL'),
       ('INTERN', 'Thực tập sinh', 1, 'ROLE_EMPLOYEE', 'ACTIVE', 'Chức danh thực tập; vai trò cấp riêng khi phân công')
ON DUPLICATE KEY UPDATE `title_name` = VALUES(`title_name`), `description` = VALUES(`description`);
