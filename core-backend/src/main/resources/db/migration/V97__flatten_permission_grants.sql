-- Pha 3b (IL-121 / Cụm 1): Gộp authority_sources và authorization_scopes vào permission_grants (hoàn thiện lõi 6 bảng phân quyền).

DROP PROCEDURE IF EXISTS `sp_v97_flatten_permission_grants`;

DELIMITER //
CREATE PROCEDURE `sp_v97_flatten_permission_grants`()
BEGIN
    DROP TABLE IF EXISTS `permission_grants_v97`;

    CREATE TABLE `permission_grants_v97` (
        `id` BIGINT NOT NULL AUTO_INCREMENT,
        `user_id` BIGINT NOT NULL,
        `permission_id` BIGINT NOT NULL,
        `source_type` VARCHAR(24) NOT NULL DEFAULT 'ROLE',
        `source_ref` VARCHAR(64) NULL,
        `scope_type` VARCHAR(32) NOT NULL,
        `scope_key` VARCHAR(64) NOT NULL,
        `branch_id` BIGINT NULL,
        `department_id` BIGINT NULL,
        `status` VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
        `valid_from` DATETIME NOT NULL,
        `valid_to` DATETIME NULL,
        `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
        PRIMARY KEY (`id`),
        UNIQUE KEY `uq_perm_grant_user_perm_src_scope` (`user_id`, `permission_id`, `source_type`, `scope_key`),
        INDEX `idx_perm_grant_eval` (`user_id`, `status`),
        INDEX `idx_perm_grant_branch` (`branch_id`),
        INDEX `idx_perm_grant_dept` (`department_id`),
        CONSTRAINT `fk_pg_v97_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
        CONSTRAINT `fk_pg_v97_permission` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`) ON DELETE CASCADE,
        CONSTRAINT `fk_pg_v97_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE SET NULL,
        CONSTRAINT `fk_pg_v97_department` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`) ON DELETE SET NULL
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'permission_grants'
          AND COLUMN_NAME = 'subject_id'
    )
    AND EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'authority_sources'
    )
    AND EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'authorization_scopes'
    ) THEN
        INSERT IGNORE INTO `permission_grants_v97` (
            `user_id`,
            `permission_id`,
            `source_type`,
            `source_ref`,
            `scope_type`,
            `scope_key`,
            `branch_id`,
            `department_id`,
            `status`,
            `valid_from`,
            `valid_to`,
            `created_at`
        )
        SELECT
            pg.`subject_id`,
            pg.`permission_id`,
            CASE
                WHEN asrc.`source_type` = 'ROLE_APPOINTMENT' THEN 'ROLE'
                WHEN asrc.`source_type` LIKE 'DOMAIN%' THEN 'DOMAIN'
                ELSE 'DIRECT'
            END,
            asrc.`role_assignment_ref`,
            ascp.`scope_type`,
            ascp.`target_key`,
            ascp.`branch_id`,
            ascp.`department_id`,
            pg.`status`,
            COALESCE(pg.`valid_from`, asrc.`valid_from`, CURRENT_TIMESTAMP),
            pg.`valid_to`,
            COALESCE(pg.`created_at`, CURRENT_TIMESTAMP)
        FROM `permission_grants` pg
        JOIN `authority_sources` asrc ON asrc.`id` = pg.`source_id`
        JOIN `authorization_scopes` ascp ON ascp.`id` = pg.`scope_id`
        ORDER BY CASE WHEN pg.`status` = 'ACTIVE' THEN 0 ELSE 1 END, pg.`id` DESC;

        DROP TABLE IF EXISTS `permission_grants`;
        RENAME TABLE `permission_grants_v97` TO `permission_grants`;
    ELSEIF NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'permission_grants'
    ) THEN
        RENAME TABLE `permission_grants_v97` TO `permission_grants`;
    ELSE
        DROP TABLE IF EXISTS `permission_grants_v97`;
    END IF;
END //
DELIMITER ;

CALL `sp_v97_flatten_permission_grants`();

DROP PROCEDURE IF EXISTS `sp_v97_flatten_permission_grants`;

DROP TABLE IF EXISTS `authority_sources`;
DROP TABLE IF EXISTS `authorization_scopes`;
