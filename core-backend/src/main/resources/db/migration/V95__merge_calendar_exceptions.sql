-- Pha 1 (IL-121 / Cụm 2): Hợp nhất public_holidays và working_day_overrides thành calendar_exceptions.

CREATE TABLE IF NOT EXISTS `calendar_exceptions` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `title` VARCHAR(255) NOT NULL,
    `day_type` ENUM('PUBLIC_HOLIDAY', 'COMPENSATORY_OFF', 'COMPENSATORY_WORKDAY') NOT NULL,
    `start_date` DATE NOT NULL,
    `end_date` DATE NOT NULL,
    `total_days` INT NOT NULL DEFAULT 1,
    `pay_multiplier` DECIMAL(5, 2) NOT NULL DEFAULT 3.00,
    `is_recurring_yearly` TINYINT(1) NOT NULL DEFAULT 0,
    `description` VARCHAR(500) NULL,
    `source_policy_id` BIGINT NULL,
    `status` VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    INDEX `idx_calendar_exceptions_type_dates` (`day_type`, `start_date`, `end_date`),
    INDEX `idx_calendar_exceptions_source_policy` (`source_policy_id`),
    CONSTRAINT `fk_calendar_exceptions_source_policy`
        FOREIGN KEY (`source_policy_id`) REFERENCES `policies` (`id`)
        ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

DROP PROCEDURE IF EXISTS `sp_v95_migrate_calendar_exceptions`;

DELIMITER //
CREATE PROCEDURE `sp_v95_migrate_calendar_exceptions`()
BEGIN
    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'public_holidays'
    ) THEN
        INSERT INTO `calendar_exceptions` (
            `title`,
            `day_type`,
            `start_date`,
            `end_date`,
            `total_days`,
            `pay_multiplier`,
            `is_recurring_yearly`,
            `description`,
            `source_policy_id`,
            `status`,
            `created_at`,
            `updated_at`
        )
        SELECT
            `holiday_name`,
            'PUBLIC_HOLIDAY',
            `start_date`,
            `end_date`,
            COALESCE(`total_days`, 1),
            COALESCE(`pay_multiplier`, 3.00),
            COALESCE(`is_recurring_yearly`, 0),
            `description`,
            `source_policy_id`,
            COALESCE(NULLIF(TRIM(`status`), ''), 'ACTIVE'),
            COALESCE(`created_at`, CURRENT_TIMESTAMP),
            COALESCE(`updated_at`, CURRENT_TIMESTAMP)
        FROM `public_holidays`;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'working_day_overrides'
    ) THEN
        INSERT INTO `calendar_exceptions` (
            `title`,
            `day_type`,
            `start_date`,
            `end_date`,
            `total_days`,
            `pay_multiplier`,
            `is_recurring_yearly`,
            `description`,
            `source_policy_id`,
            `status`,
            `created_at`,
            `updated_at`
        )
        SELECT
            COALESCE(
                NULLIF(TRIM(`reason`), ''),
                CASE WHEN `is_working_day` = 1 THEN 'Lịch làm bù / làm việc Thứ 7' ELSE 'Ngày nghỉ hoán đổi' END
            ),
            CASE WHEN `is_working_day` = 1 THEN 'COMPENSATORY_WORKDAY' ELSE 'COMPENSATORY_OFF' END,
            `work_date`,
            `work_date`,
            1,
            CASE WHEN `is_working_day` = 1 THEN 1.00 ELSE 0.00 END,
            0,
            `reason`,
            `source_policy_id`,
            'ACTIVE',
            COALESCE(`created_at`, CURRENT_TIMESTAMP),
            COALESCE(`updated_at`, CURRENT_TIMESTAMP)
        FROM `working_day_overrides`;
    END IF;
END //
DELIMITER ;

CALL `sp_v95_migrate_calendar_exceptions`();

DROP PROCEDURE IF EXISTS `sp_v95_migrate_calendar_exceptions`;

DROP TABLE IF EXISTS `working_day_overrides`;
DROP TABLE IF EXISTS `public_holidays`;
