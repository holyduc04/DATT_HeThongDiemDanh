-- Pha 4b (IL-121 / Cụm 3 phần 2): Gộp timesheet_revisions và timesheet_adjustment_openings vào timesheet_periods.

DROP PROCEDURE IF EXISTS `sp_v101_merge_timesheet_revisions`;

DELIMITER //
CREATE PROCEDURE `sp_v101_merge_timesheet_revisions`()
BEGIN
    -- 1. Thêm các cột revision/reopen vào timesheet_periods nếu chưa có
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_periods' AND COLUMN_NAME = 'content_hash'
    ) THEN
        ALTER TABLE `timesheet_periods` ADD COLUMN `content_hash` VARCHAR(64) NULL AFTER `current_revision`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_periods' AND COLUMN_NAME = 'reopen_reason'
    ) THEN
        ALTER TABLE `timesheet_periods` ADD COLUMN `reopen_reason` VARCHAR(500) NULL AFTER `locked_by`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_periods' AND COLUMN_NAME = 'reopen_case_id'
    ) THEN
        ALTER TABLE `timesheet_periods` ADD COLUMN `reopen_case_id` BIGINT NULL AFTER `reopen_reason`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_periods' AND COLUMN_NAME = 'reopen_pre_intake_id'
    ) THEN
        ALTER TABLE `timesheet_periods` ADD COLUMN `reopen_pre_intake_id` BIGINT NULL AFTER `reopen_case_id`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_periods' AND COLUMN_NAME = 'reopen_paid_revision_id'
    ) THEN
        ALTER TABLE `timesheet_periods` ADD COLUMN `reopen_paid_revision_id` BIGINT NULL AFTER `reopen_pre_intake_id`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_periods' AND COLUMN_NAME = 'reopen_opened_by'
    ) THEN
        ALTER TABLE `timesheet_periods` ADD COLUMN `reopen_opened_by` BIGINT NULL AFTER `reopen_paid_revision_id`;
    END IF;

    -- 2. Backfill content_hash từ timesheet_revisions cho (period_id, current_revision)
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_revisions'
    ) THEN
        SET @sql_bf_rev = '
            UPDATE `timesheet_periods` p
            JOIN `timesheet_revisions` r
              ON r.`period_id` = p.`id` AND r.`revision_number` = p.`current_revision`
            SET p.`content_hash` = r.`content_hash`
            WHERE p.`content_hash` IS NULL AND r.`content_hash` IS NOT NULL';
        PREPARE stmt_bf_rev FROM @sql_bf_rev;
        EXECUTE stmt_bf_rev;
        DEALLOCATE PREPARE stmt_bf_rev;
    END IF;

    -- 3. Backfill thông tin mở kỳ điều chỉnh từ timesheet_adjustment_openings cho (period_id, current_revision)
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_adjustment_openings'
    ) THEN
        SET @sql_bf_open = '
            UPDATE `timesheet_periods` p
            JOIN `timesheet_adjustment_openings` o
              ON o.`period_id` = p.`id` AND o.`revision_number` = p.`current_revision`
            SET p.`reopen_reason` = o.`reason`,
                p.`reopen_case_id` = o.`case_id`,
                p.`reopen_pre_intake_id` = o.`pre_intake_id`,
                p.`reopen_paid_revision_id` = o.`original_paid_revision_id`,
                p.`reopen_opened_by` = o.`opened_by`';
        PREPARE stmt_bf_open FROM @sql_bf_open;
        EXECUTE stmt_bf_open;
        DEALLOCATE PREPARE stmt_bf_open;
    END IF;

    -- 4. Drop 2 bảng cũ theo đúng thứ tự khóa ngoại
    DROP TABLE IF EXISTS `timesheet_adjustment_openings`;
    DROP TABLE IF EXISTS `timesheet_revisions`;
END //
DELIMITER ;

CALL `sp_v101_merge_timesheet_revisions`();

DROP PROCEDURE IF EXISTS `sp_v101_merge_timesheet_revisions`;
