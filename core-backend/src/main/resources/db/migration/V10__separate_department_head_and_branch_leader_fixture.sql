-- V10: Tách fixture trưởng phòng khỏi lãnh đạo chi nhánh để kiểm thử đúng data scope.
INSERT INTO users
    (id, tenant_id, employee_code, full_name, email, password, branch_id, department, department_id, role, status, must_change_password, leave_balance, base_salary)
VALUES
    (8, 1, 'BRANCH_HN', 'Nguyễn Hải Yến', 'branch.leader.hn@demo.local', '$2a$10$2x52U4LRFLl.M7m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 4, 'Ban Giám đốc', 1, 'ROLE_MANAGER', 'ACTIVE', 0, 12, 35000000),
    (9, 1, 'EMP_HN_CHILD', 'Nguyễn Thùy Linh', 'employee.hn.child@demo.local', '$2a$10$2x52U4LRFLl.M7m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 4, 'Nhóm Kinh doanh Hà Nội', 11, 'ROLE_EMPLOYEE', 'ACTIVE', 0, 12, 13500000)
ON DUPLICATE KEY UPDATE
    tenant_id = VALUES(tenant_id), branch_id = VALUES(branch_id), department = VALUES(department), department_id = VALUES(department_id), role = VALUES(role), status = VALUES(status);

UPDATE branches SET manager_id = 8 WHERE id = 4 AND tenant_id = 1;
UPDATE users SET department = 'Phòng Kinh Doanh Hà Nội', department_id = 5 WHERE id = 6 AND tenant_id = 1;

INSERT INTO attendances
    (tenant_id, user_id, shift_id, branch_id, date, check_in_time, check_out_time, status, total_hours, verification_mode, note)
VALUES
    (1, 9, 1, 4, '2026-09-28', '2026-09-28 08:06:00', '2026-09-28 17:00:00', 'LATE', 474, 'GPS_OR_IP', 'Dữ liệu mẫu đơn vị con')
ON DUPLICATE KEY UPDATE status = VALUES(status), check_in_time = VALUES(check_in_time), check_out_time = VALUES(check_out_time);
