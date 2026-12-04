-- Pha 0 (IL-121): Dọn 8 bảng chết (0 callers thực tế) và 3 cột di sản 0 nơi đọc.

DROP TABLE IF EXISTS `business_trip_requests`;
DROP TABLE IF EXISTS `payroll_adjustments`;
DROP TABLE IF EXISTS `leave_policy_migration_audit`;
DROP TABLE IF EXISTS `tenant_bank_configs`;
DROP TABLE IF EXISTS `employee_bank_accounts`;
DROP TABLE IF EXISTS `permission_approval_requests`;
DROP TABLE IF EXISTS `chatbot_exemplars`;
DROP TABLE IF EXISTS `chatbot_response_patterns`;

DROP PROCEDURE IF EXISTS `sp_v93_drop_column_if_exists`;

DELIMITER //
CREATE PROCEDURE `sp_v93_drop_column_if_exists`(
    IN p_table VARCHAR(64),
    IN p_column VARCHAR(64)
)
BEGIN
    DECLARE v_fk_name VARCHAR(128);
    DECLARE v_idx_name VARCHAR(128);
    DECLARE v_done INT DEFAULT 0;

    DECLARE cur_fk CURSOR FOR
        SELECT DISTINCT kcu.CONSTRAINT_NAME
        FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu
        JOIN INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
          ON tc.CONSTRAINT_SCHEMA = kcu.CONSTRAINT_SCHEMA
         AND tc.TABLE_NAME = kcu.TABLE_NAME
         AND tc.CONSTRAINT_NAME = kcu.CONSTRAINT_NAME
        WHERE kcu.TABLE_SCHEMA = DATABASE()
          AND kcu.TABLE_NAME = p_table
          AND kcu.COLUMN_NAME = p_column
          AND tc.CONSTRAINT_TYPE = 'FOREIGN KEY';

    DECLARE cur_idx CURSOR FOR
        SELECT DISTINCT s.INDEX_NAME
        FROM INFORMATION_SCHEMA.STATISTICS s
        WHERE s.TABLE_SCHEMA = DATABASE()
          AND s.TABLE_NAME = p_table
          AND s.COLUMN_NAME = p_column
          AND s.INDEX_NAME <> 'PRIMARY';

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = 1;

    -- 1. Drop all foreign keys referencing the target column
    SET v_done = 0;
    OPEN cur_fk;
    fk_loop: LOOP
        FETCH cur_fk INTO v_fk_name;
        IF v_done = 1 THEN
            LEAVE fk_loop;
        END IF;
        SET @sql_stmt = CONCAT('ALTER TABLE `', p_table, '` DROP FOREIGN KEY `', v_fk_name, '`');
        PREPARE stmt FROM @sql_stmt;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END LOOP;
    CLOSE cur_fk;

    -- 2. Drop all non-primary indexes containing the target column
    SET v_done = 0;
    OPEN cur_idx;
    idx_loop: LOOP
        FETCH cur_idx INTO v_idx_name;
        IF v_done = 1 THEN
            LEAVE idx_loop;
        END IF;
        SET @sql_stmt = CONCAT('ALTER TABLE `', p_table, '` DROP INDEX `', v_idx_name, '`');
        PREPARE stmt FROM @sql_stmt;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END LOOP;
    CLOSE cur_idx;

    -- 3. Drop the column itself if it still exists
    IF EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = p_table
          AND COLUMN_NAME = p_column
    ) THEN
        SET @sql_stmt = CONCAT('ALTER TABLE `', p_table, '` DROP COLUMN `', p_column, '`');
        PREPARE stmt FROM @sql_stmt;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END //
DELIMITER ;

CALL `sp_v93_drop_column_if_exists`('approval_decisions', 'delegated_from_user_id');
CALL `sp_v93_drop_column_if_exists`('shifts', 'branch_id');
CALL `sp_v93_drop_column_if_exists`('user_shift_schedules', 'branch_id');

DROP PROCEDURE IF EXISTS `sp_v93_drop_column_if_exists`;
