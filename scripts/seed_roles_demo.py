import subprocess
import sys

sys.stdout.reconfigure(encoding='utf-8')

sql_statements = """
-- 1. Gán Job Title cho các user sẵn có
UPDATE users SET job_title_id = 36 WHERE id = 1; -- SYS_ADMIN
UPDATE users SET job_title_id = 1 WHERE id = 2;  -- CEO
UPDATE users SET job_title_id = 4 WHERE id = 3;  -- DEPT_HEAD (Line Manager)
UPDATE users SET job_title_id = 8 WHERE id = 6;  -- OFFICIAL_STAFF (Employee)

-- 2. Đảm bảo role của CHIEF_ACCOUNTANT trong job_titles là ROLE_HR_PAYROLL (hoặc tương thích)
UPDATE job_titles SET default_role = 'ROLE_HR_PAYROLL' WHERE id = 64;

-- 3. Tạo user Chuyên viên C&B (Maker)
INSERT INTO users (tenant_id, full_name, email, password, role, job_title_id, branch_id, department_id, status, must_change_password, base_salary, leave_balance)
VALUES (1, 'Nguyễn Văn Tuấn', 'cb.specialist@demo.local', '$2a$10$2x52U4LRFLl.M7m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 'ROLE_HR_PAYROLL', 65, 1, 1, 'ACTIVE', 0, 15000000, 12)
ON DUPLICATE KEY UPDATE full_name = 'Nguyễn Văn Tuấn', job_title_id = 65, role = 'ROLE_HR_PAYROLL';

-- 4. Tạo user Kế toán trưởng (Checker)
INSERT INTO users (tenant_id, full_name, email, password, role, job_title_id, branch_id, department_id, status, must_change_password, base_salary, leave_balance)
VALUES (1, 'Trần Thị Mai', 'chief.accountant@demo.local', '$2a$10$2x52U4LRFLl.M7m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 'ROLE_HR_PAYROLL', 64, 1, 1, 'ACTIVE', 0, 25000000, 12)
ON DUPLICATE KEY UPDATE full_name = 'Trần Thị Mai', job_title_id = 64, role = 'ROLE_HR_PAYROLL';
"""

def seed_db():
    print("⏳ Đang thiết lập các tài khoản chuẩn cho từng vai trò...")
    cmd = ["docker", "exec", "-i", "attendance-db", "mysql", "-uroot", "-p123456", "--default-character-set=utf8mb4", "attendance_sys"]
    proc = subprocess.run(cmd, input=sql_statements.encode('utf-8'), capture_output=True)
    if proc.returncode == 0:
        print("✅ Đã thiết lập xong toàn bộ tài khoản đại diện cho 5 vai trò:")
        print("   1. [ROLE_ADMIN] admin@congty.com (Quản trị viên IT)")
        print("   2. [ROLE_EXECUTIVE] ceo@demo.local (Ban Lãnh Đạo / Tổng Giám Đốc)")
        print("   3. [ROLE_LINE_MANAGER] manager.hn@demo.local (Quản lý đơn vị / Trưởng phòng)")
        print("   4. [ROLE_HR_PAYROLL] cb.specialist@demo.local (Chuyên viên C&B - Maker tính lương)")
        print("   5. [ROLE_HR_PAYROLL] chief.accountant@demo.local (Kế toán trưởng - Checker duyệt & khóa sổ)")
        print("   6. [ROLE_EMPLOYEE] employee.hn@demo.local (Nhân viên tiêu chuẩn - Portal nhân viên)")
    else:
        print(f"❌ Lỗi chạy SQL: {proc.stderr}")

if __name__ == "__main__":
    seed_db()
