# Module Architecture

## Core Backend

### Identity & Authorization
- Xác thực, JWT, password lifecycle, role và scope.
- Không để frontend tự quyết định quyền.

### Organization & Metadata
- Branch, department, job title, shift, holiday, leave policy và system parameters.
- Metadata AI/liveness là cấu hình nhạy cảm, phải audit khi thay đổi.

### Attendance & Face Verification
- Nhận request check-in/out, kiểm tra location, gọi AI, áp dụng business rule và ghi attendance.
- Anti-spoof/liveness và face match phải được xử lý như hai tín hiệu có thể audit riêng.

### Leave, Schedule & Payroll
- Quản lý request, approval tier, schedule và tính toán payroll/report.
- Status transition phải explicit và không cho phép chuyển ngược tùy tiện.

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
