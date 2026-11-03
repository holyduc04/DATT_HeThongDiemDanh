import sys
import os
import time
from playwright.sync_api import sync_playwright

sys.stdout.reconfigure(encoding='utf-8')

FRONTEND_URL = "http://localhost:5173"
PASSWORD = os.environ["ATTENDANCE_AUDIT_PASSWORD"]

def test_admin_portal(page):
    print("\n" + "="*50)
    print("TEST CASE 1: CỔNG QUẢN TRỊ VIÊN HỆ THỐNG (ROLE_ADMIN)")
    print("="*50)
    
    # Đăng nhập Admin
    page.goto(f"{FRONTEND_URL}/login")
    page.wait_for_load_state("networkidle")
    page.fill("input[type='email']", "admin@congty.com")
    page.fill("input[type='password']", PASSWORD)
    page.click("button[type='submit']")
    page.wait_for_url("**/admin**", timeout=10000)
    time.sleep(2)
    
    sidebar_text = page.locator("aside").inner_text()
    
    # 1. Kiểm tra Tiêu đề Cổng
    has_admin_title = "Cổng Quản Trị Hệ Thống" in sidebar_text
    print(f"1. Tiêu đề Cổng Quản Trị Hệ Thống: {'✅ PASS' if has_admin_title else '❌ FAIL'}")
    assert has_admin_title, "Tiêu đề cổng không khớp ROLE_ADMIN!"
    
    # 2. Kiểm tra Nguyên tắc SoD: Bảng Lương phải bị ẨN
    has_payroll = "Quản lý bảng lương" in sidebar_text
    print(f"2. Bảo vệ SoD (ẨN Menu Quản Lý Bảng Lương đối với Admin): {'✅ PASS (Đã ẩn đúng chuẩn SoD)' if not has_payroll else '❌ FAIL (Vi phạm: Vẫn thấy bảng lương)'}")
    assert not has_payroll, "VI PHẠM SoD: Quản trị viên IT không có quyền tiền lương nhưng vẫn thấy menu Bảng Lương!"
    
    # 3. Kiểm tra các Menu vận hành & danh mục được phép
    has_dashboard = "Tổng quan hệ thống" in sidebar_text
    has_shifts = "Danh mục ca làm việc" in sidebar_text
    has_branches = "Chi nhánh & Geofence" in sidebar_text
    has_audit = "Nhật ký kiểm toán" in sidebar_text
    print(f"3. Menu Vận hành & Cấu hình (Tổng quan, Ca, Chi nhánh, Audit): {'✅ PASS' if (has_dashboard and has_shifts and has_branches and has_audit) else '❌ FAIL'}")
    assert has_dashboard and has_shifts and has_branches and has_audit, "Thiếu menu cơ bản của Admin!"
    
    # 4. Kiểm tra Nút hành động ca làm việc (shift:write)
    page.goto(f"{FRONTEND_URL}/admin/shifts")
    page.wait_for_load_state("networkidle")
    time.sleep(1)
    add_shift_btn = page.locator("button:has-text('Thêm Ca Mới')")
    print(f"4. Nút 'Thêm Ca Mới' trên trang Quản lý Ca (shift:write): {'✅ PASS' if add_shift_btn.is_visible() else '❌ FAIL'}")
    assert add_shift_btn.is_visible(), "Lỗi: Không tìm thấy nút Thêm Ca Mới!"
    
    # 5. Kiểm tra Nút hành động cơ cấu tổ chức (org:write)
    page.goto(f"{FRONTEND_URL}/admin/branches")
    page.wait_for_load_state("networkidle")
    time.sleep(1)
    add_branch_btn = page.locator("button:has-text('Thêm đơn vị')")
    print(f"5. Nút 'Thêm đơn vị' trên trang Cơ Cấu Tổ Chức (org:write): {'✅ PASS' if add_branch_btn.is_visible() else '❌ FAIL'}")
    assert add_branch_btn.is_visible(), "Lỗi: Không tìm thấy nút Thêm đơn vị!"
    
    # Chụp ảnh bằng chứng Admin
    os.makedirs("docs/evidence", exist_ok=True)
    page.screenshot(path="docs/evidence/ui_differentiation_admin.png")
    print("📸 Đã lưu ảnh chụp giao diện Admin: docs/evidence/ui_differentiation_admin.png")
    
    # Đăng xuất
    logout_btn = page.locator("button[title*='Đăng xuất'], button:has-text('Đăng xuất'), aside button:has(svg.lucide-log-out)")
    if logout_btn.count() > 0:
        logout_btn.first.click()
    else:
        page.evaluate("() => { localStorage.clear(); window.location.href = '/login'; }")
    page.wait_for_url("**/login**", timeout=10000)
    time.sleep(1)

def test_executive_portal(page):
    print("\n" + "="*50)
    print("TEST CASE 2: CỔNG BAN LÃNH ĐẠO (ROLE_EXECUTIVE)")
    print("="*50)
    
    # Đăng nhập Executive (CEO)
    page.goto(f"{FRONTEND_URL}/login")
    page.wait_for_load_state("networkidle")
    page.fill("input[type='email']", "ceo@demo.local")
    page.fill("input[type='password']", PASSWORD)
    page.click("button[type='submit']")
    page.wait_for_url("**/admin**", timeout=10000)
    time.sleep(2)
    
    sidebar_text = page.locator("aside").inner_text()
    
    # 1. Kiểm tra Tiêu đề Cổng Ban Lãnh Đạo
    has_exec_title = "Cổng Điều Hành Ban Lãnh Đạo" in sidebar_text
    print(f"1. Tiêu đề Cổng Điều Hành Ban Lãnh Đạo: {'✅ PASS' if has_exec_title else '❌ FAIL'}")
    assert has_exec_title, "Tiêu đề cổng không khớp ROLE_EXECUTIVE!"
    
    # 2. Kiểm tra Menu Bảng Lương: Ban lãnh đạo ĐƯỢC PHÉP xem
    has_payroll = "Quản lý bảng lương" in sidebar_text
    print(f"2. Menu Quản Lý Bảng Lương (Ban Lãnh Đạo giám sát): {'✅ PASS (Hiển thị đúng quyền)' if has_payroll else '❌ FAIL'}")
    assert has_payroll, "Ban lãnh đạo phải thấy Menu Quản lý bảng lương để giám sát chi phí!"
    
    # 3. Kiểm tra Menu Lịch Trình: Bị ẩn với Ban lãnh đạo (không trực tiếp xếp ca)
    has_schedule = "Phân công ca làm việc" in sidebar_text
    print(f"3. Menu Phân công ca làm việc (Ẩn đối với Executive): {'✅ PASS (Đã ẩn đúng thiết kế)' if not has_schedule else '❌ FAIL'}")
    assert not has_schedule, "Executive không nên thấy menu Phân công ca làm việc chi tiết!"
    
    # 4. Kiểm tra Nhóm cơ cấu tổ chức
    has_org_section = "CƠ CẤU TỔ CHỨC" in sidebar_text
    print(f"4. Nhóm menu cấp cao 'CƠ CẤU TỔ CHỨC': {'✅ PASS' if has_org_section else '❌ FAIL'}")
    
    # Chụp ảnh bằng chứng Executive
    page.screenshot(path="docs/evidence/ui_differentiation_executive.png")
    print("📸 Đã lưu ảnh chụp giao diện Executive: docs/evidence/ui_differentiation_executive.png")

def run_all_tests():
    print("🚀 BẮT ĐẦU KIỂM THỬ PHÂN HÓA GIAO DIỆN ĐA VAI TRÒ (MULTI-ROLE UI DIFFERENTIATION)...")
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True)
        page = browser.new_page()
        
        test_admin_portal(page)
        test_executive_portal(page)
        
        browser.close()
        print("\n" + "="*50)
        print("🎉 TẤT CẢ CÁC TEST CASES PHÂN HÓA GIAO DIỆN ĐỀU PASS 100%!")
        print("="*50)

if __name__ == "__main__":
    run_all_tests()
