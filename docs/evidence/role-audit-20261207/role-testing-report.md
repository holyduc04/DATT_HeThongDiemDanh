# Báo cáo Kiểm thử Chức năng theo Từng Vai trò (Browser E2E Audit)

- **Ngày kiểm thử:** `2026-12-07`
- **Nhánh / Commit kiểm thử:** `main` (`2467373` — `update pipeline checkin - checkout`)
- **Môi trường:** Docker local (`http://localhost:5173`, `core-backend` port `8080`, `ai-service` port `5000`, `rabbitmq` port `5672`, DB `attendance_main_20261207`)
- **Phạm vi kiểm thử:** Toàn bộ **5 vai trò hệ thống** qua **10 nhóm hồ sơ / 9 tài khoản đại diện** phủ đủ các miền nghiệp vụ (IT Admin, CEO, Giám đốc Chi nhánh HCM, Trưởng phòng HR, Kế toán trưởng, Trưởng phòng Vận hành, Chuyên viên HR, Chuyên viên Tiền lương, Nhân viên phổ thông, Thực tập sinh).

> **Lưu ý vận hành local:** 3 tài khoản có cờ `must_change_password = 1` (`director.hcm@demo.local`, `hr.staff@demo.local`, `intern.hr@demo.local`) đã được kiểm thử trực tiếp luồng đổi mật khẩu lần đầu trên `/change-password` (mật khẩu mới không lưu trong repository theo chính sách bảo mật).

---

## 1. Ma trận Tổng quan Kết quả theo Vai trò

| Vai trò | Tài khoản test | Trang mặc định (Landing) | Kết quả chung | Các lỗi chính ghi nhận |
|---|---|---|---|---|
| **ROLE_ADMIN** | `admin@congty.com` (Nguyễn Minh An) | `/admin/system-monitoring` | 9/11 màn hình PASS | Lỗi #2 (`/manager/users/add` crash `isDirector`), Lỗi #5 (`/manager/schedules` 403) |
| **ROLE_DIRECTOR (CEO)** | `ceo@demo.local` (Trần Quang Bình) | `/manager/dashboard` | Landing FAIL + 5 màn hình lỗi | Lỗi #4 (`/manager/dashboard` 403), Lỗi #3 (`/manager/compensation` 403), Lỗi #7 (`/manager/leaves` 403), Lỗi #8 (raw ISO), Lỗi #9–#10 (kỳ 12/2026 404/400) |
| **ROLE_DIRECTOR (Chi nhánh HCM)** | `director.hcm@demo.local` (Nguyễn Minh Giang) | `/manager/dashboard` | `/change-password` FAIL; sau re-login: scope HCM PASS, 2 trang FAIL | Lỗi #1 (Stale JWT sau `/change-password`), Lỗi #4 (`/manager/dashboard` 403 + nhãn `"Toàn công ty"`), Lỗi #10 (`/manager/advances` 400) |
| **ROLE_MANAGER (HR)** | `nhung.dh@demo.local` (Lê Thị Chi) | `/manager/users` | Landing FAIL + 2 màn hình lỗi | Lỗi #3 (`organization/catalog` 403 làm vỡ `/manager/users`, `/manager/users/add`, `/manager/compensation`) |
| **ROLE_MANAGER (Payroll)** | `chief.accountant@demo.local` (Hoàng Thu Hà) | `/manager/payroll` | Kỳ 11/2026 PASS; kỳ 12/2026 & `/compensation` FAIL | Lỗi #3 (`/manager/compensation` 403), Lỗi #9–#10 (kỳ 12/2026 404/400) |
| **ROLE_MANAGER (Vận hành)** | `manager.hn@demo.local` (Vũ Thanh Lâm) | `/manager/dashboard` | Landing FAIL; scope phòng ban PASS | Lỗi #4 (`/manager/dashboard` 403 + nhãn `"Toàn công ty"`) |
| **ROLE_STAFF (HR)** | `hr.staff@demo.local` (Lê Thu Hương) | `/manager/users` | `/change-password` FAIL + 5 trang lỗi | Lỗi #1 (Stale JWT), Lỗi #3 (`organization/catalog` 403), Lỗi #6 (`/manager/timesheets` 403), Lỗi #10 (`/manager/advances` 400) |
| **ROLE_STAFF (Payroll)** | `cb.specialist@demo.local` (Phạm Minh Dương) | `/manager/payroll` | Kỳ 11/2026 PASS; `/timesheets` & `/compensation` FAIL | Lỗi #3 (`/manager/compensation` 403), Lỗi #6 (`/manager/timesheets` 403), Lỗi #9–#10 (kỳ 12/2026 404/400) |
| **ROLE_STAFF (Phổ thông)** | `employee.hn@demo.local` (Ngô Minh Phúc) | `/employee/dashboard` | 8/9 PASS (RBAC guard PASS) | Lỗi #8 (raw ISO trong `Giải Trình Sai Giờ`), Lỗi #10 (`/employee/compensation` 400/404 kỳ 12/2026) |
| **ROLE_INTERN** | `intern.hr@demo.local` (Thực tập sinh nhân sự) | `/employee/dashboard` | `/change-password` FAIL; sau re-login: **5/5 PASS + RBAC guard PASS** | Lỗi #1 (Stale JWT sau `/change-password`); sau khi đăng nhập lại không có lỗi |

---

## 2. Danh sách Chi tiết 10 Lỗi Phát hiện & Snapshot Bằng chứng

### [P0 — Nghiêm trọng] Lỗi #1: Stale JWT sau khi đổi mật khẩu lần đầu (`/change-password`) làm hỏng toàn bộ hệ thống
- **Vai trò bị ảnh hưởng:** Mọi tài khoản đăng nhập lần đầu (`mustChangePassword = true`) — đã tái hiện 3/3 lần trên `director.hcm@demo.local`, `hr.staff@demo.local`, `intern.hr@demo.local`.
- **Triệu chứng:**
  - Gửi form `/change-password` -> `POST /api/v1/auth/change-password` trả `200 OK` (`Đổi mật khẩu thành công!`) và chuyển thẳng sang trang chính.
  - Tuy nhiên backend không cấp JWT mới (và frontend không buộc đăng nhập lại), nên trình duyệt vẫn gửi token cũ chứa claim `mustChangePassword: true`.
  - Kết quả: **100% API nghiệp vụ sau đó trả `403 Forbidden`** (`"Bạn phải đổi mật khẩu mặc định trước khi sử dụng hệ thống!"`) cho đến khi người dùng tự đăng xuất và đăng nhập lại.
- **Snapshot:**

![Stale JWT 403 ngay sau khi đổi mật khẩu lần đầu](./screenshots/bug01_stale_jwt_change_password.png)

---

### [P0 — Nghiêm trọng] Lỗi #2: `/manager/users/add` bị crash JS `ReferenceError: isDirector is not defined`
- **Vai trò bị ảnh hưởng:** `ROLE_ADMIN` (`admin@congty.com`) và mọi tài khoản tải được danh sách chi nhánh trên trang Thêm nhân viên.
- **Triệu chứng:**
  - Console báo lỗi: `Lỗi tải phòng ban theo chi nhánh: ReferenceError: isDirector is not defined` (`index-BiIgWNQj.js`).
  - Trường bắt buộc `* Phòng ban trực thuộc` bị rỗng hoàn toàn (`Trống`), **chặn hoàn toàn việc thêm mới nhân viên**.
- **Snapshot:**

![Lỗi ReferenceError isDirector làm trống dropdown phòng ban](./screenshots/bug03_admin_add_user_isDirector_error.png)

---

### [P0 — Nghiêm trọng] Lỗi #3: `GET /api/v1/organization/catalog` trả `403` làm vỡ trang chính của HR & trống chọn chi nhánh
- **Vai trò bị ảnh hưởng:** `ROLE_MANAGER` (HR, Kế toán trưởng), `ROLE_STAFF` (HR, C&B), `ROLE_DIRECTOR` (CEO).
- **Triệu chứng:**
  - **Hồ sơ nhân sự (`/manager/users`)** của HR Manager & HR Staff: dù `GET /api/v1/admin/users` trả `200 OK`, trang vẫn gọi thêm `GET /api/v1/organization/catalog` bị **`403`** và hủy toàn bộ hiển thị -> trang mặc định báo `"Tổng số: 0 nhân sự"` và lỗi đỏ `"Không thể tải danh sách nhân viên. Vui lòng thử lại."`.
  - **Thêm nhân viên (`/manager/users/add`)** của HR Manager & HR Staff: cả 2 dropdown `* Chi nhánh làm việc` và `* Phòng ban trực thuộc` đều rỗng.
  - **Lương & chế độ (`/manager/compensation`)** của CEO, HR, Kế toán trưởng, C&B: dropdown `Chọn chi nhánh` ở mục Lương tối thiểu vùng bị rỗng (`Trống`).
  - *(Trái quy tắc trong `AGENTS.md`: danh mục phòng ban/chi nhánh công vụ cần công khai cho nhân viên.)*
- **Snapshots:**
  - HR Manager `/manager/users` báo 0 nhân sự:
    ![HR Manager /manager/users bị 0 nhân sự do 403 organization/catalog](./screenshots/bug05_hr_users_org_catalog_403.png)
  - HR Manager `/manager/users/add` trống chi nhánh & phòng ban:
    ![HR Manager /manager/users/add trống chi nhánh và phòng ban do 403](./screenshots/bug05b_hr_add_user_org_catalog_403.png)
  - `/manager/compensation` trống dropdown chọn chi nhánh:
    ![/manager/compensation trống dropdown chọn chi nhánh do 403 organization/catalog](./screenshots/bug05c_compensation_org_catalog_403.png)

---

### [P0 — Nghiêm trọng] Lỗi #4: `/manager/dashboard` bị vỡ toàn bộ do `GET /api/v1/admin/users/all` trả `403`
- **Vai trò bị ảnh hưởng:** Mọi tài khoản có landing page `/manager/dashboard`: **CEO** (`ceo@demo.local`), **Giám đốc Chi nhánh HCM** (`director.hcm@demo.local`), **Trưởng phòng Vận hành** (`manager.hn@demo.local`).
- **Triệu chứng:**
  - `GET /api/v1/admin/dashboard/summary` và `GET /api/v1/reports/daily-records` đều trả `200 OK`, nhưng trang gọi thêm `GET /api/v1/admin/users/all` bị **`403 Forbidden`**.
  - Lỗi làm toàn bộ KPI về `0`, bảng chấm công trống và hiện banner lỗi đỏ `"Không thể tải dữ liệu bảng điều khiển..."`.
  - Ngoài ra, cả Giám đốc Chi nhánh HCM lẫn Trưởng phòng Vận hành đều hiển thị sai phạm vi `"Khu vực: Toàn công ty"`.
- **Snapshots:**
  - CEO `/manager/dashboard`:
    ![CEO /manager/dashboard vỡ do 403 admin/users/all](./screenshots/bug04_dashboard_users_all_403_ceo.png)
  - Trưởng phòng Vận hành `/manager/dashboard`:
    ![Trưởng phòng Vận hành /manager/dashboard vỡ do 403 và ghi sai Toàn công ty](./screenshots/bug04b_dashboard_users_all_403_manager.png)

---

### [P1 — Cao] Lỗi #5: `/manager/schedules` của `ROLE_ADMIN` bị `403` do gọi API phân ca khi chỉ có quyền đọc
- **Vai trò bị ảnh hưởng:** `ROLE_ADMIN` (`admin@congty.com`).
- **Triệu chứng:**
  - `ROLE_ADMIN` có quyền `schedule:read` (nên hiện menu `Phân công ca làm việc` và `GET /api/v1/schedules` trả `200`), nhưng trang tự động gọi thêm `GET /api/v1/schedules/assignable-users` và `GET /api/v1/schedules/assignable-departments` -> cả 2 trả **`403 Forbidden`**, làm vỡ toàn bộ lịch phân ca với thông báo `"Không thể tải lịch phân công ca."`.
- **Snapshot:**

![ROLE_ADMIN /manager/schedules bị 403 ở assignable-users và assignable-departments](./screenshots/bug02_admin_schedules_403.png)

---

### [P1 — Cao] Lỗi #6: `/manager/timesheets` hiện menu cho HR Staff & C&B Specialist nhưng API trả `403`
- **Vai trò bị ảnh hưởng:** `ROLE_STAFF` chuyên môn HR (`hr.staff@demo.local`) và Tiền lương (`cb.specialist@demo.local`).
- **Triệu chứng:**
  - Sidebar hiển thị `Bảng công kỳ` (`/manager/timesheets` — do có quyền `timesheet:read_locked`), nhưng khi truy cập, `GET /api/v1/timesheets/period?month=12&year=2026` trả **`403 Forbidden`**, hiển thị cảnh báo đỏ `"Không thể tải kỳ công. Vui lòng thử lại."`.
- **Snapshot:**

![HR Staff và C&B Specialist bị 403 tại /manager/timesheets](./screenshots/bug06_staff_timesheets_403.png)

---

### [P1 — Cao] Lỗi #7: `/manager/leaves` của CEO gọi `GET /api/v1/admin/users` bị `403` và hiển thị thông báo tiếng Anh thô
- **Vai trò bị ảnh hưởng:** `ROLE_DIRECTOR` (CEO `ceo@demo.local`).
- **Triệu chứng:**
  - Dù các danh sách đơn (4 đơn nghỉ/OT, 2 đổi ca, 3 giải trình) tải `200 OK`, khối `Xác nhận quyền phép năm` gọi `GET /api/v1/admin/users?page=0&size=50&search=` trả **`403`**.
  - UI hiển thị thẳng chuỗi lỗi tiếng Anh `"Request failed with status code 403"` kèm toast `"Yêu cầu không thành công với mã trạng thái 403"`.
- **Snapshot:**

![CEO /manager/leaves bị 403 admin/users và hiển thị lỗi tiếng Anh thô](./screenshots/bug07_ceo_leaves_users_403.png)

---

### [P2 — Trung bình] Lỗi #8: Tab `Giải Trình Công` / `Giải Trình Sai Giờ` hiển thị raw ISO timestamp
- **Vai trò bị ảnh hưởng:** CEO, Manager, Nhân viên (`employee.hn@demo.local`) tại `/manager/leaves` và `/employee/leaves`.
- **Triệu chứng:** Cột `Vào Đề Xuất / Ra Đề Xuất` in nguyên chuỗi `2026-11-02T01:01:00.000+00:00` (UTC ISO-8601) thay vì giờ địa phương dễ đọc (`HH:mm dd/MM/yyyy`).
- **Snapshot:**

![Raw ISO timestamp trên tab Giải Trình Công](./screenshots/bug08_leaves_raw_iso_timestamp.png)

---

### [P2 — Trung bình] Lỗi #9: `/manager/payroll` & `/manager/disbursements` báo sai lỗi phân quyền khi tháng hiện tại chưa có kỳ công (`404`)
- **Vai trò bị ảnh hưởng:** CEO, HR Manager, Kế toán trưởng, C&B Specialist.
- **Triệu chứng:**
  - Khi mở mặc định ở `Tháng 12 / 2026`, `GET /api/v1/payroll/workflow/periods?month=12&year=2026` trả **`404`** (`Chưa có kỳ bảng công`).
  - Frontend không xử lý `404` như trạng thái rỗng mà hiện cảnh báo đỏ gây hiểu nhầm thiếu quyền: `"Không tải được kỳ lương. Vui lòng kiểm tra quyền và thử lại."` / `"Không tải được kỳ lương trong phạm vi được phép."`.
  - *(Khi đổi sang `Tháng 11 / 2026` thì cả 2 màn hình trả `200 OK` bình thường.)*
- **Snapshots:**
  - `/manager/payroll`:
    ![/manager/payroll báo lỗi thiếu quyền khi tháng 12/2026 trả 404](./screenshots/bug09_payroll_dec_404.png)
  - `/manager/disbursements`:
    ![/manager/disbursements báo lỗi phạm vi khi tháng 12/2026 trả 404](./screenshots/bug09b_disbursements_dec_404.png)

---

### [P2 — Trung bình] Lỗi #10: `/manager/advances` & `/employee/compensation` trả `400` khi tháng hiện tại chưa có chính sách tạm ứng hiệu lực
- **Vai trò bị ảnh hưởng:** CEO, Giám đốc Chi nhánh, Kế toán trưởng, HR Staff, C&B Specialist (`/manager/advances`) và Nhân viên (`/employee/compensation`).
- **Triệu chứng:**
  - Chính sách tạm ứng hiện có trong DB chỉ phủ đến `2026-11-30`, nên ở mặc định `Tháng 12 / 2026`, `GET /api/v1/salary-advances/policies/current?month=12&year=2026` trả **`400 Bad Request`** (`Kỳ tạm ứng chưa có chính sách hạn mức duy nhất có hiệu lực`), khiến giao diện hiện hộp báo lỗi đỏ ngay khi mở trang.
  - Ở `/employee/compensation`, đồng thời gọi `GET /api/v1/payroll/workflow/my/payslips?month=12&year=2026` trả `404` trên console.
- **Snapshots:**
  - `/manager/advances`:
    ![/manager/advances báo lỗi 400 chính sách tạm ứng kỳ 12/2026](./screenshots/bug10_advances_dec_400.png)
  - `/employee/compensation`:
    ![/employee/compensation báo lỗi 400 chính sách tạm ứng kỳ 12/2026](./screenshots/bug10b_employee_compensation_dec_400.png)

---

## 3. Các Điểm Hoạt động Tốt & Ghi chú Nhỏ

- **Hoạt động chuẩn xác:**
  - Toàn bộ màn hình Quản trị hệ thống của `ROLE_ADMIN`: `/admin/system-monitoring`, `/admin/roles`, `/admin/metadata`, `/admin/audit-logs`, `/admin/branches`, `/admin/departments`, `/manager/users`.
  - **Hàng đợi xác thực khuôn mặt** (`VerificationQueuePanel` trên `/manager/attendance` từ commit `main@2467373`) hoạt động ổn định `200 OK` trên mọi vai trò có quyền chấm công (CEO, Giám đốc Chi nhánh, HR Manager, Kế toán trưởng, Trưởng phòng Vận hành).
  - **Phân quyền dữ liệu theo Chi nhánh & Phòng ban** hoạt động chặt chẽ: Giám đốc HCM thấy đúng 30 lịch / 1 đơn của HCM; Trưởng phòng Vận hành HN thấy đúng 40 lịch / 2 đơn phép của phòng mình; `ROLE_STAFF` và `ROLE_INTERN` bị chặn chuyển hướng an toàn khi gõ trực tiếp URL `/admin/roles`, `/manager/payroll`, `/manager/users`, `/employee/compensation`, `/employee/leaves`.
  - `ROLE_INTERN` (sau khi đăng nhập lại) hiển thị đúng 5 màn hình tối giản và ẩn toàn bộ nút chỉnh sửa hồ sơ.
- **Ghi chú UX nhỏ:**
  - `/admin/audit-logs`: cột `ĐỐI TƯỢNG` hiện chuỗi tiếng Anh `User`.
  - Console trình duyệt có cảnh báo không nghiêm trọng `Permissions policy violation: unload is not allowed in this document.` khi tải trang.
