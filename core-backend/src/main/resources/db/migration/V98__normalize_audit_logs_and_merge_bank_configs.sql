-- Pha 2 (IL-121 / Cụm 7): Gộp bank_configs vào system_metadata và chuẩn hóa audit_logs khớp lược đồ 39 bảng.

DROP PROCEDURE IF EXISTS `sp_v98_cum7_normalize`;

DELIMITER //
CREATE PROCEDURE `sp_v98_cum7_normalize`()
BEGIN
    -- 1. Chuyển cấu hình bank_configs mặc định sang system_metadata dưới dạng JSON (nhóm BANK_PKI) và xóa bảng bank_configs
    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'bank_configs'
    ) THEN
        INSERT INTO `system_metadata` (
            `config_group`,
            `config_key`,
            `config_name`,
            `config_value`,
            `data_type`,
            `description`,
            `is_system`
        )
        SELECT
            'BANK_PKI',
            'bank.default.config',
            'Cấu hình ngân hàng & chữ ký số PKI mặc định',
            JSON_OBJECT(
                'bankProvider', `bank_provider`,
                'corporateAccountNo', `corporate_account_no`,
                'corporateAccountName', `corporate_account_name`,
                'clientId', `client_id`,
                'clientSecret', `client_secret`,
                'publicKey', `public_key`,
                'privateKey', `private_key`,
                'bankPublicKey', `bank_public_key`,
                'apiEndpoint', `api_endpoint`,
                'webhookSecret', `webhook_secret`
            ),
            'JSON',
            'Cấu hình kết nối ngân hàng và cặp khóa RSA PKI (dùng nội bộ bởi DigitalSignatureService)',
            TRUE
        FROM `bank_configs`
        ORDER BY `is_default` DESC, `id` ASC
        LIMIT 1
        ON DUPLICATE KEY UPDATE
            `config_value` = VALUES(`config_value`),
            `updated_at` = CURRENT_TIMESTAMP;

        DROP TABLE IF EXISTS `bank_configs`;
    END IF;

    -- 2. Làm sạch cột created_at thừa trên system_metadata
    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'system_metadata'
          AND COLUMN_NAME = 'created_at'
    ) THEN
        ALTER TABLE `system_metadata` DROP COLUMN `created_at`;
    END IF;

    -- 3. Chuẩn hóa bảng audit_logs
    ALTER TABLE `audit_logs` MODIFY COLUMN `entity_id` BIGINT NULL;

    IF NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND COLUMN_NAME = 'performed_by_user_id'
    ) THEN
        ALTER TABLE `audit_logs` ADD COLUMN `performed_by_user_id` BIGINT NULL AFTER `entity_id`;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND COLUMN_NAME = 'performed_by'
    )
    AND NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND COLUMN_NAME = 'performed_by_label'
    ) THEN
        ALTER TABLE `audit_logs` CHANGE COLUMN `performed_by` `performed_by_label` VARCHAR(255) NOT NULL;
    END IF;

    -- Backfill performed_by_user_id từ users.email qua dynamic SQL
    SET @sql_backfill = '
        UPDATE `audit_logs` a
        JOIN `users` u ON LOWER(TRIM(a.`performed_by_label`)) COLLATE utf8mb4_unicode_ci = LOWER(TRIM(u.`email`)) COLLATE utf8mb4_unicode_ci
        SET a.`performed_by_user_id` = u.`id`
        WHERE a.`performed_by_user_id` IS NULL';
    PREPARE stmt_backfill FROM @sql_backfill;
    EXECUTE stmt_backfill;
    DEALLOCATE PREPARE stmt_backfill;

    -- Chỉ mục và khóa ngoại cho performed_by_user_id / performed_by_label
    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND INDEX_NAME = 'idx_audit_performed_by'
    ) THEN
        ALTER TABLE `audit_logs` DROP INDEX `idx_audit_performed_by`;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND INDEX_NAME = 'idx_audit_performed_by_label'
    ) THEN
        SET @sql_idx_label = 'CREATE INDEX `idx_audit_performed_by_label` ON `audit_logs` (`performed_by_label`)';
        PREPARE stmt_idx_label FROM @sql_idx_label;
        EXECUTE stmt_idx_label;
        DEALLOCATE PREPARE stmt_idx_label;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND INDEX_NAME = 'idx_audit_performed_by_user_id'
    ) THEN
        SET @sql_idx_uid = 'CREATE INDEX `idx_audit_performed_by_user_id` ON `audit_logs` (`performed_by_user_id`)';
        PREPARE stmt_idx_uid FROM @sql_idx_uid;
        EXECUTE stmt_idx_uid;
        DEALLOCATE PREPARE stmt_idx_uid;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND CONSTRAINT_TYPE = 'FOREIGN KEY'
          AND CONSTRAINT_NAME = 'fk_audit_logs_performed_by_user_id'
    ) THEN
        SET @sql_fk = 'ALTER TABLE `audit_logs` ADD CONSTRAINT `fk_audit_logs_performed_by_user_id` FOREIGN KEY (`performed_by_user_id`) REFERENCES `users` (`id`) ON DELETE SET NULL';
        PREPARE stmt_fk FROM @sql_fk;
        EXECUTE stmt_fk;
        DEALLOCATE PREPARE stmt_fk;
    END IF;

    -- Gỡ các cột di sản không còn sử dụng trên audit_logs
    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND INDEX_NAME = 'idx_audit_branch'
    ) THEN
        ALTER TABLE `audit_logs` DROP INDEX `idx_audit_branch`;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND COLUMN_NAME = 'branch_id'
    ) THEN
        ALTER TABLE `audit_logs` DROP COLUMN `branch_id`;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND COLUMN_NAME = 'ip_address'
    ) THEN
        ALTER TABLE `audit_logs` DROP COLUMN `ip_address`;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND COLUMN_NAME = 'user_agent'
    ) THEN
        ALTER TABLE `audit_logs` DROP COLUMN `user_agent`;
    END IF;

    -- Chuẩn hóa old_values / new_values sang JSON hợp lệ trước khi ALTER COLUMN
    UPDATE `audit_logs`
    SET `old_values` = JSON_OBJECT('detail', `old_values`)
    WHERE `old_values` IS NOT NULL AND NOT JSON_VALID(`old_values`);

    UPDATE `audit_logs`
    SET `new_values` = JSON_OBJECT('detail', `new_values`)
    WHERE `new_values` IS NOT NULL AND NOT JSON_VALID(`new_values`);

    ALTER TABLE `audit_logs`
        MODIFY COLUMN `old_values` JSON NULL,
        MODIFY COLUMN `new_values` JSON NULL;

    -- Đổi tên cột timestamp -> created_at và cập nhật chỉ mục
    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND INDEX_NAME = 'idx_audit_timestamp'
    ) THEN
        ALTER TABLE `audit_logs` DROP INDEX `idx_audit_timestamp`;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND COLUMN_NAME = 'timestamp'
    )
    AND NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND COLUMN_NAME = 'created_at'
    ) THEN
        ALTER TABLE `audit_logs` CHANGE COLUMN `timestamp` `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'audit_logs'
          AND INDEX_NAME = 'idx_audit_created_at'
    ) THEN
        SET @sql_idx_created = 'CREATE INDEX `idx_audit_created_at` ON `audit_logs` (`created_at`)';
        PREPARE stmt_idx_created FROM @sql_idx_created;
        EXECUTE stmt_idx_created;
        DEALLOCATE PREPARE stmt_idx_created;
    END IF;
END //
DELIMITER ;

CALL `sp_v98_cum7_normalize`();

DROP PROCEDURE IF EXISTS `sp_v98_cum7_normalize`;
