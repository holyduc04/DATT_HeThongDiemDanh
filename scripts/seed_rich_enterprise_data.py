import sys
import os
import pymysql
import random
from datetime import datetime, date, timedelta

sys.stdout.reconfigure(encoding='utf-8')

# Dữ liệu vận hành lớn chỉ được nạp khi chủ động bật cờ; DB mặc định giữ bộ demo gọn.
if os.environ.get('ALLOW_RICH_DEMO_SEED') != '1':
    raise SystemExit('Bỏ qua seed dữ liệu lớn. Đặt ALLOW_RICH_DEMO_SEED=1 nếu thực sự cần nạp lại.')

# Kết nối MySQL Docker container qua localhost:3306
conn = pymysql.connect(
    host='127.0.0.1',
    port=3306,
    user='root',
    password='${MYSQL_ROOT_PASSWORD:-123456}'.replace('${MYSQL_ROOT_PASSWORD:-123456}', '123456'),
    database='attendance_sys',
    charset='utf8mb4',
    autocommit=False
)
cursor = conn.cursor()

print("🚀 Bắt đầu sinh dữ liệu mẫu quy mô doanh nghiệp...")

# 1. Danh sách nhân sự mới cần bổ sung (15 nhân sự đa dạng phòng ban, chi nhánh)
new_users = [
    # Phòng IT (branch 1 - Trụ sở chính)
    ("Lê Hoàng Nam", "nam.lh@demo.local", "EMP_IT02", 1, 2, "Phòng Công Nghệ Thông Tin", 7, "Chuyên Viên Cao Cấp / Kỹ Sư Cao Cấp", 22000000, "ROLE_EMPLOYEE", 1),
    ("Hoàng Minh Trí", "tri.hm@demo.local", "EMP_IT03", 1, 10, "Nhóm Nền tảng Công nghệ", 8, "Nhân Viên Chính Thức", 17000000, "ROLE_EMPLOYEE", 1),
    ("Đinh Bá Hoàng", "hoang.db@demo.local", "EMP_IT04", 1, 10, "Nhóm Nền tảng Công nghệ", 9, "Nhân Viên Thử Việc", 12000000, "ROLE_EMPLOYEE", 1),
    ("Vũ Thanh Thảo", "thao.vt@demo.local", "EMP_IT05", 1, 2, "Phòng Công Nghệ Thông Tin", 10, "Thực Tập Sinh", 6000000, "ROLE_EMPLOYEE", 1),
    
    # Phòng Kinh Doanh Hà Nội (branch 4 - CNHN)
    ("Phan Quốc Huy", "huy.pq@demo.local", "EMP_HN02", 4, 5, "Phòng Kinh Doanh Hà Nội", 7, "Chuyên Viên Cao Cấp / Kỹ Sư Cao Cấp", 19000000, "ROLE_EMPLOYEE", 1),
    ("Dương Mỹ Duyên", "duyen.dm@demo.local", "EMP_HN03", 4, 11, "Nhóm Kinh doanh Hà Nội", 8, "Nhân Viên Chính Thức", 14500000, "ROLE_EMPLOYEE", 1),
    ("Bùi Công Thành", "thanh.bc@demo.local", "EMP_HN04", 4, 11, "Nhóm Kinh doanh Hà Nội", 8, "Nhân Viên Chính Thức", 14000000, "ROLE_EMPLOYEE", 1),
    
    # Phòng Kế Toán & Nhân Sự (branch 1 - Trụ sở chính)
    ("Đặng Hồng Nhung", "nhung.dh@demo.local", "EMP_HR01", 1, 3, "Phòng Nhân Sự", 66, "Chuyên Viên Nhân Sự & Phân Ca", 16000000, "ROLE_EMPLOYEE", 1),
    ("Lương Tuấn Kiệt", "kiet.lt@demo.local", "EMP_ACC01", 1, 4, "Phòng Kế Toán - Tài Chính", 8, "Nhân Viên Chính Thức", 15500000, "ROLE_EMPLOYEE", 1),
    
    # Chi Nhánh Đà Nẵng (branch 2 - DN-B1)
    ("Trịnh Hoài An", "an.th@demo.local", "MGR_DN", 2, 6, "Phòng Kỹ Thuật Đà Nẵng", 4, "Trưởng Phòng Chuyên Môn", 26000000, "ROLE_MANAGER", 1),
    ("Võ Đình Phúc", "phuc.vd@demo.local", "EMP_DN02", 2, 6, "Phòng Kỹ Thuật Đà Nẵng", 8, "Nhân Viên Chính Thức", 14000000, "ROLE_EMPLOYEE", 1),
    ("Cao Bá Đạt", "dat.cb@demo.local", "EMP_DNS01", 2, 7, "Phòng Kinh Doanh Đà Nẵng", 8, "Nhân Viên Chính Thức", 13500000, "ROLE_EMPLOYEE", 1),
    
    # Chi Nhánh Hồ Chí Minh (branch 3 - CNHCM)
    ("Lý Gia Huy", "huy.lg@demo.local", "MGR_HCM", 3, 8, "Phòng Kỹ Thuật Phía Nam", 4, "Trưởng Phòng Chuyên Môn", 27000000, "ROLE_MANAGER", 1),
    ("Ngô Bảo Châu", "chau.nb@demo.local", "EMP_HCM01", 3, 8, "Phòng Kỹ Thuật Phía Nam", 7, "Chuyên Viên Cao Cấp / Kỹ Sư Cao Cấp", 21000000, "ROLE_EMPLOYEE", 1),
    ("Hồ Khánh Vân", "van.hk@demo.local", "EMP_HCMS01", 3, 9, "Phòng Kinh Doanh Miền Nam", 8, "Nhân Viên Chính Thức", 14000000, "ROLE_EMPLOYEE", 1)
]

# Hash BCrypt của bộ tài khoản demo; không ghi mật khẩu vào source.
PASSWORD_HASH = "$2a$10$2x52U4LRFLl.M7m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6"

created_user_ids = []
for u in new_users:
    full_name, email, emp_code, branch_id, dept_id, dept_name, title_id, title_name, salary, role, shift_id = u
    cursor.execute("SELECT id FROM users WHERE email = %s", (email,))
    row = cursor.fetchone()
    if row:
        uid = row[0]
        # Update existing
        cursor.execute("""
            UPDATE users SET full_name=%s, employee_code=%s, branch_id=%s, department_id=%s, department=%s,
                             job_title_id=%s, job_title=%s, base_salary=%s, role=%s, shift_id=%s, status='ACTIVE'
            WHERE id=%s
        """, (full_name, emp_code, branch_id, dept_id, dept_name, title_id, title_name, salary, role, shift_id, uid))
    else:
        cursor.execute("""
            INSERT INTO users (full_name, email, password, employee_code, branch_id, department_id, department,
                               job_title_id, job_title, base_salary, role, shift_id, status, leave_balance, must_change_password)
            VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, 'ACTIVE', 12, 0)
        """, (full_name, email, PASSWORD_HASH, emp_code, branch_id, dept_id, dept_name, title_id, title_name, salary, role, shift_id))
        uid = cursor.lastrowid
    created_user_ids.append(uid)

    # Gán vai trò trong bảng user_roles
    cursor.execute("SELECT id FROM system_roles WHERE role_code=%s", (
        'ROLE_LINE_MANAGER' if role == 'ROLE_MANAGER' else 'ROLE_EMPLOYEE',
    ))
    sys_role_row = cursor.fetchone()
    if sys_role_row:
        cursor.execute("INSERT IGNORE INTO user_roles (user_id, role_id) VALUES (%s, %s)", (uid, sys_role_row[0]))

print(f"✅ Đã tạo/đồng bộ {len(created_user_ids)} nhân sự mẫu mới vào database!")

# Cập nhật thông tin cho các tài khoản hiện có nếu thiếu department / branch
cursor.execute("UPDATE users SET department_id=3, department='Phòng Nhân Sự', branch_id=1, job_title_id=65, job_title='Chuyên Viên Tiền Lương & Phúc Lợi (C&B)', employee_code='HR_CB01' WHERE id=10")
cursor.execute("UPDATE users SET department_id=4, department='Phòng Kế Toán - Tài Chính', branch_id=1, job_title_id=64, job_title='Kế Toán Trưởng', employee_code='ACC_CHIEF' WHERE id=11")
cursor.execute("UPDATE users SET branch_id=1, department_id=1, department='Ban Giám Đốc', employee_code='ADMIN01' WHERE id=1 AND employee_code IS NULL")
# Không gán role bằng ID cứng: sau V28 role phải đi kèm authority source và permission grant.
# Đặc biệt, kế toán trưởng không được tự nhận ROLE_EXECUTIVE.

conn.commit()

# 2. Lấy danh sách toàn bộ nhân viên tham gia chấm công (ID >= 2)
cursor.execute("SELECT id, branch_id, shift_id, full_name FROM users WHERE id >= 2 AND status='ACTIVE'")
active_employees = cursor.fetchall()
print(f"Tổng số nhân viên hoạt động tham gia tạo dữ liệu vận hành: {len(active_employees)}")

# Danh sách tọa độ các chi nhánh để giả lập check-in thực tế
BRANCH_GEO = {
    1: (20.980523, 105.788002, "192.168.1.45"),
    2: (16.067780, 108.220830, "192.168.2.33"),
    3: (10.776900, 106.700900, "192.168.3.88"),
    4: (21.007600, 105.798500, "192.168.4.12")
}

# 3. Sinh dữ liệu chấm công từ 01/09/2026 đến 06/10/2026 (trừ Chủ nhật)
start_dt = date(2026, 9, 1)
end_dt = date(2026, 10, 6)

cur_dt = start_dt
attendance_records_count = 0
schedule_records_count = 0

random.seed(42) # Đảm bảo dữ liệu nhất quán và thực tế

while cur_dt <= end_dt:
    is_sunday = (cur_dt.weekday() == 6)
    is_saturday = (cur_dt.weekday() == 5)
    
    if not is_sunday: # Không làm việc ngày Chủ nhật
        for emp in active_employees:
            emp_id, branch_id, shift_id, emp_name = emp
            s_id = shift_id if shift_id else 1
            b_id = branch_id if branch_id else 1
            
            # Xếp ca tự động (user_shift_schedules)
            cursor.execute("""
                INSERT IGNORE INTO user_shift_schedules (user_id, schedule_date, shift_id, branch_id, note)
                VALUES (%s, %s, %s, %s, 'Phân ca định kỳ tự động')
            """, (emp_id, cur_dt, s_id, b_id))
            schedule_records_count += 1
            
            # Sinh dữ liệu điểm danh
            # Xác suất: 88% Đúng giờ, 8% Đi muộn, 3% Nghỉ phép có đơn, 1% Vắng mặt không phép
            rand_val = random.random()
            geo = BRANCH_GEO.get(b_id, BRANCH_GEO[1])
            base_lat, base_lng, ip = geo
            # Thêm độ lệch GPS nhỏ (khoảng 5-25m)
            lat = base_lat + random.uniform(-0.0001, 0.0001)
            lng = base_lng + random.uniform(-0.0001, 0.0001)
            acc = round(random.uniform(5.0, 15.0), 1)
            dist = round(random.uniform(5.0, 30.0), 1)
            
            # Kiểm tra xem đã có bản ghi chấm công ngày này chưa
            cursor.execute("SELECT id FROM attendances WHERE user_id=%s AND date=%s", (emp_id, cur_dt))
            if cursor.fetchone():
                continue
                
            if rand_val < 0.88:
                # Đúng giờ (07:45 - 07:59, Ra về: 17:00 - 17:30)
                in_minute = random.randint(45, 59)
                in_time = datetime(cur_dt.year, cur_dt.month, cur_dt.day, 7, in_minute, random.randint(0, 59))
                out_minute = random.randint(1, 30)
                out_time = datetime(cur_dt.year, cur_dt.month, cur_dt.day, 17, out_minute, random.randint(0, 59))
                total_min = int((out_time - in_time).total_seconds() / 60) - 60 # Trừ 1h nghỉ trưa
                ot_min = max(0, out_minute) if out_minute > 15 else 0
                
                cursor.execute("""
                    INSERT INTO attendances (
                        user_id, shift_id, branch_id, date, status,
                        check_in_time, check_out_time, total_hours, overtime_minutes, night_hours,
                        verification_mode, actual_latitude, actual_longitude, actual_accuracy, actual_distance_meters, actual_ip,
                        check_out_latitude, check_out_longitude, check_out_accuracy, check_out_distance_meters, check_out_ip,
                        snapshot_path, snapshot_out_path, note
                    ) VALUES (
                        %s, %s, %s, %s, 'ON_TIME',
                        %s, %s, %s, %s, 0,
                        'GPS_OR_IP', %s, %s, %s, %s, %s,
                        %s, %s, %s, %s, %s,
                        '/snapshots/in_mock.jpg', '/snapshots/out_mock.jpg', 'Điểm danh đúng giờ khuôn mặt AI'
                    )
                """, (emp_id, s_id, b_id, cur_dt, in_time, out_time, total_min, ot_min,
                      lat, lng, acc, dist, ip, lat, lng, acc, dist, ip))
                attendance_records_count += 1
                
            elif rand_val < 0.96:
                # Đi muộn (08:05 - 08:35, Ra về: 17:00 - 17:15)
                late_minute = random.randint(5, 35)
                in_time = datetime(cur_dt.year, cur_dt.month, cur_dt.day, 8, late_minute, random.randint(0, 59))
                out_time = datetime(cur_dt.year, cur_dt.month, cur_dt.day, 17, random.randint(0, 15), random.randint(0, 59))
                total_min = int((out_time - in_time).total_seconds() / 60) - 60
                
                cursor.execute("""
                    INSERT INTO attendances (
                        user_id, shift_id, branch_id, date, status,
                        check_in_time, check_out_time, total_hours, overtime_minutes, night_hours,
                        verification_mode, actual_latitude, actual_longitude, actual_accuracy, actual_distance_meters, actual_ip,
                        check_out_latitude, check_out_longitude, check_out_accuracy, check_out_distance_meters, check_out_ip,
                        snapshot_path, snapshot_out_path, note
                    ) VALUES (
                        %s, %s, %s, %s, 'LATE',
                        %s, %s, %s, 0, 0,
                        'GPS_OR_IP', %s, %s, %s, %s, %s,
                        %s, %s, %s, %s, %s,
                        '/snapshots/in_mock.jpg', '/snapshots/out_mock.jpg', %s
                    )
                """, (emp_id, s_id, b_id, cur_dt, in_time, out_time, total_min,
                      lat, lng, acc, dist, ip, lat, lng, acc, dist, ip, f'Đi muộn {late_minute} phút (kẹt xe)'))
                attendance_records_count += 1
                
            elif rand_val < 0.99:
                # Nghỉ phép có đơn hợp lệ
                cursor.execute("""
                    INSERT IGNORE INTO leave_requests (
                        user_id, start_date, end_date, type, status, reason, created_at
                    ) VALUES (
                        %s, %s, %s, 'NGHI_PHEP', 'APPROVED', 'Nghỉ giải quyết việc gia đình / khám sức khỏe định kỳ', NOW()
                    )
                """, (emp_id, cur_dt, cur_dt))
            else:
                # Vắng mặt không lý do (ABSENT)
                cursor.execute("""
                    INSERT INTO attendances (
                        user_id, shift_id, branch_id, date, status,
                        check_in_time, check_out_time, total_hours, overtime_minutes, night_hours,
                        verification_mode, note
                    ) VALUES (
                        %s, %s, %s, %s, 'ABSENT',
                        NULL, NULL, 0, 0, 0,
                        'GPS_OR_IP', 'Vắng mặt không lý do'
                    )
                """, (emp_id, s_id, b_id, cur_dt))
                attendance_records_count += 1
                
    cur_dt += timedelta(days=1)

print(f"✅ Đã chèn {schedule_records_count} lịch phân ca và {attendance_records_count} lượt điểm danh thực tế!")

# 4. Sinh thêm các đơn từ nghiệp vụ phong phú
# a) Đơn nghỉ phép đa dạng trạng thái (PENDING, APPROVED, REJECTED)
leave_samples = [
    (5, date(2026, 10, 8), date(2026, 10, 9), 'NGHI_PHEP', 'PENDING', 'Nghỉ phép thường niên về quê thăm gia đình'),
    (6, date(2026, 10, 10), date(2026, 10, 10), 'NGHI_PHEP', 'PENDING', 'Đi khám sức khỏe định kỳ bệnh viện Bạch Mai'),
    (7, date(2026, 10, 12), date(2026, 10, 13), 'NGHI_PHEP', 'APPROVED', 'Nghỉ phép cá nhân giải quyết thủ tục hành chính'),
    (9, date(2026, 10, 15), date(2026, 10, 16), 'NGHI_PHEP', 'PENDING', 'Tham gia khóa bồi dưỡng nghiệp vụ'),
    (12, date(2026, 10, 7), date(2026, 10, 7), 'NGHI_PHEP', 'PENDING', 'Nghỉ giải quyết công việc đột xuất'),
    (14, date(2026, 10, 14), date(2026, 10, 14), 'NGHI_PHEP', 'APPROVED', 'Nghỉ phép sinh nhật theo chế độ công ty')
]

for l in leave_samples:
    uid, s_date, e_date, l_type, l_status, reason = l
    cursor.execute("""
        INSERT INTO leave_requests (user_id, start_date, end_date, type, status, reason, created_at)
        VALUES (%s, %s, %s, %s, %s, %s, NOW())
    """, (uid, s_date, e_date, l_type, l_status, reason))

print("✅ Đã sinh thêm các đơn nghỉ phép nghiệp vụ!")

# b) Đơn giải trình / điều chỉnh điểm danh (attendance_corrections)
correction_samples = [
    (5, date(2026, 10, 1), datetime(2026, 10, 1, 8, 0, 0), datetime(2026, 10, 1, 17, 10, 0), 'PENDING', 'Quên quẹt thẻ chấm công khi đi gặp khách hàng đầu giờ sáng'),
    (6, date(2026, 10, 2), datetime(2026, 10, 2, 8, 0, 0), datetime(2026, 10, 2, 17, 30, 0), 'APPROVED', 'Camera điện thoại bị mờ do trời mưa, đã xin xác nhận bảo vệ'),
    (7, date(2026, 10, 5), datetime(2026, 10, 5, 8, 5, 0), datetime(2026, 10, 5, 17, 5, 0), 'PENDING', 'Hệ thống mạng chi nhánh Đà Nẵng bị gián đoạn cục bộ')
]

for c in correction_samples:
    uid, t_date, req_in, req_out, c_status, reason = c
    cursor.execute("""
        INSERT INTO attendance_corrections (user_id, target_date, requested_check_in_time, requested_check_out_time, status, reason, created_at)
        VALUES (%s, %s, %s, %s, %s, %s, NOW())
    """, (uid, t_date, req_in, req_out, c_status, reason))

print("✅ Đã sinh các đơn giải trình công (attendance_corrections)!")

# c) Đơn công tác liên chi nhánh (business_trip_requests)
trip_samples = [
    ("BTR-2026-001", 5, 1, 2, date(2026, 10, 15), date(2026, 10, 18), "Hỗ trợ triển khai hạ tầng máy chủ chi nhánh Đà Nẵng", "APPROVED"),
    ("BTR-2026-002", 6, 4, 3, date(2026, 10, 20), date(2026, 10, 24), "Tham gia hội thảo khách hàng trọng điểm tại TP. Hồ Chí Minh", "PENDING_TIER_2"),
    ("BTR-2026-003", 4, 1, 3, date(2026, 10, 25), date(2026, 10, 28), "Kiểm tra đánh giá an toàn thông tin tại chi nhánh phía Nam", "PENDING_TIER_1")
]

for t in trip_samples:
    code, uid, from_b, to_b, s_date, e_date, purpose, status = t
    cursor.execute("""
        INSERT INTO business_trip_requests (request_code, user_id, from_branch_id, destination_branch_id, start_date, end_date, purpose, status, created_at)
        VALUES (%s, %s, %s, %s, %s, %s, %s, %s, NOW())
    """, (code, uid, from_b, to_b, s_date, e_date, purpose, status))

print("✅ Đã sinh đơn công tác liên chi nhánh!")

# 5. Sinh Nhật ký kiểm toán hệ thống (Audit Logs) phong phú
audit_actions = [
    ("USER_LOGIN", "users", 1, "Đăng nhập thành công từ IP quản trị", "192.168.1.100"),
    ("CHECK_IN", "attendances", 105, "Chấm công thành công qua Face AI (Khớp 99.2%)", "192.168.1.45"),
    ("CREATE_USER", "users", 12, "Thêm mới hồ sơ nhân sự: Lê Hoàng Nam", "192.168.1.100"),
    ("APPROVE_LEAVE", "leave_requests", 2, "Quản lý Trần Quốc Bảo phê duyệt đơn nghỉ phép", "192.168.4.12"),
    ("ASSIGN_SHIFT", "user_shift_schedules", 80, "Phân ca làm việc tuần 41 cho phòng Kỹ thuật", "192.168.1.100"),
    ("EXPORT_PAYROLL", "payroll", 9, "Chuyên viên C&B xuất bảng lương tháng 9/2026 ra Excel", "192.168.1.100"),
    ("UPDATE_GEOFENCE", "branches", 2, "Cập nhật bán kính Geofence chi nhánh Đà Nẵng: 100m", "192.168.1.100")
]

for a in audit_actions:
    act, ent_name, ent_id, detail, ip = a
    cursor.execute("""
        INSERT INTO audit_logs (action, entity_name, entity_id, new_values, performed_by, branch_id, ip_address, timestamp)
        VALUES (%s, %s, %s, %s, 'admin@congty.com', 1, %s, NOW() - INTERVAL FLOOR(RAND() * 72) HOUR)
    """, (act, ent_name, ent_id, detail, ip))

print("✅ Đã bổ sung Audit Logs kiểm toán hệ thống!")

conn.commit()
conn.close()

print("\n🎉 HOÀN TẤT NẠP DỮ LIỆU DOANH NGHIỆP THỰC TẾ ĐẦY ĐỦ VÀ TOÀN DIỆN!")
