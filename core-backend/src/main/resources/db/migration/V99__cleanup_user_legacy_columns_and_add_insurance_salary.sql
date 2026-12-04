-- Pha 3c (IL-121 / Cụm 1 & Cụm 2): Bổ sung contract_salary_versions.insurance_salary và gỡ 5 cột di sản khỏi users.

DROP PROCEDURE IF EXISTS `sp_v99_cleanup_user_legacy_columns`;

DELIMITER //
CREATE PROCEDURE `sp_v99_cleanup_user_legacy_columns`()
BEGIN
    DECLARE v_done INT DEFAULT FALSE;
    DECLARE v_name VARCHAR(255);

    DECLARE cur_fk CURSOR FOR
        SELECT DISTINCT `CONSTRAINT_NAME`
        FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'users'
          AND COLUMN_NAME = 'shift_id'
          AND REFERENCED_TABLE_NAME IS NOT NULL;

    DECLARE cur_idx CURSOR FOR
        SELECT DISTINCT `INDEX_NAME`
        FROM INFORMATION_SCHEMA.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'users'
          AND COLUMN_NAME = 'shift_id'
          AND INDEX_NAME <> 'PRIMARY';

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = TRUE;

    -- 1. Thêm cột insurance_salary vào contract_salary_versions
    IF NOT EXISTS (
        SELECT 1
        FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'contract_salary_versions'
          AND COLUMN_NAME = 'insurance_salary'
    ) THEN
        ALTER TABLE `contract_salary_versions`
            ADD COLUMN `insurance_salary` DECIMAL(15,2) NULL AFTER `base_salary`;
    END IF;

    -- 2. Gỡ mọi FK trỏ vào users.shift_id
    SET v_done = FALSE;
    OPEN cur_fk;
    fk_loop: LOOP
        FETCH cur_fk INTO v_name;
        IF v_done THEN
            LEAVE fk_loop;
        END IF;
        SET @sql_drop_fk = CONCAT('ALTER TABLE `users` DROP FOREIGN KEY `', v_name, '`');
        PREPARE stmt_fk FROM @sql_drop_fk;
        EXECUTE stmt_fk;
        DEALLOCATE PREPARE stmt_fk;
    END LOOP;
    CLOSE cur_fk;

    -- 3. Gỡ mọi index trên users.shift_id
    SET v_done = FALSE;
    OPEN cur_idx;
    idx_loop: LOOP
        FETCH cur_idx INTO v_name;
        IF v_done THEN
            LEAVE idx_loop;
        END IF;
        SET @sql_drop_idx = CONCAT('ALTER TABLE `users` DROP INDEX `', v_name, '`');
        PREPARE stmt_idx FROM @sql_drop_idx;
        EXECUTE stmt_idx;
        DEALLOCATE PREPARE stmt_idx;
    END LOOP;
    CLOSE cur_idx;

    -- 4. Gỡ 5 cột di sản khỏi users
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'shift_id'
    ) THEN
        ALTER TABLE `users` DROP COLUMN `shift_id`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'base_salary'
    ) THEN
        ALTER TABLE `users` DROP COLUMN `base_salary`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'insurance_salary'
    ) THEN
        ALTER TABLE `users` DROP COLUMN `insurance_salary`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'responsibility_allowance'
    ) THEN
        ALTER TABLE `users` DROP COLUMN `responsibility_allowance`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'other_allowance'
    ) THEN
        ALTER TABLE `users` DROP COLUMN `other_allowance`;
    END IF;
END //
DELIMITER ;

CALL `sp_v99_cleanup_user_legacy_columns`();

DROP PROCEDURE IF EXISTS `sp_v99_cleanup_user_legacy_columns`;
