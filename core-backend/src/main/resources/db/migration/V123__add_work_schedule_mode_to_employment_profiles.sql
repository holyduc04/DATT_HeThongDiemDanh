-- V123: Bổ sung chế độ lịch làm việc (work_schedule_mode) trên employment_profiles
-- Phân tách tường minh khối hành chính cố định (STANDARD_FIXED) vs khối ca xoay (ROTATING_ROSTER).
-- MySQL 8 idempotent.

DELIMITER $$

DROP PROCEDURE IF EXISTS migrate_v123_work_schedule_mode $$
CREATE PROCEDURE migrate_v123_work_schedule_mode()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'employment_profiles'
          AND COLUMN_NAME = 'work_schedule_mode'
    ) THEN
        ALTER TABLE employment_profiles
            ADD COLUMN work_schedule_mode VARCHAR(24) NOT NULL DEFAULT 'STANDARD_FIXED'
                COMMENT 'Chế độ lịch làm việc: STANDARD_FIXED (hành chính cố định) | ROTATING_ROSTER (ca xoay theo lịch phân công)';
    END IF;
END $$

CALL migrate_v123_work_schedule_mode() $$
DROP PROCEDURE IF EXISTS migrate_v123_work_schedule_mode $$

DELIMITER ;
