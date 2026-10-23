-- Preserve the department that owned each assignment when it was created.
-- Historical rows are backfilled from current membership; older membership history is unavailable.
ALTER TABLE user_shift_schedules ADD COLUMN department_id BIGINT NULL;

UPDATE user_shift_schedules s
JOIN users u ON u.id = s.user_id
SET s.department_id = u.department_id;

ALTER TABLE user_shift_schedules
    ADD CONSTRAINT fk_schedule_department FOREIGN KEY (department_id) REFERENCES departments(id) ON DELETE SET NULL;

CREATE INDEX idx_schedule_department_shift_date
    ON user_shift_schedules (department_id, shift_id, schedule_date);
