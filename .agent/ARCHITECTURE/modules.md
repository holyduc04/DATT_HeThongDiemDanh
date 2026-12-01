# Module Architecture

## Core Backend

### Identity & Authorization
- Hệ thống vận hành theo mô hình **một doanh nghiệp duy nhất**, quản lý người dùng qua `users`, cơ cấu `branches` và `departments`.
- Phân quyền kết hợp **4 vai trò cơ bản** (`ROLE_ADMIN`, `ROLE_DIRECTOR`, `ROLE_MANAGER`, `ROLE_EMPLOYEE` / `ROLE_INTERN` trên UI) với **miền nhiệm vụ phòng ban** (`departments.domain` + `domain_permissions`: `GENERAL`, `HR`, `PAYROLL`, `TECH`, `BUSINESS`).
- JWT mang danh tính người dùng đã ký; quyền hiệu lực runtime được kiểm tra từ `permission_grants` theo phạm vi đơn vị tổ chức (`SELF`, `DEPT_DIRECT`, `UNIT_TREE`, toàn doanh nghiệp).
- Backend thực thi authorization; không để frontend tự quyết định quyền.

### Organization & Metadata
- Branch, department, job title, shift, holiday, leave policy và system parameters.
- Metadata AI/liveness là cấu hình nhạy cảm, phải audit khi thay đổi.

### Attendance & Face Verification
- Nhận request check-in/out, kiểm tra location, gọi AI, áp dụng business rule và ghi attendance.
- Anti-spoof/liveness và face match phải được xử lý như hai tín hiệu có thể audit riêng.

### Leave, Schedule & Payroll
- Quản lý request, approval tier, schedule và tính toán payroll/report.
- Status transition phải explicit và không cho phép chuyển ngược tùy tiện.
- Payroll Maker/Checker/Approver dùng participant duty group + stage assignment theo revision; STRICT_3/TWO_EYES không cho Maker tự duyệt. REGULAR cấp tenant, ADJUSTMENT xử lý chênh lệch; item hold chống trùng chi và replacement cùng obligation khi hoàn tiền có bằng chứng.
- Payroll Module sở hữu chuyển state revision, chỉ một APPROVED/PAID mỗi run và không VOID run đã có obligation. Payment Module sở hữu obligation status, kiểm tổng order trước ký; domain event chỉ báo thay đổi và được Module sở hữu phân giải có kiểm quyền.

### Audit & Reporting
- Ghi actor/action/target/time/result tối thiểu cần thiết.
- Report chỉ đọc aggregate đã kiểm soát scope.

## AI Face Service

- Nhận ảnh/vector theo contract nội bộ.
- Trả kết quả chuẩn hóa: match, liveness/anti-spoof, quality, error code.
- Không truy cập MySQL nghiệp vụ trực tiếp.

## Frontend

- Page orchestration, API adapter, form state và rendering.
- Không chứa secret, không thay thế authorization backend.
- Enum mapping là presentation concern tập trung.
