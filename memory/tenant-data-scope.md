# Tenant và phạm vi dữ liệu

## Context

Hệ thống chấm công có cây chi nhánh/phòng ban và cần cô lập dữ liệu theo doanh nghiệp, cá nhân và đơn vị quản lý.

## Decision

- Dùng `tenant_id` làm lớp cô lập doanh nghiệp.
- Dùng `manager_id` + `parent_id` để xác định phạm vi đơn vị.
- Nhân viên chỉ thấy dữ liệu của chính mình.
- Trưởng phòng chỉ thấy phòng trực tiếp được giao.
- Lãnh đạo đơn vị cha/chi nhánh mới được thấy các đơn vị con thuộc phạm vi đó.
- Không dùng tên phòng ban dạng String để phân quyền.
- Không tin `userId`, `department` hoặc scope do frontend gửi để mở rộng quyền.

## Rules

- Mọi query dữ liệu nghiệp vụ phải có điều kiện tenant và scope.
- Mọi endpoint thao tác theo ID phải kiểm tra object thuộc scope trước khi update/delete/approve.
- `role` chỉ xác định lớp quyền tổng quát; đơn vị quản lý phải lấy từ quan hệ manager trong database.
- Tài khoản Admin kỹ thuật chỉ được xem dữ liệu nghiệp vụ khi có permission tương ứng.
- Migration dữ liệu tenant phải thực hiện bằng Flyway; không sửa OpenAPI thủ công.

## Phase 2 - Row-level scope vận hành

Đã áp dụng tenant + `visibleUserIds` xuống query cho lịch phân ca, remote check-in, manual checkout, ca làm việc và payroll/report. Không dùng `department` dạng chuỗi để quyết định quyền; các thao tác theo ID phải kiểm tra `canAccessUser` và tenant trước khi đọc/cập nhật.

Các bảng `business_trip_requests`, `payroll_periods`, `payroll_snapshots` đã có tenant trong schema nhưng chưa có domain API hoàn chỉnh trong code hiện tại; không được coi là đã hoàn tất chỉ vì migration tồn tại.

## Impact

Các module users, attendance, leave, correction, schedule, payroll, business trip và audit log phải dùng `DataScopeService`/scoped repository trước khi milestone multi-tenant được đánh dấu hoàn tất.
