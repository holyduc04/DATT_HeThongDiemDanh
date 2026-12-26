-- Toi uu truy van tang DB cho luong khoa bang cong, xem nhap va tinh luong ky
-- 1. Loai bo filesort cho truy van attendance_logs WHERE attendance_id IN (...) ORDER BY event_time ASC
CREATE INDEX idx_att_log_attendance_time
    ON attendance_logs (attendance_id, event_time);

-- 2. Tang toc loc ngay ngoai le dang hieu luc theo trang thai va khoang ngay
CREATE INDEX idx_calendar_exceptions_status_dates
    ON calendar_exceptions (status, start_date, end_date);

-- 3. Tang toc truy van lich phan ca theo phong ban va khoang ngay
CREATE INDEX idx_schedule_dept_date
    ON user_shift_schedules (department_id, schedule_date);

-- 4. Tang toc loc phien ban luong hop dong theo trang thai va ngay hieu luc
CREATE INDEX idx_contract_salary_status_date
    ON contract_salary_versions (status, effective_date, user_id);
