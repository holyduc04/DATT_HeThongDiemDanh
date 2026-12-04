-- Pha 5a (IL-121 / Cụm 4 phần 1): Tạo bảng employee_requests & hợp nhất shift_change_requests + attendance_corrections.

CREATE TABLE IF NOT EXISTS `employee_requests` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL,
    `request_type` VARCHAR(30) NOT NULL,
    `leave_type_id` BIGINT NULL,
    `attendance_id` BIGINT NULL,
    `start_date` DATE NOT NULL,
    `end_date` DATE NOT NULL,
    `reason` VARCHAR(500) NOT NULL,
    `attachment_path` VARCHAR(500) NULL,
    `is_post_payroll` TINYINT(1) NOT NULL DEFAULT 0,
    `payload_json` JSON NULL,
    `status` VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    INDEX `idx_emp_req_user_type_status` (`user_id`, `request_type`, `status`),
    INDEX `idx_emp_req_type_status_dates` (`request_type`, `status`, `start_date`, `end_date`),
    INDEX `idx_emp_req_attendance` (`attendance_id`, `request_type`, `status`),
    CONSTRAINT `fk_employee_requests_user_id`
        FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
    CONSTRAINT `fk_employee_requests_leave_type_id`
        FOREIGN KEY (`leave_type_id`) REFERENCES `leave_types` (`id`),
    CONSTRAINT `fk_employee_requests_attendance_id`
        FOREIGN KEY (`attendance_id`) REFERENCES `attendances` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

DROP PROCEDURE IF EXISTS `sp_v102_create_employee_requests`;

DELIMITER //
CREATE PROCEDURE `sp_v102_create_employee_requests`()
BEGIN
    DECLARE v_max_emp BIGINT DEFAULT 0;
    DECLARE v_max_shift BIGINT DEFAULT 0;
    DECLARE v_shift_offset BIGINT DEFAULT 0;
    DECLARE v_max_corr BIGINT DEFAULT 0;
    DECLARE v_corr_offset BIGINT DEFAULT 0;

    -- 1. Di chuyển dữ liệu từ shift_change_requests sang employee_requests
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shift_change_requests'
    ) THEN
        SELECT COALESCE(MAX(`id`), 0) INTO v_max_emp FROM `employee_requests`;
        SET @sql_max_shift = 'SELECT COALESCE(MAX(`id`), 0) INTO @v_tmp_max_shift FROM `shift_change_requests`';
        PREPARE stmt FROM @sql_max_shift;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
        SET v_max_shift = COALESCE(@v_tmp_max_shift, 0);

        SET v_shift_offset = IF(v_max_emp > 0, GREATEST(v_max_emp, v_max_shift), 0);

        SET @sql_insert_shift = CONCAT('
            INSERT INTO `employee_requests` (
                `id`, `user_id`, `request_type`, `leave_type_id`, `attendance_id`,
                `start_date`, `end_date`, `reason`, `attachment_path`, `is_post_payroll`,
                `payload_json`, `status`, `created_at`, `updated_at`
            )
            SELECT
                s.`id` + ', v_shift_offset, ',
                s.`user_id`,
                ''SHIFT_CHANGE'',
                NULL,
                NULL,
                s.`target_date`,
                s.`target_date`,
                LEFT(COALESCE(NULLIF(TRIM(s.`reason`), ''''), ''Đổi ca''), 500),
                NULL,
                0,
                JSON_OBJECT(
                    ''targetUserId'', s.`target_user_id`,
                    ''targetUserName'', peer.`full_name`,
                    ''currentShiftId'', s.`current_shift_id`,
                    ''currentShiftName'', cs.`shift_name`,
                    ''requestedShiftId'', s.`requested_shift_id`,
                    ''requestedShiftName'', rs.`shift_name`,
                    ''requestedShiftTime'', CASE
                        WHEN rs.`start_time` IS NOT NULL AND rs.`end_time` IS NOT NULL
                            THEN CONCAT(TIME_FORMAT(rs.`start_time`, ''%H:%i''), '' - '', TIME_FORMAT(rs.`end_time`, ''%H:%i''))
                        ELSE NULL
                    END,
                    ''targetScheduleId'', s.`target_schedule_id`,
                    ''peerAccepted'', IF(COALESCE(s.`peer_accepted`, 0) = 1, TRUE, FALSE),
                    ''peerAcceptedAt'', DATE_FORMAT(s.`peer_accepted_at`, ''%Y-%m-%d %H:%i:%s''),
                    ''approverId'', s.`approver_id`,
                    ''approverName'', appr.`full_name`,
                    ''rejectionReason'', s.`rejection_reason`
                ),
                COALESCE(NULLIF(TRIM(s.`status`), ''''), ''PENDING''),
                COALESCE(s.`created_at`, CURRENT_TIMESTAMP),
                COALESCE(s.`created_at`, CURRENT_TIMESTAMP)
            FROM `shift_change_requests` s
            LEFT JOIN `users` peer ON peer.`id` = s.`target_user_id`
            LEFT JOIN `users` appr ON appr.`id` = s.`approver_id`
            LEFT JOIN `shifts` cs ON cs.`id` = s.`current_shift_id`
            LEFT JOIN `shifts` rs ON rs.`id` = s.`requested_shift_id`
        ');
        PREPARE stmt FROM @sql_insert_shift;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;

        IF v_shift_offset > 0 THEN
            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'approval_decisions') THEN
                SET @sql_remap_shift_dec = CONCAT(
                    'UPDATE `approval_decisions` SET `request_id` = `request_id` + ', v_shift_offset,
                    ' WHERE `request_type` IN (''SHIFT_SWAP'', ''SHIFT_SWAP_PEER'', ''SHIFT_CHANGE'')'
                );
                PREPARE stmt FROM @sql_remap_shift_dec;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;

            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'chatbot_action_jobs') THEN
                SET @sql_remap_shift_job = CONCAT(
                    'UPDATE `chatbot_action_jobs` SET `result_id` = `result_id` + ', v_shift_offset,
                    ' WHERE `action_type` = ''CREATE_SHIFT_CHANGE_REQUEST'' AND `result_id` IS NOT NULL'
                );
                PREPARE stmt FROM @sql_remap_shift_job;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;
        END IF;

        DROP TABLE IF EXISTS `shift_change_requests`;
    END IF;

    -- 2. Di chuyển dữ liệu từ attendance_corrections sang employee_requests
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_corrections'
    ) THEN
        SELECT COALESCE(MAX(`id`), 0) INTO v_max_emp FROM `employee_requests`;
        SET @sql_max_corr = 'SELECT COALESCE(MAX(`id`), 0) INTO @v_tmp_max_corr FROM `attendance_corrections`';
        PREPARE stmt FROM @sql_max_corr;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
        SET v_max_corr = COALESCE(@v_tmp_max_corr, 0);

        SET v_corr_offset = IF(v_max_emp > 0, GREATEST(v_max_emp, v_max_corr), 0);

        SET @sql_insert_corr = CONCAT('
            INSERT INTO `employee_requests` (
                `id`, `user_id`, `request_type`, `leave_type_id`, `attendance_id`,
                `start_date`, `end_date`, `reason`, `attachment_path`, `is_post_payroll`,
                `payload_json`, `status`, `created_at`, `updated_at`
            )
            SELECT
                c.`id` + ', v_corr_offset, ',
                c.`user_id`,
                ''ATTENDANCE_CORRECTION'',
                NULL,
                c.`attendance_id`,
                COALESCE(c.`target_date`, a.`work_date`, CURRENT_DATE),
                COALESCE(c.`target_date`, a.`work_date`, CURRENT_DATE),
                LEFT(COALESCE(NULLIF(TRIM(c.`reason`), ''''), ''Giải trình chấm công''), 500),
                NULL,
                0,
                JSON_OBJECT(
                    ''requestedCheckInTime'', DATE_FORMAT(c.`requested_check_in_time`, ''%Y-%m-%d %H:%i:%s''),
                    ''requestedCheckOutTime'', DATE_FORMAT(c.`requested_check_out_time`, ''%Y-%m-%d %H:%i:%s''),
                    ''approverId'', c.`approver_id`,
                    ''approverName'', appr.`full_name`,
                    ''rejectionReason'', c.`rejection_reason`
                ),
                COALESCE(NULLIF(TRIM(c.`status`), ''''), ''PENDING''),
                COALESCE(c.`created_at`, CURRENT_TIMESTAMP),
                COALESCE(c.`created_at`, CURRENT_TIMESTAMP)
            FROM `attendance_corrections` c
            LEFT JOIN `attendances` a ON a.`id` = c.`attendance_id`
            LEFT JOIN `users` appr ON appr.`id` = c.`approver_id`
        ');
        PREPARE stmt FROM @sql_insert_corr;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;

        IF v_corr_offset > 0 THEN
            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'approval_decisions') THEN
                SET @sql_remap_corr_dec = CONCAT(
                    'UPDATE `approval_decisions` SET `request_id` = `request_id` + ', v_corr_offset,
                    ' WHERE `request_type` = ''ATTENDANCE_CORRECTION'''
                );
                PREPARE stmt FROM @sql_remap_corr_dec;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;

            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payroll_adjustment_cases') THEN
                SET @sql_remap_corr_case = CONCAT(
                    'UPDATE `payroll_adjustment_cases` SET `source_id` = `source_id` + ', v_corr_offset,
                    ' WHERE `source_kind` = ''ATTENDANCE_CORRECTION'''
                );
                PREPARE stmt FROM @sql_remap_corr_case;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;

            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timesheet_late_request_intakes') THEN
                SET @sql_remap_corr_intake = CONCAT(
                    'UPDATE `timesheet_late_request_intakes` SET `source_id` = `source_id` + ', v_corr_offset,
                    ' WHERE `source_kind` = ''ATTENDANCE_CORRECTION'' AND `source_id` IS NOT NULL'
                );
                PREPARE stmt FROM @sql_remap_corr_intake;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;

            IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'chatbot_action_jobs') THEN
                SET @sql_remap_corr_job = CONCAT(
                    'UPDATE `chatbot_action_jobs` SET `result_id` = `result_id` + ', v_corr_offset,
                    ' WHERE `action_type` = ''CREATE_ATTENDANCE_EXPLANATION'' AND `result_id` IS NOT NULL'
                );
                PREPARE stmt FROM @sql_remap_corr_job;
                EXECUTE stmt;
                DEALLOCATE PREPARE stmt;
            END IF;
        END IF;

        DROP TABLE IF EXISTS `attendance_corrections`;
    END IF;
END //
DELIMITER ;

CALL `sp_v102_create_employee_requests`();
DROP PROCEDURE IF EXISTS `sp_v102_create_employee_requests`;
