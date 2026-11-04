-- IL-091: V46 introduced HR confirmation, but the restored native ENUM still
-- has six states. Append the missing label so their existing ordinals stay stable.
-- This migration changes no business row or historical Flyway migration.
SET @v81_payroll_old_type = 'enum(''DRAFT'',''CALCULATED'',''VERIFIED'',''APPROVED'',''PAID'',''INVALIDATED'')';
SET @v81_payroll_new_type = 'enum(''DRAFT'',''CALCULATED'',''VERIFIED'',''APPROVED'',''PAID'',''INVALIDATED'',''HR_CONFIRMED'')';

SET @v81_payroll_column_shape = (
    SELECT CASE
        WHEN COUNT(*) = 1
          AND MAX(IS_NULLABLE) = 'NO'
          AND MAX(COLUMN_DEFAULT) IS NULL
          AND MAX(CHARACTER_SET_NAME) = 'utf8mb4'
          AND MAX(COLLATION_NAME) = 'utf8mb4_unicode_ci'
          AND MAX(EXTRA) = ''
          AND MAX(COLUMN_COMMENT) = ''
          AND MAX(GENERATION_EXPRESSION) = ''
        THEN CASE
            WHEN BINARY MAX(COLUMN_TYPE) = BINARY @v81_payroll_old_type THEN 'APPEND'
            WHEN BINARY MAX(COLUMN_TYPE) = BINARY @v81_payroll_new_type THEN 'ALREADY_COMPATIBLE'
            ELSE 'UNREVIEWED_DRIFT'
        END
        ELSE 'UNREVIEWED_DRIFT'
    END
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'payroll_revisions'
      AND COLUMN_NAME = 'state'
);

-- No stored routine is created, including on failure. PREPARE does not support
-- SIGNAL in MySQL 8; an unbound identifier in a tableless SELECT is a guaranteed
-- error, with this diagnostic marker, before ALTER when the shape is unreviewed.
SET @v81_payroll_state_sql = CASE @v81_payroll_column_shape
    WHEN 'APPEND' THEN 'ALTER TABLE payroll_revisions MODIFY COLUMN state ENUM(''DRAFT'',''CALCULATED'',''VERIFIED'',''APPROVED'',''PAID'',''INVALIDATED'',''HR_CONFIRMED'') CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL'
    WHEN 'ALREADY_COMPATIBLE' THEN 'SELECT 1'
    ELSE 'SELECT V81_UNREVIEWED_PAYROLL_STATE_SCHEMA_REQUIRES_REVIEW'
END;
PREPARE v81_payroll_state_stmt FROM @v81_payroll_state_sql;
EXECUTE v81_payroll_state_stmt;
DEALLOCATE PREPARE v81_payroll_state_stmt;
