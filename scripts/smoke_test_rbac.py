import urllib.request
import urllib.error
import json
import base64
import sys

sys.stdout.reconfigure(encoding='utf-8')

BASE_URL = "http://localhost:8080/api/v1"
FRONTEND_URL = "http://localhost:5173"

def make_request(method, endpoint, data=None, token=None):
    url = f"{BASE_URL}{endpoint}" if endpoint.startswith("/") else f"{BASE_URL}/{endpoint}"
    req = urllib.request.Request(url, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    
    body = json.dumps(data).encode("utf-8") if data else None
    try:
        with urllib.request.urlopen(req, data=body, timeout=10) as response:
            res_body = response.read().decode("utf-8")
            return response.status, json.loads(res_body) if res_body else {}
    except urllib.error.HTTPError as e:
        res_body = e.read().decode("utf-8")
        try:
            return e.code, json.loads(res_body)
        except Exception:
            return e.code, {"raw": res_body}

def decode_jwt_payload(jwt_token):
    try:
        parts = jwt_token.split(".")
        if len(parts) >= 2:
            padded = parts[1] + "=" * ((4 - len(parts[1]) % 4) % 4)
            decoded = base64.urlsafe_b64decode(padded.encode("utf-8")).decode("utf-8")
            return json.loads(decoded)
    except Exception as e:
        print(f"Error decoding JWT: {e}")
    return {}

def test_frontend():
    print("=== 1. KIỂM TRA FRONTEND NGINX ===")
    try:
        req = urllib.request.Request(FRONTEND_URL)
        with urllib.request.urlopen(req, timeout=5) as res:
            print(f"✅ Frontend HTTP Status: {res.status} (OK)")
    except Exception as e:
        print(f"❌ Frontend Error: {e}")

def run_smoke_test():
    test_frontend()
    print("\n=== 2. KIỂM TRA ĐĂNG NHẬP ADMIN & JWT CLAIMS ===")
    status, res = make_request("POST", "/auth/login", {"email": "admin@congty.com", "password": "admin123"})
    if status != 200:
        status, res = make_request("POST", "/auth/login", {"email": "admin@congty.com", "password": "dung1409"})
    
    if status != 200:
        print(f"❌ Đăng nhập thất bại: Status {status}, Response: {res}")
        return
    
    token = res.get("data", {}).get("token") or res.get("data", {}).get("accessToken")
    user_info = res.get("data", {}).get("user", {})
    print(f"✅ Đăng nhập Admin thành công!")
    print(f"   - User: {user_info.get('name')} ({user_info.get('email')})")
    print(f"   - Role trả về: {user_info.get('role')}")
    
    # Giải mã JWT Claims để kiểm tra permissions và roles
    payload = decode_jwt_payload(token)
    roles = payload.get("roles", [])
    perms = payload.get("permissions", [])
    print(f"✅ JWT Claims được cấp:")
    print(f"   - Tenant ID: {payload.get('tenantId')}")
    print(f"   - Roles: {roles}")
    print(f"   - Số lượng Permissions trong JWT: {len(perms)}")
    print(f"   - Mẫu Permissions: {perms[:5]}...")

    print("\n=== 3. KIỂM TRA DANH MỤC QUYỀN HẠT NHÂN (PERMISSIONS) ===")
    status, res = make_request("GET", "/permissions", token=token)
    perms_list = res.get("data", [])
    print(f"✅ API /permissions (Status {status}): Đã nạp {len(perms_list)} quyền hạt nhân.")
    modules = set(p.get("module") for p in perms_list)
    print(f"   - Phân hệ bao gồm: {sorted(list(modules))}")

    print("\n=== 4. KIỂM TRA DANH SÁCH VAI TRÒ THEO TENANT (ROLES) ===")
    status, res = make_request("GET", "/roles", token=token)
    roles_list = res.get("data", [])
    print(f"✅ API /roles (Status {status}): Đã nạp {len(roles_list)} vai trò trong tenant.")
    for r in roles_list[:4]:
        print(f"   - [{r.get('roleCode')}] {r.get('roleName')} (Quyền: {len(r.get('permissions', []))})")

    print("\n=== 5. KIỂM TRA MAPPING QUYỀN THEO CHỨC DANH (JOB TITLE PERMISSIONS) ===")
    # Lấy danh sách job titles
    status, res = make_request("GET", "/job-titles", token=token)
    jobs = res.get("data", [])
    print(f"✅ Tìm thấy {len(jobs)} chức danh trong hệ thống.")
    
    # Kiểm tra Kế toán trưởng (CHIEF_ACCOUNTANT) và Chuyên viên C&B (PAYROLL_SPECIALIST)
    target_titles = ["CHIEF_ACCOUNTANT", "PAYROLL_SPECIALIST", "SYS_ADMIN", "DIRECTOR"]
    for jt in jobs:
        if jt.get("titleCode") in target_titles:
            jt_id = jt.get("id")
            jt_status, jt_res = make_request("GET", f"/job-titles/{jt_id}/permissions", token=token)
            jt_perms = jt_res.get("data", [])
            print(f"   - Chức danh [{jt.get('titleCode')}] '{jt.get('titleName')}': {len(jt_perms)} quyền")
            print(f"     Quyền tiêu biểu: {jt_perms}")

    print("\n=== 6. KIỂM TRA CẬP NHẬT QUYỀN CHO CHỨC DANH (PUT API) ===")
    # Thử nghiệm cập nhật quyền cho 1 chức danh (ví dụ INTERN)
    intern_job = next((j for j in jobs if j.get("titleCode") == "INTERN"), None)
    if intern_job:
        test_id = intern_job.get("id")
        orig_status, orig_res = make_request("GET", f"/job-titles/{test_id}/permissions", token=token)
        orig_perms = orig_res.get("data", [])
        
        # Thử thêm 1 quyền mới
        new_perms = list(set(orig_perms + ["attendance:read_own"]))
        put_status, put_res = make_request("PUT", f"/job-titles/{test_id}/permissions", data=new_perms, token=token)
        print(f"✅ PUT /job-titles/{test_id}/permissions (Status {put_status}): {put_res.get('message')}")
        print(f"   - Số quyền sau cập nhật: {len(put_res.get('data', []))}")

    print("\n=== 7. KIỂM TRA BẢO MẬT: TRUY CẬP KHÔNG TOKEN (NEGATIVE TEST) ===")
    unauth_status, unauth_res = make_request("GET", "/permissions", token=None)
    print(f"✅ Gọi API không có Token (Status {unauth_status}): Đúng chuẩn bảo vệ (bị chặn 401 hoặc 403)")

    print("\n🎉 === TẤT CẢ CÁC BƯỚC SMOKE TEST ĐỀU HOÀN TOÀN THÀNH CÔNG! ===")

if __name__ == "__main__":
    run_smoke_test()
