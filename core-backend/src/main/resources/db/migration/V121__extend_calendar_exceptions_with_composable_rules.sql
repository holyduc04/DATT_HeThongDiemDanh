-- V121: Mở rộng bảng calendar_exceptions với quy tắc ngày & khung giờ hiệu lực có thể tổ hợp
-- Thiết kế không thêm enum mới; tái sử dụng FK (branch_id, department_id, shift_id), thời gian, số, boolean
-- và 3 mã ot_day_type có sẵn ('WORKDAY', 'REST_DAY', 'HOLIDAY'). Idempotent 100% trên MySQL 8.

DROP PROCEDURE IF EXISTS `sp_v121_extend_calendar_exceptions`;

DELIMITER //
CREATE PROCEDURE `sp_v121_extend_calendar_exceptions`()
BEGIN
    -- 1. Thêm các cột phạm vi áp dụng (scope)
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'branch_id'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `branch_id` BIGINT NULL AFTER `source_policy_id`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'department_id'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `department_id` BIGINT NULL AFTER `branch_id`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'shift_id'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `shift_id` BIGINT NULL AFTER `department_id`;
    END IF;

    -- 2. Thêm các cột quy tắc ngày & khung giờ hiệu lực
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'is_working_day'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `is_working_day` BOOLEAN NOT NULL DEFAULT FALSE AFTER `shift_id`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'override_start_time'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `override_start_time` TIME NULL AFTER `is_working_day`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'override_end_time'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `override_end_time` TIME NULL AFTER `override_start_time`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'counts_in_nominal_workdays'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `counts_in_nominal_workdays` BOOLEAN NOT NULL DEFAULT FALSE AFTER `override_end_time`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'excuse_pay_rate'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `excuse_pay_rate` DECIMAL(4, 2) NOT NULL DEFAULT 1.00 AFTER `counts_in_nominal_workdays`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'exempt_annual_leave'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `exempt_annual_leave` BOOLEAN NOT NULL DEFAULT FALSE AFTER `excuse_pay_rate`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'ot_day_type'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `ot_day_type` VARCHAR(20) NOT NULL DEFAULT 'WORKDAY' AFTER `exempt_annual_leave`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'waive_late'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `waive_late` BOOLEAN NOT NULL DEFAULT FALSE AFTER `ot_day_type`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'waive_early_leave'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `waive_early_leave` BOOLEAN NOT NULL DEFAULT FALSE AFTER `waive_late`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND COLUMN_NAME = 'allow_remote_without_gps'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD COLUMN `allow_remote_without_gps` BOOLEAN NOT NULL DEFAULT FALSE AFTER `waive_early_leave`;
    END IF;

    -- 3. Thêm index cho các cột scope
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND INDEX_NAME = 'idx_calendar_exceptions_branch'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD INDEX `idx_calendar_exceptions_branch` (`branch_id`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND INDEX_NAME = 'idx_calendar_exceptions_department'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD INDEX `idx_calendar_exceptions_department` (`department_id`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'calendar_exceptions' AND INDEX_NAME = 'idx_calendar_exceptions_shift'
    ) THEN
        ALTER TABLE `calendar_exceptions` ADD INDEX `idx_calendar_exceptions_shift` (`shift_id`);
    END IF;

    -- 4. Thêm FK constraints
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
        WHERE CONSTRAINT_SCHEMA = DATABASE()
          AND TABLE_NAME = 'calendar_exceptions'
          AND CONSTRAINT_NAME = 'fk_calendar_exceptions_branch'
          AND CONSTRAINT_TYPE = 'FOREIGN KEY'
    ) THEN
        ALTER TABLE `calendar_exceptions`
            ADD CONSTRAINT `fk_calendar_exceptions_branch`
            FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`)
            ON DELETE CASCADE;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
        WHERE CONSTRAINT_SCHEMA = DATABASE()
          AND TABLE_NAME = 'calendar_exceptions'
          AND CONSTRAINT_NAME = 'fk_calendar_exceptions_department'
          AND CONSTRAINT_TYPE = 'FOREIGN KEY'
    ) THEN
        ALTER TABLE `calendar_exceptions`
            ADD CONSTRAINT `fk_calendar_exceptions_department`
            FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`)
            ON DELETE CASCADE;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
        WHERE CONSTRAINT_SCHEMA = DATABASE()
          AND TABLE_NAME = 'calendar_exceptions'
          AND CONSTRAINT_NAME = 'fk_calendar_exceptions_shift'
          AND CONSTRAINT_TYPE = 'FOREIGN KEY'
    ) THEN
        ALTER TABLE `calendar_exceptions`
            ADD CONSTRAINT `fk_calendar_exceptions_shift`
            FOREIGN KEY (`shift_id`) REFERENCES `shifts` (`id`)
            ON DELETE CASCADE;
    END IF;

    -- 5. Thêm CHECK constraints
    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
        WHERE CONSTRAINT_SCHEMA = DATABASE()
          AND TABLE_NAME = 'calendar_exceptions'
          AND CONSTRAINT_NAME = 'chk_calendar_exceptions_excuse_pay_rate'
          AND CONSTRAINT_TYPE = 'CHECK'
    ) THEN
        ALTER TABLE `calendar_exceptions`
            ADD CONSTRAINT `chk_calendar_exceptions_excuse_pay_rate`
            CHECK (`excuse_pay_rate` >= 0.00 AND `excuse_pay_rate` <= 1.00);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
        WHERE CONSTRAINT_SCHEMA = DATABASE()
          AND TABLE_NAME = 'calendar_exceptions'
          AND CONSTRAINT_NAME = 'chk_calendar_exceptions_ot_day_type'
          AND CONSTRAINT_TYPE = 'CHECK'
    ) THEN
        ALTER TABLE `calendar_exceptions`
            ADD CONSTRAINT `chk_calendar_exceptions_ot_day_type`
            CHECK (`ot_day_type` IN ('WORKDAY', 'REST_DAY', 'HOLIDAY'));
    END IF;
END //
DELIMITER ;

CALL `sp_v121_extend_calendar_exceptions`();

DROP PROCEDURE IF EXISTS `sp_v121_extend_calendar_exceptions`;

-- 6. Backfill dữ liệu hiện có trong calendar_exceptions để tương thích ngược 100%
UPDATE `calendar_exceptions`
SET `is_working_day` = FALSE,
    `counts_in_nominal_workdays` = FALSE,
    `excuse_pay_rate` = 1.00,
    `exempt_annual_leave` = TRUE,
    `ot_day_type` = 'HOLIDAY'
WHERE `day_type` = 'PUBLIC_HOLIDAY';

UPDATE `calendar_exceptions`
SET `is_working_day` = FALSE,
    `counts_in_nominal_workdays` = FALSE,
    `excuse_pay_rate` = 1.00,
    `exempt_annual_leave` = TRUE,
    `ot_day_type` = 'REST_DAY'
WHERE `day_type` = 'COMPENSATORY_OFF';

UPDATE `calendar_exceptions`
SET `is_working_day` = TRUE,
    `counts_in_nominal_workdays` = TRUE,
    `excuse_pay_rate` = 1.00,
    `exempt_annual_leave` = FALSE,
    `ot_day_type` = 'WORKDAY'
WHERE `day_type` = 'COMPENSATORY_WORKDAY';
