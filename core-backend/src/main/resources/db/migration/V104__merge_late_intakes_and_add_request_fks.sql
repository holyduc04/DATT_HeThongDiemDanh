-- Pha 5c (IL-121 / Cụm 4 hoàn tất & FK Cụm 6): Gộp timesheet_late_request_intakes vào employee_requests và nâng cấp khóa ngoại cứng.

DROP PROCEDURE IF EXISTS `sp_v104_finalize_employee_requests`;

DELIMITER //
CREATE PROCEDURE `sp_v104_finalize_employee_requests`()
BEGIN
    DECLARE v_max_emp BIGINT DEFAULT 0;
    DECLARE v_max_intake BIGINT DEFAULT 0;
    DECLARE v_intake_offset BIGINT DEFAULT 0;

    -- 1. Di chuyển timesheet_late_request_intakes -> employee_requests (request_type = 'LATE_INTAKE')
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_late_request_intakes'
    ) THEN
        SELECT COALESCE(MAX(`id`), 0) INTO v_max_emp FROM `employee_requests`;
        SET @sql_max_intake = 'SELECT COALESCE(MAX(`id`), 0) INTO @v_tmp_max_intake FROM `timesheet_late_request_intakes`';
        PREPARE stmt FROM @sql_max_intake;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
        SET v_max_intake = COALESCE(@v_tmp_max_intake, 0);

        SET v_intake_offset = IF(v_max_emp > 0, GREATEST(v_max_emp, v_max_intake), 0);

        SET @sql_insert_intake = CONCAT('
            INSERT INTO `employee_requests` (
                `id`, `user_id`, `request_type`, `leave_type_id`, `attendance_id`,
                `start_date`, `end_date`, `reason`, `attachment_path`, `is_post_payroll`,
                `payload_json`, `status`, `created_at`, `updated_at`
            )
            SELECT
                i.`id` + ', v_intake_offset, ',
                i.`user_id`,
                ''LATE_INTAKE'',
                NULL,
                i.`attendance_id`,
                i.`start_date`,
                i.`end_date`,
                LEFT(COALESCE(NULLIF(TRIM(i.`reason`), ''''), ''Hồ sơ nộp muộn sau chi lương''), 500),
                NULL,
                1,
                JSON_OBJECT(
                    ''attemptNo'', i.`attempt_no`,
                    ''periodId'', i.`period_id`,
                    ''sourceKind'', i.`source_kind`,
                    ''requestKind'', i.`request_kind`,
                    ''otShiftId'', i.`ot_shift_id`,
                    ''otStartAt'', DATE_FORMAT(i.`ot_start_at`, ''%Y-%m-%d %H:%i:%s''),
                    ''otEndAt'', DATE_FORMAT(i.`ot_end_at`, ''%Y-%m-%d %H:%i:%s''),
                    ''intakeStatus'', i.`status`,
                    ''submittedBy'', i.`submitted_by`,
                    ''authorizedBy'', i.`authorized_by`,
                    ''authorizedAt'', DATE_FORMAT(i.`authorized_at`, ''%Y-%m-%d %H:%i:%s''),
                    ''expiresAt'', DATE_FORMAT(i.`expires_at`, ''%Y-%m-%d %H:%i:%s''),
                    ''openedRevision'', i.`opened_revision`,
                    ''openedAt'', DATE_FORMAT(i.`opened_at`, ''%Y-%m-%d %H:%i:%s''),
                    ''sourceId'', i.`source_id`,
                    ''adjustmentCaseId'', i.`adjustment_case_id`
                ),
                CASE i.`status`
                    WHEN ''SUBMITTED'' THEN ''APPROVED''
                    WHEN ''REJECTED'' THEN ''REJECTED''
                    WHEN ''EXPIRED'' THEN ''CANCELLED''
                    ELSE ''PENDING''
                END,
                COALESCE(i.`created_at`, CURRENT_TIMESTAMP),
                COALESCE(i.`updated_at`, i.`created_at`, CURRENT_TIMESTAMP)
            FROM `timesheet_late_request_intakes` i
        ');
        PREPARE stmt FROM @sql_insert_intake;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;

        IF v_intake_offset > 0 AND EXISTS (
            SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_periods' AND COLUMN_NAME = 'reopen_pre_intake_id'
        ) THEN
            SET @sql_remap_tp = CONCAT(
                'UPDATE `timesheet_periods` SET `reopen_pre_intake_id` = `reopen_pre_intake_id` + ', v_intake_offset,
                ' WHERE `reopen_pre_intake_id` IS NOT NULL'
            );
            PREPARE stmt FROM @sql_remap_tp;
            EXECUTE stmt;
            DEALLOCATE PREPARE stmt;
        END IF;

        DROP TABLE IF EXISTS `timesheet_late_request_intakes`;
    END IF;

    -- 2. Gắn FK timesheet_periods.reopen_pre_intake_id -> employee_requests(id)
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_periods' AND COLUMN_NAME = 'reopen_pre_intake_id'
    ) THEN
        UPDATE `timesheet_periods` tp
        SET tp.`reopen_pre_intake_id` = NULL
        WHERE tp.`reopen_pre_intake_id` IS NOT NULL
          AND NOT EXISTS (
              SELECT 1 FROM `employee_requests` r WHERE r.`id` = tp.`reopen_pre_intake_id`
          );

        IF NOT EXISTS (
            SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'timesheet_periods'
              AND CONSTRAINT_NAME = 'fk_timesheet_periods_reopen_pre_intake'
        ) THEN
            ALTER TABLE `timesheet_periods`
                ADD CONSTRAINT `fk_timesheet_periods_reopen_pre_intake`
                FOREIGN KEY (`reopen_pre_intake_id`) REFERENCES `employee_requests` (`id`) ON DELETE SET NULL;
        END IF;
    END IF;

    -- 3. Nâng cấp FK cứng trên approval_decisions -> employee_requests(id) & users(id)
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'approval_decisions'
    ) THEN
        DELETE ad FROM `approval_decisions` ad
        WHERE NOT EXISTS (
            SELECT 1 FROM `employee_requests` r WHERE r.`id` = ad.`request_id`
        );

        DELETE ad FROM `approval_decisions` ad
        WHERE NOT EXISTS (
            SELECT 1 FROM `users` u WHERE u.`id` = ad.`approver_id`
        );

        IF NOT EXISTS (
            SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'approval_decisions'
              AND CONSTRAINT_NAME = 'fk_approval_decisions_request_id'
        ) THEN
            ALTER TABLE `approval_decisions`
                ADD CONSTRAINT `fk_approval_decisions_request_id`
                FOREIGN KEY (`request_id`) REFERENCES `employee_requests` (`id`);
        END IF;

        IF NOT EXISTS (
            SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'approval_decisions'
              AND CONSTRAINT_NAME = 'fk_approval_decisions_approver_id'
        ) THEN
            ALTER TABLE `approval_decisions`
                ADD CONSTRAINT `fk_approval_decisions_approver_id`
                FOREIGN KEY (`approver_id`) REFERENCES `users` (`id`);
        END IF;
    END IF;

    -- 4. Đổi result_id -> result_request_id và gắn FK cứng trên chatbot_action_jobs (Cụm 6)
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'chatbot_action_jobs'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'chatbot_action_jobs' AND COLUMN_NAME = 'result_id'
        ) AND NOT EXISTS (
            SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'chatbot_action_jobs' AND COLUMN_NAME = 'result_request_id'
        ) THEN
            ALTER TABLE `chatbot_action_jobs`
                CHANGE COLUMN `result_id` `result_request_id` BIGINT NULL;
        END IF;

        SET @sql_clean_job_req = '
            UPDATE `chatbot_action_jobs` j
            SET j.`result_request_id` = NULL
            WHERE j.`result_request_id` IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM `employee_requests` r WHERE r.`id` = j.`result_request_id`)
        ';
        PREPARE stmt FROM @sql_clean_job_req;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;

        SET @sql_clean_job_user = '
            DELETE j FROM `chatbot_action_jobs` j
            WHERE NOT EXISTS (SELECT 1 FROM `users` u WHERE u.`id` = j.`user_id`)
        ';
        PREPARE stmt FROM @sql_clean_job_user;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;

        IF NOT EXISTS (
            SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'chatbot_action_jobs'
              AND CONSTRAINT_NAME = 'fk_chatbot_action_jobs_result_request_id'
        ) THEN
            ALTER TABLE `chatbot_action_jobs`
                ADD CONSTRAINT `fk_chatbot_action_jobs_result_request_id`
                FOREIGN KEY (`result_request_id`) REFERENCES `employee_requests` (`id`) ON DELETE SET NULL;
        END IF;

        IF NOT EXISTS (
            SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'chatbot_action_jobs'
              AND CONSTRAINT_NAME = 'fk_chatbot_action_jobs_user_id'
        ) THEN
            ALTER TABLE `chatbot_action_jobs`
                ADD CONSTRAINT `fk_chatbot_action_jobs_user_id`
                FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);
        END IF;
    END IF;
END //
DELIMITER ;

CALL `sp_v104_finalize_employee_requests`();
DROP PROCEDURE IF EXISTS `sp_v104_finalize_employee_requests`;
