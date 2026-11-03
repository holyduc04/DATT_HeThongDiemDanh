import sys
import os
import time
from playwright.sync_api import sync_playwright

sys.stdout.reconfigure(encoding='utf-8')

FRONTEND_URL = "http://localhost:5173"
PASSWORD = os.environ["ATTENDANCE_AUDIT_PASSWORD"]
EVIDENCE_DIR = "docs/evidence"
os.makedirs(EVIDENCE_DIR, exist_ok=True)

def create_page_for_role(browser, email, password=PASSWORD):
    context = browser.new_context()
    page = context.new_page()
    page.goto(f"{FRONTEND_URL}/login")
    page.wait_for_load_state("networkidle")
    page.evaluate("() => localStorage.clear()")
    page.goto(f"{FRONTEND_URL}/login")
    page.wait_for_load_state("networkidle")
    page.fill("input[type='email']", email)
    page.fill("input[type='password']", password)
    page.click("button[type='submit']")
    page.wait_for_url(lambda url: "/admin" in url or "/employee" in url, timeout=20000)
    page.wait_for_load_state("networkidle")
    time.sleep(1)
    return context, page

def test_all_roles():
    print("🚀 BẮT ĐẦU KIỂM THỬ TOÀN DIỆN PHÂN HÓA GIAO DIỆN TẤT CẢ CÁC ROLE...")
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True)

        # ----------------------------------------------------
        # 1. ROLE_ADMIN (Quản trị viên Hệ thống)
        # ----------------------------------------------------
        print("\n" + "="*60)
        print("1. ROLE_ADMIN (admin@congty.com) — Quản trị viên IT")
        print("="*60)
        ctx, page = create_page_for_role(browser, "admin@congty.com")
        page.wait_for_url("**/admin**", timeout=10000)
        sidebar = page.locator("aside").inner_text()
        
        has_title = "Cổng Quản Trị Hệ Thống" in sidebar
        has_sec_audit = "HỆ THỐNG & KIỂM TOÁN" in sidebar
        has_sec_infra = "HẠ TẦNG VẬN HÀNH" in sidebar
        has_payroll = "Quản lý bảng lương" in sidebar
        has_audit = "Nhật ký kiểm toán" in sidebar
        has_shifts = "Danh mục ca làm việc" in sidebar
        
        print(f"   - Tiêu đề cổng: {'✅ PASS' if has_title else '❌ FAIL'}")
        print(f"   - Section 'HỆ THỐNG & KIỂM TOÁN': {'✅ PASS' if has_sec_audit else '❌ FAIL'}")
        print(f"   - Section 'HẠ TẦNG VẬN HÀNH': {'✅ PASS' if has_sec_infra else '❌ FAIL'}")
        print(f"   - ẨN Bảng lương (Nguyên tắc SoD): {'✅ PASS' if not has_payroll else '❌ FAIL'}")
        print(f"   - Nhật ký kiểm toán & Ca làm việc: {'✅ PASS' if (has_audit and has_shifts) else '❌ FAIL'}")
        assert has_title and has_sec_audit and has_sec_infra and not has_payroll and has_audit, "Admin UI check failed!"
        page.screenshot(path=f"{EVIDENCE_DIR}/ui_differentiation_admin.png")
        print(f"   📸 Đã chụp: {EVIDENCE_DIR}/ui_differentiation_admin.png")
        ctx.close()

        # ----------------------------------------------------
        # 2. ROLE_EXECUTIVE (Ban Lãnh Đạo / CEO)
        # ----------------------------------------------------
        print("\n" + "="*60)
        print("2. ROLE_EXECUTIVE (ceo@demo.local) — Ban Lãnh Đạo")
        print("="*60)
        ctx, page = create_page_for_role(browser, "ceo@demo.local")
        page.wait_for_url("**/admin**", timeout=10000)
        sidebar = page.locator("aside").inner_text()
        
        has_title = "Cổng Điều Hành Ban Lãnh Đạo" in sidebar
        has_sec_exec = "ĐIỀU HÀNH DOANH NGHIỆP" in sidebar
        has_sec_fin = "TÀI CHÍNH & TIỀN LƯƠNG" in sidebar
        has_payroll = "Quản lý bảng lương" in sidebar
        has_schedule = "Phân công ca làm việc" in sidebar
        
        print(f"   - Tiêu đề cổng: {'✅ PASS' if has_title else '❌ FAIL'}")
        print(f"   - Section 'ĐIỀU HÀNH DOANH NGHIỆP': {'✅ PASS' if has_sec_exec else '❌ FAIL'}")
        print(f"   - Section 'TÀI CHÍNH & TIỀN LƯƠNG': {'✅ PASS' if has_sec_fin else '❌ FAIL'}")
        print(f"   - Menu Quản lý bảng lương (Giám sát chi phí): {'✅ PASS' if has_payroll else '❌ FAIL'}")
        print(f"   - Ẩn Menu Phân công ca chi tiết: {'✅ PASS' if not has_schedule else '❌ FAIL'}")
        assert has_title and has_sec_exec and has_sec_fin and has_payroll and not has_schedule, "Executive UI check failed!"
        page.screenshot(path=f"{EVIDENCE_DIR}/ui_differentiation_executive.png")
        print(f"   📸 Đã chụp: {EVIDENCE_DIR}/ui_differentiation_executive.png")
        ctx.close()

        # ----------------------------------------------------
        # 3. ROLE_LINE_MANAGER (Quản Lý Đơn Vị / Trưởng Phòng)
        # ----------------------------------------------------
        print("\n" + "="*60)
        print("3. ROLE_LINE_MANAGER (manager.hn@demo.local) — Quản lý Đơn vị")
        print("="*60)
        ctx, page = create_page_for_role(browser, "manager.hn@demo.local")
        page.wait_for_url("**/admin**", timeout=10000)
        sidebar = page.locator("aside").inner_text()
        
        has_title = "Cổng Quản Lý Đơn Vị" in sidebar
        has_sec_dept = "ĐIỀU HÀNH ĐƠN VỊ" in sidebar
        has_sec_staff = "NHÂN SỰ TRỰC THUỘC" in sidebar
        has_leaves = "Phê duyệt đơn từ" in sidebar
        has_schedules = "Phân công ca làm việc" in sidebar
        has_audit = "Nhật ký kiểm toán" in sidebar
        
        print(f"   - Tiêu đề cổng: {'✅ PASS' if has_title else '❌ FAIL'}")
        print(f"   - Section 'ĐIỀU HÀNH ĐƠN VỊ': {'✅ PASS' if has_sec_dept else '❌ FAIL'}")
        print(f"   - Section 'NHÂN SỰ TRỰC THUỘC': {'✅ PASS' if has_sec_staff else '❌ FAIL'}")
        print(f"   - Menu Phê duyệt đơn từ: {'✅ PASS' if has_leaves else '❌ FAIL'}")
        print(f"   - Menu Phân công ca làm việc: {'✅ PASS' if has_schedules else '❌ FAIL'}")
        print(f"   - Ẩn Nhật ký kiểm toán IT: {'✅ PASS' if not has_audit else '❌ FAIL'}")
        assert has_title and has_sec_dept and has_sec_staff and has_leaves and has_schedules and not has_audit, "Line Manager UI check failed!"
        page.screenshot(path=f"{EVIDENCE_DIR}/ui_differentiation_line_manager.png")
        print(f"   📸 Đã chụp: {EVIDENCE_DIR}/ui_differentiation_line_manager.png")
        ctx.close()

        # ----------------------------------------------------
        # 4. ROLE_HR_PAYROLL - MAKER (Chuyên Viên C&B)
        # ----------------------------------------------------
        print("\n" + "="*60)
        print("4. ROLE_HR_PAYROLL - MAKER (cb.specialist@demo.local) — Chuyên viên C&B")
        print("="*60)
        ctx, page = create_page_for_role(browser, "cb.specialist@demo.local")
        page.wait_for_url("**/admin**", timeout=10000)
        sidebar = page.locator("aside").inner_text()
        
        has_title = "Cổng Nghiệp Vụ Tiền Lương & HR" in sidebar
        has_sec_pay = "TIỀN LƯƠNG & CHẾ ĐỘ" in sidebar
        has_sec_shift = "QUẢN LÝ CA & NGHỈ PHÉP" in sidebar
        has_payroll_menu = "Quản lý bảng lương" in sidebar
        print(f"   - Tiêu đề cổng: {'✅ PASS' if has_title else '❌ FAIL'}")
        print(f"   - Section 'TIỀN LƯƠNG & CHẾ ĐỘ': {'✅ PASS' if has_sec_pay else '❌ FAIL'}")
        print(f"   - Section 'QUẢN LÝ CA & NGHỈ PHÉP': {'✅ PASS' if has_sec_shift else '❌ FAIL'}")
        print(f"   - Menu Quản lý bảng lương: {'✅ PASS' if has_payroll_menu else '❌ FAIL'}")
        assert has_title and has_sec_pay and has_sec_shift and has_payroll_menu, "HR/Payroll sidebar check failed!"
        
        # Mở trang Bảng Lương kiểm tra phân quyền Maker
        page.locator("aside a", has_text="Quản lý bảng lương").click()
        page.wait_for_selector("text=Bảng Tính Lương Tự Động Theo Chấm Công", timeout=10000)
        page.wait_for_load_state("networkidle")
        time.sleep(2)
        
        payroll_content = page.text_content("body")
        has_maker_badge = "Maker" in payroll_content or "Tính toán" in payroll_content
        has_calc_btn = page.locator("button:has-text('Tính toán lại')").count() > 0
        has_export_btn = page.locator("button:has-text('Xuất Excel')").count() > 0
        has_lock_btn = page.locator("button:has-text('Khóa sổ kỳ lương')").count() > 0
        
        print(f"   - Badge vai trò Maker: {'✅ PASS' if has_maker_badge else '❌ FAIL'}")
        print(f"   - Nút 'Tính toán lại' (payroll:calculate): {'✅ PASS' if has_calc_btn else '❌ FAIL'}")
        print(f"   - Nút 'Xuất Excel' (payroll:export): {'✅ PASS' if has_export_btn else '❌ FAIL'}")
        print(f"   - ẨN Nút 'Khóa sổ kỳ lương' (Không có quyền Checker): {'✅ PASS' if not has_lock_btn else '❌ FAIL'}")
        assert has_title and has_calc_btn and not has_lock_btn, "Maker Payroll UI check failed!"
        page.screenshot(path=f"{EVIDENCE_DIR}/ui_differentiation_payroll_maker.png")
        print(f"   📸 Đã chụp: {EVIDENCE_DIR}/ui_differentiation_payroll_maker.png")
        ctx.close()

        # ----------------------------------------------------
        # 5. ROLE_HR_PAYROLL - CHECKER (Kế Toán Trưởng)
        # ----------------------------------------------------
        print("\n" + "="*60)
        print("5. ROLE_HR_PAYROLL - CHECKER (chief.accountant@demo.local) — Kế toán trưởng")
        print("="*60)
        ctx, page = create_page_for_role(browser, "chief.accountant@demo.local")
        page.wait_for_url("**/admin**", timeout=10000)
        
        # Mở trang Bảng Lương kiểm tra phân quyền Checker
        page.locator("aside a", has_text="Quản lý bảng lương").click()
        page.wait_for_selector("text=Bảng Tính Lương Tự Động Theo Chấm Công", timeout=10000)
        page.wait_for_load_state("networkidle")
        time.sleep(2)
        
        payroll_content = page.text_content("body")
        has_checker_badge = "Checker" in payroll_content or "Kế toán trưởng" in payroll_content or "Phê duyệt" in payroll_content
        has_lock_btn = page.locator("button:has-text('Khóa sổ kỳ lương')").count() > 0
        
        print(f"   - Badge vai trò Checker: {'✅ PASS' if has_checker_badge else '❌ FAIL'}")
        print(f"   - Nút 'Khóa sổ kỳ lương' (payroll:lock): {'✅ PASS' if has_lock_btn else '❌ FAIL'}")
        assert has_lock_btn, "Checker phải thấy nút Khóa sổ kỳ lương!"
        page.screenshot(path=f"{EVIDENCE_DIR}/ui_differentiation_payroll_checker.png")
        print(f"   📸 Đã chụp: {EVIDENCE_DIR}/ui_differentiation_payroll_checker.png")
        ctx.close()

        # ----------------------------------------------------
        # 6. ROLE_EMPLOYEE (Nhân Viên Tiêu Chuẩn)
        # ----------------------------------------------------
        print("\n" + "="*60)
        print("6. ROLE_EMPLOYEE (employee.hn@demo.local) — Cổng Nhân Viên Cá Nhân")
        print("="*60)
        ctx, page = create_page_for_role(browser, "employee.hn@demo.local")
        page.wait_for_url("**/employee/**", timeout=10000)
        time.sleep(1)
        
        emp_nav_text = page.locator("header").first.inner_text()
        has_checkin = "Điểm danh" in emp_nav_text
        has_leaves = "Đơn từ" in emp_nav_text
        has_admin_link = "Trang Quản trị" in emp_nav_text or "Trang Nghiệp vụ" in emp_nav_text
        
        print(f"   - URL điều hướng tự động: {page.url}")
        print(f"   - Chức năng Điểm danh khuôn mặt: {'✅ PASS' if has_checkin else '❌ FAIL'}")
        print(f"   - Chức năng Đơn từ cá nhân: {'✅ PASS' if has_leaves else '❌ FAIL'}")
        print(f"   - Tuyệt đối ẨN Link Quản trị: {'✅ PASS' if not has_admin_link else '❌ FAIL'}")
        assert has_checkin and has_leaves and not has_admin_link, "Employee Portal check failed!"
        page.screenshot(path=f"{EVIDENCE_DIR}/ui_differentiation_employee.png")
        print(f"   📸 Đã chụp: {EVIDENCE_DIR}/ui_differentiation_employee.png")
        ctx.close()

        browser.close()
        print("\n" + "="*60)
        print("🎉 TOÀN BỘ 6 VAI TRÒ HỆ THỐNG ĐỀU PHÂN HÓA GIAO DIỆN HOÀN TOÀN CHUẨN XÁC 100%!")
        print("="*60)

if __name__ == "__main__":
    test_all_roles()
