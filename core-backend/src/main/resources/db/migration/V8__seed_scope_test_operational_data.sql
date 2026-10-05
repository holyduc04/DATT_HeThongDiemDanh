-- V8: Dữ liệu nghiệp vụ mẫu để kiểm thử cách ly dữ liệu theo scope.

INSERT INTO user_shift_schedules
    (tenant_id, user_id, shift_id, branch_id, schedule_date, note, assigned_by)
VALUES
    (1, 5, 1, 1, '2026-09-28', 'Lịch mẫu nhóm nền tảng', 4),
    (1, 5, 1, 1, '2026-09-29', 'Lịch mẫu nhóm nền tảng', 4),
    (1, 6, 1, 4, '2026-09-28', 'Lịch mẫu kinh doanh Hà Nội', 3),
    (1, 6, 1, 4, '2026-09-29', 'Lịch mẫu kinh doanh Hà Nội', 3),
    (1, 7, 2, 2, '2026-09-28', 'Lịch mẫu kỹ thuật Đà Nẵng', 1)
ON DUPLICATE KEY UPDATE note = VALUES(note), assigned_by = VALUES(assigned_by);

INSERT INTO attendances
    (tenant_id, user_id, shift_id, branch_id, date, check_in_time, check_out_time, status, total_hours, verification_mode, note)
VALUES
    (1, 5, 1, 1, '2026-09-28', '2026-09-28 07:58:00', '2026-09-28 17:05:00', 'ON_TIME', 487, 'GPS_OR_IP', 'Dữ liệu mẫu tenant mặc định'),
    (1, 5, 1, 1, '2026-09-29', '2026-09-29 08:14:00', '2026-09-29 17:01:00', 'LATE', 467, 'GPS_OR_IP', 'Dữ liệu mẫu tenant mặc định'),
    (1, 6, 1, 4, '2026-09-28', '2026-09-28 08:03:00', '2026-09-28 17:02:00', 'LATE', 479, 'GPS_OR_IP', 'Dữ liệu mẫu tenant mặc định'),
    (1, 6, 1, 4, '2026-09-29', '2026-09-29 07:55:00', '2026-09-29 17:08:00', 'ON_TIME', 493, 'GPS_OR_IP', 'Dữ liệu mẫu tenant mặc định'),
    (1, 7, 2, 2, '2026-09-28', '2026-09-28 08:00:00', '2026-09-28 17:00:00', 'ON_TIME', 480, 'GPS_OR_IP', 'Dữ liệu mẫu tenant mặc định'),
    (1, 7, 2, 2, '2026-09-29', NULL, NULL, 'ABSENT', 0, 'GPS_OR_IP', 'Dữ liệu mẫu tenant mặc định')
ON DUPLICATE KEY UPDATE status = VALUES(status), check_in_time = VALUES(check_in_time), check_out_time = VALUES(check_out_time), total_hours = VALUES(total_hours);

INSERT INTO leave_requests
    (tenant_id, user_id, type, start_date, end_date, reason, status, created_at)
VALUES
    (1, 5, 'NGHI_PHEP', '2026-10-02', '2026-10-02', 'Nghỉ phép cá nhân - dữ liệu mẫu', 'PENDING', '2026-09-25 09:00:00'),
    (1, 6, 'NGHI_PHEP', '2026-10-03', '2026-10-03', 'Nghỉ phép cá nhân - dữ liệu mẫu', 'APPROVED', '2026-09-24 09:00:00'),
    (1, 7, 'NGHI_PHEP', '2026-10-04', '2026-10-04', 'Nghỉ phép cá nhân - dữ liệu mẫu', 'PENDING', '2026-09-26 09:00:00');

INSERT INTO attendance_corrections
    (tenant_id, user_id, attendance_id, requested_check_in_time, requested_check_out_time, reason, status, created_at)
SELECT 1, 5, a.id, '2026-09-29 08:00:00', '2026-09-29 17:01:00',
       'Đề nghị điều chỉnh dữ liệu mẫu', 'PENDING', '2026-09-30 10:00:00'
FROM attendances a
WHERE a.tenant_id = 1 AND a.user_id = 5 AND a.date = '2026-09-29' AND NOT EXISTS (
    SELECT 1 FROM attendance_corrections c WHERE c.attendance_id = a.id
);
