-- Pha 5b (IL-121 / Cụm 4 phần 2): Gộp leave_requests và leave_approval_attendance_effects vào employee_requests.

DROP PROCEDURE IF EXISTS `sp_v103_merge_leave_requests`;

DELIMITER //
CREATE PROCEDURE `sp_v103_merge_leave_requests`()
BEGIN
    DECLARE v_done INT DEFAULT FALSE;
    DECLARE v_max_emp BIGINT DEFAULT 0;
    DECLARE v_max_leave BIGINT DEFAULT 0;
    DECLARE v_leave_offset BIGINT DEFAULT 0;
    DECLARE v_has_effects INT DEFAULT 0;
    DECLARE v_fk_name VARCHAR(255);
    DECLARE v_effects_expr TEXT;

    DECLARE cur_lrd_fk CURSOR FOR
        SELECT DISTINCT `CONSTRAINT_NAME`
        FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'leave_request_days'
          AND REFERENCED_TABLE_NAME = 'leave_requests';

    DECLARE cur_ot_fk CURSOR FOR
        SELECT DISTINCT `CONSTRAINT_NAME`
        FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'timesheet_overtime_segments'
          AND REFERENCED_TABLE_NAME = 'leave_requests';

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = TRUE;

    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'leave_requests'
    ) THEN
        SELECT COALESCE(MAX(`id`), 0) INTO v_max_emp FROM `employee_requests`;
        SET @sql_max_leave = 'SELECT COALESCE(MAX(`id`), 0) INTO @v_tmp_max_leave FROM `leave_requests`';
        PREPARE stmt FROM @sql_max_leave;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
        SET v_max_leave = COALESCE(@v_tmp_max_leave, 0);

        SET v_leave_offset = IF(v_max_emp > 0, GREATEST(v_max_emp, v_max_leave), 0);

        SELECT COUNT(*) INTO v_has_effects
        FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'leave_approval_attendance_effects';

        IF v_has_effects > 0 THEN
            SET v_effects_expr = '
                COALESCE(
                    (SELECT JSON_ARRAYAGG(
                        JSON_OBJECT(
                            ''attendanceId'', e.`attendance_id`,
                            ''createdForLeave'', IF(COALESCE(e.`created_for_leave`, 0) = 1, TRUE, FALSE),
                            ''previousStatus'', e.`previous_status`,
                            ''previousNote'', e.`previous_note`,
                            ''appliedNote'', e.`applied_note`
                        )
                    )
                    FROM `leave_approval_attendance_effects` e
                    WHERE e.`leave_request_id` = l.`id`),
                    JSON_ARRAY()
                )
            ';
        ELSE
            SET v_effects_expr = 'JSON_ARRAY()';
        END IF;

        SET @sql_insert_leave = CONCAT('
            INSERT INTO `employee_requests` (
                `id`, `user_id`, `request_type`, `leave_type_id`, `attendance_id`,
                `start_date`, `end_date`, `reason`, `attachment_path`, `is_post_payroll`,
                `payload_json`, `status`, `created_at`, `updated_at`
            )
            SELECT
                l.`id` + ', v_leave_offset, ',
                l.`user_id`,
                IF(UPPER(COALESCE(l.`request_kind`, ''LEAVE'')) = ''OVERTIME'', ''OVERTIME'', ''LEAVE''),
                NULL,
                NULL,
                l.`start_date`,
                l.`end_date`,
                LEFT(COALESCE(NULLIF(TRIM(l.`reason`), ''''),
                    IF(UPPER(COALESCE(l.`request_kind`, ''LEAVE'')) = ''OVERTIME'', ''Đăng ký tăng ca'', ''Xin nghỉ phép'')), 500),
                l.`attachment_path`,
                0,
                JSON_OBJECT(
                    ''type'', l.`type`,
                    ''payPolicy'', l.`pay_policy`,
                    ''acceptUnpaidExcess'', IF(COALESCE(l.`accept_unpaid_excess`, 0) = 1, TRUE, FALSE),
                    ''acceptUnpaidLeave'', IF(COALESCE(l.`accept_unpaid_leave`, 0) = 1, TRUE, FALSE),
                    ''approvalEffectsRecorded'', IF(COALESCE(l.`approval_effects_recorded`, 0) = 1, TRUE, FALSE),
                    ''rejectionReason'', l.`rejection_reason`,
                    ''otShiftId'', l.`ot_shift_id`,
                    ''otStartAt'', DATE_FORMAT(l.`ot_start_at`, ''%Y-%m-%d %H:%i:%s''),
                    ''otEndAt'', DATE_FORMAT(l.`ot_end_at`, ''%Y-%m-%d %H:%i:%s''),
                    ''attendanceEffects'', ', v_effects_expr, '
                ),
                COALESCE(NULLIF(TRIM(l.`status`), ''''), ''PENDING''),
                COALESCE(l.`created_at`, CURRENT_TIMESTAMP),
                COALESCE(l.`created_at`, CURRENT_TIMESTAMP)
            FROM `leave_requests` l
        ');
        PREPARE stmt FROM @sql_insert_leave;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;

        -- Drop leave_approval_attendance_effects sau khi đã nhúng dữ liệu vào payload_json
        DROP TABLE IF EXISTS `leave_approval_attendance_effects`;

        -- Nâng cấp leave_request_days -> request_id REFERENCES employee_requests(id)
        IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'leave_request_days') THEN
            SET v_done = FALSE;
            OPEN cur_lrd_fk;
            read_lrd_fk: LOOP
                FETCH cur_lrd_fk INTO v_fk_name;
                IF v_done THEN
                    LEAVE read_lrd_fk;
                END IF;
                SET @sql_drop_lrd_fk = CONCAT('ALTER TABLE `leave_request_days` DROP FOREIGN KEY `', v_fk_name, '`');
                PREPARE stmt FROM @sql_drop_lrd_fk;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END LOOP;
            CLOSE cur_lrd_fk;

            IF EXISTS (
                SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'leave_request_days' AND COLUMN_NAME = 'leave_request_id'
            ) AND NOT EXISTS (
                SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'leave_request_days' AND COLUMN_NAME = 'request_id'
            ) THEN
                ALTER TABLE `leave_request_days` CHANGE COLUMN `leave_request_id` `request_id` BIGINT NOT NULL;
            END IF;

            IF v_leave_offset > 0 THEN
                SET @sql_remap_lrd = CONCAT('UPDATE `leave_request_days` SET `request_id` = `request_id` + ', v_leave_offset);
                PREPARE stmt FROM @sql_remap_lrd;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;

            IF NOT EXISTS (
                SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'leave_request_days' AND CONSTRAINT_NAME = 'fk_leave_request_days_request_id'
            ) THEN
                ALTER TABLE `leave_request_days`
                    ADD CONSTRAINT `fk_leave_request_days_request_id`
                    FOREIGN KEY (`request_id`) REFERENCES `employee_requests` (`id`) ON DELETE CASCADE;
            END IF;
        END IF;

        -- Cập nhật FK timesheet_overtime_segments.leave_request_id -> employee_requests(id)
        IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_overtime_segments') THEN
            SET v_done = FALSE;
            OPEN cur_ot_fk;
            read_ot_fk: LOOP
                FETCH cur_ot_fk INTO v_fk_name;
                IF v_done THEN
                    LEAVE read_ot_fk;
                END IF;
                SET @sql_drop_ot_fk = CONCAT('ALTER TABLE `timesheet_overtime_segments` DROP FOREIGN KEY `', v_fk_name, '`');
                PREPARE stmt FROM @sql_drop_ot_fk;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END LOOP;
            CLOSE cur_ot_fk;

            IF v_leave_offset > 0 THEN
                SET @sql_remap_ot = CONCAT(
                    'UPDATE `timesheet_overtime_segments` SET `leave_request_id` = `leave_request_id` + ', v_leave_offset,
                    ' WHERE `leave_request_id` IS NOT NULL'
                );
                PREPARE stmt FROM @sql_remap_ot;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;

            IF NOT EXISTS (
                SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_overtime_segments' AND CONSTRAINT_NAME = 'fk_timesheet_ot_request'
            ) THEN
                ALTER TABLE `timesheet_overtime_segments`
                    ADD CONSTRAINT `fk_timesheet_ot_request`
                    FOREIGN KEY (`leave_request_id`) REFERENCES `employee_requests` (`id`);
            END IF;
        END IF;

        -- Remap các bảng tham chiếu mềm
        IF v_leave_offset > 0 THEN
            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'approval_decisions') THEN
                SET @sql_remap_dec = CONCAT(
                    'UPDATE `approval_decisions` SET `request_id` = `request_id` + ', v_leave_offset,
                    ' WHERE `request_type` IN (''LEAVE'', ''OVERTIME'')'
                );
                PREPARE stmt FROM @sql_remap_dec;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;

            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payroll_adjustment_cases') THEN
                SET @sql_remap_case = CONCAT(
                    'UPDATE `payroll_adjustment_cases` SET `source_id` = `source_id` + ', v_leave_offset,
                    ' WHERE `source_kind` = ''LEAVE'''
                );
                PREPARE stmt FROM @sql_remap_case;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;

            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_late_request_intakes') THEN
                SET @sql_remap_intake = CONCAT(
                    'UPDATE `timesheet_late_request_intakes` SET `source_id` = `source_id` + ', v_leave_offset,
                    ' WHERE `source_kind` = ''LEAVE'' AND `source_id` IS NOT NULL'
                );
                PREPARE stmt FROM @sql_remap_intake;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;

            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'chatbot_action_jobs') THEN
                SET @sql_remap_job = CONCAT(
                    'UPDATE `chatbot_action_jobs` SET `result_id` = `result_id` + ', v_leave_offset,
                    ' WHERE `action_type` = ''CREATE_LEAVE_REQUEST'' AND `result_id` IS NOT NULL'
                );
                PREPARE stmt FROM @sql_remap_job;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;
        END IF;

        DROP TABLE IF EXISTS `leave_requests`;
    END IF;
END //
DELIMITER ;

CALL `sp_v103_merge_leave_requests`();
DROP PROCEDURE IF EXISTS `sp_v103_merge_leave_requests`;
