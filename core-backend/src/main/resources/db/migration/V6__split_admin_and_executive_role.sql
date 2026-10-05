-- ============================================================================
-- V6: TÁCH BIỆT VAI TRÒ QUẢN TRỊ VIÊN KỸ THUẬT (ROLE_ADMIN) VÀ BAN LÃNH ĐẠO (ROLE_EXECUTIVE)
-- ============================================================================

SET NAMES utf8mb4;

-- Dùng Stored Procedure để kiểm tra và cập nhật cấu trúc schema an toàn 100%
DROP PROCEDURE IF EXISTS upgrade_v6_schema;

DELIMITER //
CREATE PROCEDURE upgrade_v6_schema()
BEGIN
    -- 1. Đảm bảo cột job_title_id tồn tại trong bảng users
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS 
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'job_title_id'
    ) THEN
        ALTER TABLE `users` ADD COLUMN `job_title_id` BIGINT NULL AFTER `role`;
    END IF;

    -- 2. Đảm bảo cột job_title tồn tại trong bảng users
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS 
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'job_title'
    ) THEN
        ALTER TABLE `users` ADD COLUMN `job_title` VARCHAR(255) NULL AFTER `job_title_id`;
    END IF;

    -- 3. Đảm bảo cột default_role tồn tại trong bảng job_titles
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS 
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'job_titles' AND COLUMN_NAME = 'default_role'
    ) THEN
        ALTER TABLE `job_titles` ADD COLUMN `default_role` VARCHAR(50) NOT NULL DEFAULT 'ROLE_EMPLOYEE' AFTER `level`;
    END IF;

    -- 4. Xóa check constraint cũ trên job_titles nếu đang tồn tại
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS 
        WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'job_titles' AND CONSTRAINT_NAME = 'chk_job_title_role'
    ) THEN
        ALTER TABLE `job_titles` DROP CHECK `chk_job_title_role`;
    END IF;
END //
DELIMITER ;

CALL upgrade_v6_schema();
DROP PROCEDURE IF EXISTS upgrade_v6_schema;

-- 5. Tạo lại check constraint hỗ trợ ROLE_EXECUTIVE
ALTER TABLE `job_titles` ADD CONSTRAINT `chk_job_title_role` 
CHECK (`default_role` IN ('ROLE_ADMIN', 'ROLE_EXECUTIVE', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER', 'ROLE_HR_PAYROLL', 'ROLE_EMPLOYEE'));

-- 6. Bổ sung chức danh Quản trị viên hệ thống (IT System Admin)
INSERT INTO `job_titles` (`title_code`, `title_name`, `level`, `default_role`, `description`, `status`)
VALUES 
    ('SYS_ADMIN', 'Quản trị viên Hệ thống (IT Admin)', 8, 'ROLE_ADMIN', 'Phụ trách vận hành kỹ thuật, bảo mật tài khoản, tham số cấu hình và hạ tầng phần mềm', 'ACTIVE')
ON DUPLICATE KEY UPDATE 
    `title_name` = VALUES(`title_name`),
    `level` = VALUES(`level`),
    `default_role` = VALUES(`default_role`);

-- 7. Cập nhật vai trò mặc định của Ban Lãnh Đạo (CEO, Giám Đốc) thành ROLE_EXECUTIVE
UPDATE `job_titles` 
SET `default_role` = 'ROLE_EXECUTIVE' 
WHERE `title_code` IN ('CEO', 'DIRECTOR');

-- 8. Cập nhật role của người dùng thuộc Ban Giám Đốc thành ROLE_EXECUTIVE
UPDATE `users` u 
JOIN `job_titles` j ON u.`job_title_id` = j.`id` 
SET u.`role` = 'ROLE_EXECUTIVE' 
WHERE j.`title_code` IN ('CEO', 'DIRECTOR');
