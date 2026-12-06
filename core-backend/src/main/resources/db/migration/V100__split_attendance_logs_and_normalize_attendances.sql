-- Pha 4a (IL-121 / Cụm 3): Tách bảng attendance_logs (10 cột chuẩn 3NF) khỏi attendances và chuẩn hóa các cột của attendances.

DROP PROCEDURE IF EXISTS `sp_v100_split_attendance_logs`;

DELIMITER //
CREATE PROCEDURE `sp_v100_split_attendance_logs`()
BEGIN
    DECLARE v_done INT DEFAULT FALSE;
    DECLARE v_name VARCHAR(255);

    DECLARE cur_branch_fk CURSOR FOR
        SELECT DISTINCT `CONSTRAINT_NAME`
        FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'attendances'
          AND COLUMN_NAME = 'branch_id'
          AND REFERENCED_TABLE_NAME IS NOT NULL;

    DECLARE cur_branch_idx CURSOR FOR
        SELECT DISTINCT `INDEX_NAME`
        FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'attendances'
          AND COLUMN_NAME = 'branch_id'
          AND INDEX_NAME <> 'PRIMARY';

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = TRUE;

    -- 1. Tạo bảng attendance_logs (10 cột chuẩn 3NF)
    CREATE TABLE IF NOT EXISTS `attendance_logs` (
        `id` BIGINT NOT NULL AUTO_INCREMENT,
        `attendance_id` BIGINT NOT NULL,
        `event_type` VARCHAR(20) NOT NULL,
        `event_time` DATETIME NOT NULL,
        `verify_method` VARCHAR(20) NOT NULL DEFAULT 'FACE_GPS',
        `branch_id` BIGINT NULL,
        `latitude` DOUBLE NULL,
        `longitude` DOUBLE NULL,
        `ip_address` VARCHAR(45) NULL,
        `snapshot_path` VARCHAR(500) NULL,
        PRIMARY KEY (`id`),
        INDEX `idx_att_log_attendance_event` (`attendance_id`, `event_type`, `event_time`),
        INDEX `idx_att_log_branch` (`branch_id`),
        CONSTRAINT `fk_attendance_logs_attendance_id` FOREIGN KEY (`attendance_id`) REFERENCES `attendances` (`id`) ON DELETE CASCADE,
        CONSTRAINT `fk_attendance_logs_branch_id` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE SET NULL
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

    -- 2. Backfill dữ liệu CHECK_IN / CHECK_OUT sang attendance_logs nếu các cột cũ vẫn còn trên attendances
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'actual_latitude'
    ) THEN
        SET @sql_backfill_in = '
            INSERT INTO `attendance_logs` (
                `attendance_id`, `event_type`, `event_time`, `verify_method`,
                `branch_id`, `latitude`, `longitude`, `ip_address`, `snapshot_path`
            )
            SELECT
                a.`id`,
                ''CHECK_IN'',
                a.`check_in_time`,
                CASE
                    WHEN a.`status` IN (''REMOTE'', ''PENDING_REMOTE'', ''CHỜ DUYỆT TỪ XA'')
                         OR UPPER(COALESCE(a.`verification_mode`, '''')) = ''REMOTE'' THEN ''REMOTE''
                    WHEN UPPER(COALESCE(a.`verification_mode`, '''')) = ''IP_ONLY'' THEN ''FACE_IP''
                    WHEN UPPER(COALESCE(a.`verification_mode`, '''')) = ''MANUAL'' THEN ''MANUAL''
                    ELSE ''FACE_GPS''
                END,
                a.`branch_id`,
                a.`actual_latitude`,
                a.`actual_longitude`,
                a.`actual_ip`,
                a.`snapshot_path`
            FROM `attendances` a
            WHERE a.`check_in_time` IS NOT NULL
              AND NOT EXISTS (
                  SELECT 1 FROM `attendance_logs` l
                  WHERE l.`attendance_id` = a.`id` AND l.`event_type` = ''CHECK_IN''
              )';
        PREPARE stmt_in FROM @sql_backfill_in;
        EXECUTE stmt_in;
        DEALLOCATE PREPARE stmt_in;

        SET @sql_backfill_out = '
            INSERT INTO `attendance_logs` (
                `attendance_id`, `event_type`, `event_time`, `verify_method`,
                `branch_id`, `latitude`, `longitude`, `ip_address`, `snapshot_path`
            )
            SELECT
                a.`id`,
                ''CHECK_OUT'',
                a.`check_out_time`,
                CASE
                    WHEN a.`status` IN (''REMOTE'', ''PENDING_REMOTE'', ''CHỜ DUYỆT TỪ XA'')
                         OR UPPER(COALESCE(a.`verification_mode`, '''')) = ''REMOTE'' THEN ''REMOTE''
                    WHEN UPPER(COALESCE(a.`verification_mode`, '''')) = ''IP_ONLY'' THEN ''FACE_IP''
                    WHEN UPPER(COALESCE(a.`verification_mode`, '''')) = ''MANUAL'' THEN ''MANUAL''
                    ELSE ''FACE_GPS''
                END,
                a.`branch_id`,
                a.`check_out_latitude`,
                a.`check_out_longitude`,
                a.`check_out_ip`,
                a.`snapshot_out_path`
            FROM `attendances` a
            WHERE a.`check_out_time` IS NOT NULL
              AND NOT EXISTS (
                  SELECT 1 FROM `attendance_logs` l
                  WHERE l.`attendance_id` = a.`id` AND l.`event_type` = ''CHECK_OUT''
              )';
        PREPARE stmt_out FROM @sql_backfill_out;
        EXECUTE stmt_out;
        DEALLOCATE PREPARE stmt_out;
    END IF;

    -- 3. Gỡ FK & index của attendances.branch_id
    SET v_done = FALSE;
    OPEN cur_branch_fk;
    fk_loop: LOOP
        FETCH cur_branch_fk INTO v_name;
        IF v_done THEN
            LEAVE fk_loop;
        END IF;
        SET @sql_drop_fk = CONCAT('ALTER TABLE `attendances` DROP FOREIGN KEY `', v_name, '`');
        PREPARE stmt_fk FROM @sql_drop_fk;
        EXECUTE stmt_fk;
        DEALLOCATE PREPARE stmt_fk;
    END LOOP;
    CLOSE cur_branch_fk;

    SET v_done = FALSE;
    OPEN cur_branch_idx;
    idx_loop: LOOP
        FETCH cur_branch_idx INTO v_name;
        IF v_done THEN
            LEAVE idx_loop;
        END IF;
        SET @sql_drop_idx = CONCAT('ALTER TABLE `attendances` DROP INDEX `', v_name, '`');
        PREPARE stmt_idx FROM @sql_drop_idx;
        EXECUTE stmt_idx;
        DEALLOCATE PREPARE stmt_idx;
    END LOOP;
    CLOSE cur_branch_idx;

    -- 4. Chuẩn hóa tên & kiểu cột cốt lõi trên attendances
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'date'
    ) AND NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'work_date'
    ) THEN
        ALTER TABLE `attendances` CHANGE COLUMN `date` `work_date` DATE NOT NULL;
    END IF;

    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'total_hours'
    ) AND NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'worked_minutes'
    ) THEN
        ALTER TABLE `attendances` CHANGE COLUMN `total_hours` `worked_minutes` INT NULL;
    END IF;

    SET @sql_fix_ot = 'UPDATE `attendances` SET `overtime_minutes` = 0 WHERE `overtime_minutes` IS NULL';
    PREPARE stmt_ot FROM @sql_fix_ot;
    EXECUTE stmt_ot;
    DEALLOCATE PREPARE stmt_ot;
    ALTER TABLE `attendances` MODIFY COLUMN `overtime_minutes` INT NOT NULL DEFAULT 0;

    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'night_hours'
    ) AND NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'night_minutes'
    ) THEN
        SET @sql_fix_night = 'UPDATE `attendances` SET `night_hours` = 0 WHERE `night_hours` IS NULL';
        PREPARE stmt_night FROM @sql_fix_night;
        EXECUTE stmt_night;
        DEALLOCATE PREPARE stmt_night;

        ALTER TABLE `attendances` CHANGE COLUMN `night_hours` `night_minutes` INT NOT NULL DEFAULT 0;
    END IF;

    -- 5. Xóa 17 cột thừa trên attendances
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'branch_id') THEN
        ALTER TABLE `attendances` DROP COLUMN `branch_id`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'break_duration_minutes') THEN
        ALTER TABLE `attendances` DROP COLUMN `break_duration_minutes`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'is_overnight') THEN
        ALTER TABLE `attendances` DROP COLUMN `is_overnight`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'is_cross_branch') THEN
        ALTER TABLE `attendances` DROP COLUMN `is_cross_branch`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'verification_mode') THEN
        ALTER TABLE `attendances` DROP COLUMN `verification_mode`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'actual_latitude') THEN
        ALTER TABLE `attendances` DROP COLUMN `actual_latitude`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'actual_longitude') THEN
        ALTER TABLE `attendances` DROP COLUMN `actual_longitude`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'actual_accuracy') THEN
        ALTER TABLE `attendances` DROP COLUMN `actual_accuracy`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'actual_distance_meters') THEN
        ALTER TABLE `attendances` DROP COLUMN `actual_distance_meters`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'actual_ip') THEN
        ALTER TABLE `attendances` DROP COLUMN `actual_ip`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'check_out_latitude') THEN
        ALTER TABLE `attendances` DROP COLUMN `check_out_latitude`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'check_out_longitude') THEN
        ALTER TABLE `attendances` DROP COLUMN `check_out_longitude`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'check_out_accuracy') THEN
        ALTER TABLE `attendances` DROP COLUMN `check_out_accuracy`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'check_out_distance_meters') THEN
        ALTER TABLE `attendances` DROP COLUMN `check_out_distance_meters`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'check_out_ip') THEN
        ALTER TABLE `attendances` DROP COLUMN `check_out_ip`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'snapshot_path') THEN
        ALTER TABLE `attendances` DROP COLUMN `snapshot_path`;
    END IF;
    IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'snapshot_out_path') THEN
        ALTER TABLE `attendances` DROP COLUMN `snapshot_out_path`;
    END IF;
END //
DELIMITER ;

CALL `sp_v100_split_attendance_logs`();

DROP PROCEDURE IF EXISTS `sp_v100_split_attendance_logs`;
