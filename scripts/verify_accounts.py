import os
import urllib.request
import json
import sys

sys.stdout.reconfigure(encoding='utf-8')

accounts = [
    ('admin@congty.com', 'IT Admin'),
    ('ceo@demo.local', 'Ban Lãnh Đạo (Executive)'),
    ('manager.hn@demo.local', 'Quản Lý Đơn Vị (Line Manager)'),
    ('cb.specialist@demo.local', 'Chuyên Viên C&B (Maker tính lương)'),
    ('chief.accountant@demo.local', 'Kế Toán Trưởng (Checker duyệt & khóa)'),
    ('employee.hn@demo.local', 'Nhân Viên Tiêu Chuẩn (Employee)'),
]

for email, desc in accounts:
    try:
        req = urllib.request.Request(
            'http://localhost:8080/api/v1/auth/login',
            data=json.dumps({'email': email, 'password': os.environ["ATTENDANCE_AUDIT_PASSWORD"]}).encode(),
            headers={'Content-Type': 'application/json'}
        )
        res = urllib.request.urlopen(req)
        data = json.loads(res.read())['data']
        u = data['user']
        print(f"✅ {desc}:")
        print(f"   - Email: {u.get('email')}")
        print(f"   - Role: {u.get('role')}")
        print(f"   - JobTitle: {u.get('jobTitle')}")
        print(f"   - Permissions Count: {len(data.get('permissions', []))}")
        print(f"   - Mẫu Permissions: {data.get('permissions', [])[:6]}")
    except Exception as e:
        print(f"❌ {desc} ({email}) lỗi: {e}")
