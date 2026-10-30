-- V76: Ánh xạ miền nhiệm vụ phòng ban, phân cấp chức danh và kế thừa Base Permissions (MDO-RBAC Engine)

SET NAMES utf8mb4;

-- 1. Bổ sung cột domain vào bảng departments nếu chưa tồn tại
SET @dbname = DATABASE();
SET @tablename = "departments";
SET @columnname = "domain";
SET @preparedStatement = (SELECT IF(
  (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = @dbname
      AND TABLE_NAME = @tablename
      AND COLUMN_NAME = @columnname
  ) > 0,
  "SELECT 1",
  "ALTER TABLE `departments` ADD COLUMN `domain` VARCHAR(50) NULL AFTER `department_name`;"
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

-- Cập nhật đúng miền nhiệm vụ cho các phòng ban hiện có
UPDATE `departments` SET `domain` = 'GENERAL' 
WHERE `department_code` = 'HN-BGD' OR `department_name` LIKE '%Ban Giám%';

UPDATE `departments` SET `domain` = 'HR' 
WHERE `department_code` = 'HN-HR' OR `department_name` LIKE '%Nhân sự%' OR `department_name` LIKE '%Nhân Sự%';

UPDATE `departments` SET `domain` = 'PAYROLL' 
WHERE `department_code` = 'HN-ACC' OR `department_name` LIKE '%Kế toán%' OR `department_name` LIKE '%Kế Toán%';

UPDATE `departments` SET `domain` = 'BUSINESS' 
WHERE `department_code` IN ('HN-SALES', 'DN-SALES', 'HCM-SALES', 'HN-OPS') 
   OR `department_name` LIKE '%Kinh doanh%' OR `department_name` LIKE '%Kinh Doanh%' OR `department_name` LIKE '%Vận hành%';

UPDATE `departments` SET `domain` = 'TECH' 
WHERE `department_code` IN ('HN-TECH', 'DN-TECH', 'HCM-TECH', 'HN-IT') 
   OR `department_name` LIKE '%Kỹ thuật%' OR `department_name` LIKE '%Kỹ Thuật%' OR `department_name` LIKE '%Công nghệ thông tin%' OR `department_name` LIKE '%Công Nghệ Thông Tin%';

-- 2. Tạo bảng ánh xạ miền nhiệm vụ và quyền chuyên môn domain_permissions
CREATE TABLE IF NOT EXISTS `domain_permissions` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `domain` VARCHAR(50) NOT NULL COMMENT 'Miền nhiệm vụ: GENERAL, HR, PAYROLL, TECH, BUSINESS',
    `permission_id` BIGINT NOT NULL,
    `description` VARCHAR(255) NULL,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_domain_permission` UNIQUE (`domain`, `permission_id`),
    CONSTRAINT `fk_domain_perm_permission` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Ánh xạ Miền nhiệm vụ phòng ban và Quyền chuyên môn';

-- Gán quyền cho các miền:
-- HR: schedule:assign, user:onboard, face:manage, attendance:export
INSERT IGNORE INTO `domain_permissions` (`domain`, `permission_id`, `description`)
SELECT 'HR', p.id, 'Quyền chuyên môn miền Nhân sự'
FROM `permissions` p
WHERE p.code IN ('schedule:assign', 'user:onboard', 'face:manage', 'attendance:export');

-- PAYROLL: payroll:calculate, payroll:verify, disbursement:create, insurance:enrollment_manage, payroll:export
INSERT IGNORE INTO `domain_permissions` (`domain`, `permission_id`, `description`)
SELECT 'PAYROLL', p.id, 'Quyền chuyên môn miền Tiền lương & Phúc lợi'
FROM `permissions` p
WHERE p.code IN ('payroll:calculate', 'payroll:verify', 'disbursement:create', 'insurance:enrollment_manage', 'payroll:export');

-- TECH: org:device_location_manage, system:config
INSERT IGNORE INTO `domain_permissions` (`domain`, `permission_id`, `description`)
SELECT 'TECH', p.id, 'Quyền chuyên môn miền Kỹ thuật & Công nghệ'
FROM `permissions` p
WHERE p.code IN ('org:device_location_manage', 'system:config');

-- BUSINESS: các quyền nội bộ tác nghiệp kinh doanh (report:department, report:export, org:read)
INSERT IGNORE INTO `domain_permissions` (`domain`, `permission_id`, `description`)
SELECT 'BUSINESS', p.id, 'Quyền chuyên môn miền Kinh doanh & Vận hành'
FROM `permissions` p
WHERE p.code IN ('report:department', 'report:export', 'org:read');

-- 3. Cập nhật system_roles bổ sung các role chuẩn nếu chưa có
INSERT INTO `system_roles` (`role_code`, `role_name`, `description`, `is_system_default`)
VALUES
('ROLE_DIRECTOR', 'Ban Giám Đốc (Director)', 'Lãnh đạo đơn vị / chi nhánh / công ty', TRUE),
('ROLE_MANAGER', 'Quản lý (Manager)', 'Quản lý phòng ban', TRUE),
('ROLE_SPECIALIST', 'Chuyên viên (Specialist)', 'Chuyên viên chuyên môn theo nghiệp vụ phòng ban', TRUE),
('ROLE_STAFF', 'Nhân viên (Staff)', 'Nhân viên tác nghiệp', TRUE)
ON DUPLICATE KEY UPDATE `role_name` = VALUES(`role_name`);

-- Xử lý check constraint chk_job_title_role
SET @drop_job_title_role_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND LOWER(table_name) = 'job_titles'
              AND LOWER(constraint_name) = 'chk_job_title_role' AND constraint_type = 'CHECK'),
    'ALTER TABLE job_titles DROP CHECK chk_job_title_role', 'SELECT 1');
PREPARE stmt FROM @drop_job_title_role_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Chuẩn hóa bảng job_titles
-- CEO (Tổng Giám đốc): Role ROLE_DIRECTOR, Level 2
INSERT INTO `job_titles` (`title_code`, `title_name`, `level`, `default_role`, `status`, `description`)
VALUES ('CEO', 'Tổng Giám đốc', 2, 'ROLE_DIRECTOR', 'ACTIVE', 'Tổng Giám đốc điều hành toàn công ty')
ON DUPLICATE KEY UPDATE 
    `title_name` = 'Tổng Giám đốc',
    `level` = 2,
    `default_role` = 'ROLE_DIRECTOR',
    `status` = 'ACTIVE',
    `description` = 'Tổng Giám đốc điều hành toàn công ty';

-- DIRECTOR (Giám đốc Chi nhánh): Role ROLE_DIRECTOR, Level 1
INSERT INTO `job_titles` (`title_code`, `title_name`, `level`, `default_role`, `status`, `description`)
VALUES ('DIRECTOR', 'Giám đốc Chi nhánh', 1, 'ROLE_DIRECTOR', 'ACTIVE', 'Giám đốc điều hành chi nhánh')
ON DUPLICATE KEY UPDATE 
    `title_name` = 'Giám đốc Chi nhánh',
    `level` = 1,
    `default_role` = 'ROLE_DIRECTOR',
    `status` = 'ACTIVE',
    `description` = 'Giám đốc điều hành chi nhánh';

-- DEPT_HEAD (Trưởng phòng): Role ROLE_MANAGER, Level 1
INSERT INTO `job_titles` (`title_code`, `title_name`, `level`, `default_role`, `status`, `description`)
VALUES ('DEPT_HEAD', 'Trưởng phòng', 1, 'ROLE_MANAGER', 'ACTIVE', 'Quản lý toàn bộ phòng ban chuyên môn')
ON DUPLICATE KEY UPDATE 
    `title_name` = 'Trưởng phòng', 
    `level` = 1, 
    `default_role` = 'ROLE_MANAGER', 
    `status` = 'ACTIVE',
    `description` = 'Quản lý toàn bộ phòng ban chuyên môn';

-- SPECIALIST (Chuyên viên): Role ROLE_SPECIALIST, Level 1
INSERT INTO `job_titles` (`title_code`, `title_name`, `level`, `default_role`, `status`, `description`)
VALUES ('SPECIALIST', 'Chuyên viên', 1, 'ROLE_SPECIALIST', 'ACTIVE', 'Nhân sự chuyên môn nghiệp vụ')
ON DUPLICATE KEY UPDATE 
    `title_name` = 'Chuyên viên',
    `level` = 1,
    `default_role` = 'ROLE_SPECIALIST',
    `status` = 'ACTIVE',
    `description` = 'Nhân sự chuyên môn nghiệp vụ';

-- OFFICIAL_STAFF (Nhân viên): Role ROLE_STAFF, Level 1
INSERT INTO `job_titles` (`title_code`, `title_name`, `level`, `default_role`, `status`, `description`)
VALUES ('OFFICIAL_STAFF', 'Nhân viên', 1, 'ROLE_STAFF', 'ACTIVE', 'Nhân sự thực thi tác nghiệp')
ON DUPLICATE KEY UPDATE 
    `title_name` = 'Nhân viên', 
    `level` = 1, 
    `default_role` = 'ROLE_STAFF', 
    `status` = 'ACTIVE',
    `description` = 'Nhân sự thực thi tác nghiệp';

-- Tái tạo check constraint chk_job_title_role
ALTER TABLE `job_titles` ADD CONSTRAINT `chk_job_title_role` CHECK (
    default_role IN (
        'ROLE_ADMIN',
        'ROLE_EXECUTIVE',
        'ROLE_DIRECTOR',
        'ROLE_MANAGER',
        'ROLE_SPECIALIST',
        'ROLE_STAFF',
        'ROLE_HR_OFFICER',
        'ROLE_PAYROLL_OFFICER',
        'ROLE_EMPLOYEE'
    )
);

-- Kế thừa 100% Base Permissions cho tất cả các chức danh
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id
FROM `job_titles` jt
CROSS JOIN `permissions` p
WHERE jt.title_code IN ('CEO', 'DIRECTOR', 'DEPT_HEAD', 'SPECIALIST', 'OFFICIAL_STAFF')
  AND p.code IN (
      'attendance:checkin', 'attendance:read_own',
      'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
      'correction:submit',
      'schedule:read_own', 'schedule:read',
      'payroll:read_own',
      'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
      'face:register_first', 'face:request_reregister',
      'shift:read',
      'shift:swap_propose', 'shift:swap_accept',
      'salary-advance:submit_own'
  );

-- Kế thừa 100% Base Permissions cho các vai trò mới
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN ('ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_SPECIALIST', 'ROLE_STAFF')
  AND p.code IN (
      'attendance:checkin', 'attendance:read_own',
      'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
      'correction:submit',
      'schedule:read_own', 'schedule:read',
      'payroll:read_own',
      'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
      'face:register_first', 'face:request_reregister',
      'shift:read',
      'shift:swap_propose', 'shift:swap_accept',
      'salary-advance:submit_own'
  );

INSERT IGNORE INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id, 'SCOPE_SELF'
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN ('ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_SPECIALIST', 'ROLE_STAFF')
  AND p.code IN (
      'attendance:checkin', 'attendance:read_own',
      'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
      'correction:submit',
      'schedule:read_own', 'schedule:read',
      'payroll:read_own',
      'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
      'face:register_first', 'face:request_reregister',
      'shift:read',
      'shift:swap_propose', 'shift:swap_accept',
      'salary-advance:submit_own'
  )
ON DUPLICATE KEY UPDATE scope_type = 'SCOPE_SELF';

-- Đồng bộ authority_sources cho người dùng có các vai trò mới
INSERT INTO `authority_sources` (`subject_id`, `source_type`, `role_assignment_ref`, `status`, `valid_from`)
SELECT u.id, 'ROLE_APPOINTMENT', CONCAT('ROLE_ASSIGNMENT:', u.id, ':', sr.id), 'ACTIVE', CURRENT_TIMESTAMP
FROM `users` u
JOIN `user_roles` ur ON ur.user_id = u.id
JOIN `system_roles` sr ON sr.id = ur.role_id
WHERE sr.role_code IN ('ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_SPECIALIST', 'ROLE_STAFF')
ON DUPLICATE KEY UPDATE status = 'ACTIVE';

-- Đồng bộ permission_grants cho người dùng có các vai trò mới
INSERT IGNORE INTO `permission_grants` (
    `subject_id`, `source_id`, `permission_id`, `scope_id`, `status`, `valid_from`
)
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
  ON scope.scope_type = 'SCOPE_SELF'
 AND scope.target_key = 'SELF'
WHERE sr.role_code IN ('ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_SPECIALIST', 'ROLE_STAFF')
  AND p.code IN (
      'attendance:checkin', 'attendance:read_own',
      'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
      'correction:submit',
      'schedule:read_own', 'schedule:read',
      'payroll:read_own',
      'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
      'face:register_first', 'face:request_reregister',
      'shift:read',
      'shift:swap_propose', 'shift:swap_accept',
      'salary-advance:submit_own'
  )
ON DUPLICATE KEY UPDATE status = 'ACTIVE', valid_to = NULL;
