-- ============================================================================
-- V5: ĐẢM BẢO CỘT DEFAULT_ROLE TỒN TẠI VÀ ĐỒNG BỘ DỮ LIỆU BẢNG JOB_TITLES
-- ============================================================================

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS upgrade_v5_schema;

DELIMITER //
CREATE PROCEDURE upgrade_v5_schema()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS 
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'job_titles' AND COLUMN_NAME = 'default_role'
    ) THEN
        ALTER TABLE `job_titles` ADD COLUMN `default_role` VARCHAR(50) NOT NULL DEFAULT 'ROLE_EMPLOYEE' AFTER `level`;
    END IF;
END //
DELIMITER ;

CALL upgrade_v5_schema();
DROP PROCEDURE IF EXISTS upgrade_v5_schema;

-- Cập nhật vai trò mặc định cho các chức danh cấp bậc doanh nghiệp
UPDATE `job_titles` SET `default_role` = 'ROLE_ADMIN' WHERE `title_code` IN ('CEO', 'DIRECTOR');
UPDATE `job_titles` SET `default_role` = 'ROLE_MANAGER' WHERE `title_code` IN ('DEPT_HEAD', 'BRANCH_MGR', 'TECH_LEAD');
UPDATE `job_titles` SET `default_role` = 'ROLE_EMPLOYEE' WHERE `default_role` IS NULL OR `default_role` = '';
