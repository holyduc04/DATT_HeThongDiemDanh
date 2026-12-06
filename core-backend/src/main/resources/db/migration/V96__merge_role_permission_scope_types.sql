-- Pha 3a (IL-121 / Cụm 1): Gộp role_permission_scope_types vào role_permissions và gỡ bảng trùng.

DROP PROCEDURE IF EXISTS `sp_v96_merge_role_permissions`;

DELIMITER //
CREATE PROCEDURE `sp_v96_merge_role_permissions`()
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'role_permissions'
          AND COLUMN_NAME = 'scope_type'
    ) THEN
        ALTER TABLE `role_permissions`
            ADD COLUMN `scope_type` VARCHAR(32) NOT NULL DEFAULT 'SCOPE_SELF';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'role_permission_scope_types'
    ) THEN
        UPDATE `role_permissions` rp
        JOIN `role_permission_scope_types` rpst
          ON rp.`role_id` = rpst.`role_id`
         AND rp.`permission_id` = rpst.`permission_id`
        SET rp.`scope_type` = rpst.`scope_type`;

        INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`, `scope_type`)
        SELECT `role_id`, `permission_id`, `scope_type`
        FROM `role_permission_scope_types`;
    END IF;
END //
DELIMITER ;

CALL `sp_v96_merge_role_permissions`();

DROP PROCEDURE IF EXISTS `sp_v96_merge_role_permissions`;

DROP TABLE IF EXISTS `role_permission_scope_types`;
