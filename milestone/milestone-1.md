# Milestone 1 — Tenant foundation và data scope cơ bản

## 1. Kiến trúc triển khai

Triển khai tenant isolation theo hai lớp: `tenant_id` cô lập doanh nghiệp và `DataScopeService` giới hạn dữ liệu theo user, phòng ban/đơn vị con hoặc tenant.

## 2. Components Breakdown

- Flyway `V7__add_tenant_scope_and_demo_data.sql`: tenant, tenant_id, tổ chức và tài khoản mẫu.
- Flyway `V8__seed_scope_test_operational_data.sql`: dữ liệu chấm công, nghỉ phép, lịch và giải trình mẫu.
- Flyway `V9__normalize_demo_account_password_hashes.sql`: chuẩn hóa hash tài khoản demo.
- `Tenant`, `TenantRepository`.
- `DataScopeService`.
- Repository scoped cho user, attendance, leave request và correction.
- `AdminController`, `ReportController`, `LeaveController`, `CorrectionController`.

## 3. Responsibilities

- Migration gắn toàn bộ dữ liệu hiện tại vào tenant mặc định và tạo dữ liệu đủ các cấp cha/con.
- `DataScopeService` lấy user từ SecurityContext, tính tập user được xem và không tin scope do frontend gửi; trưởng phòng chỉ thấy phòng trực tiếp, lãnh đạo chi nhánh mới đi xuống cây chi nhánh.
- Repository thực hiện query có `tenant_id` và danh sách user được phép.
- Controller kiểm tra scope trước khi trả dữ liệu hoặc xử lý approve/update/delete.

## 4. Why & Rationale

- Chỉ lọc ở frontend hoặc so sánh tên phòng ban không đủ an toàn.
- `manager_id` và `parent_id` là nguồn xác định quan hệ quản lý; role chỉ là lớp authorization thô. Trưởng phòng không mặc định thấy phòng con.
- Dữ liệu mẫu có trưởng phòng, nhân viên phòng con, nhân viên chi nhánh khác và dữ liệu nghiệp vụ để kiểm thử IDOR/scope.
- Đây là nền móng; các endpoint còn lại phải tiếp tục chuyển sang scoped query trước khi coi multi-tenant hoàn tất.

## 5. Sequence Diagram

```mermaid
sequenceDiagram
    participant FE as Frontend
    participant JWT as JWT Filter
    participant Scope as DataScopeService
    participant Repo as Scoped Repository
    participant DB as MySQL
    FE->>JWT: Request với access token
    JWT->>Scope: Xác định user hiện tại
    Scope->>DB: Đọc tenant + manager + parent hierarchy
    DB-->>Scope: Tập user/đơn vị được phép
    Scope->>Repo: tenant_id + visibleUserIds
    Repo->>DB: Query đã giới hạn scope
    DB-->>Repo: Chỉ dữ liệu hợp lệ
    Repo-->>FE: Response theo scope
```

## Pending

- Chuyển toàn bộ schedule, remote check-in, business trip, payroll query và audit log sang scoped repository.
- Bổ sung test matrix nhiều tenant và test IDOR cho mọi endpoint dùng ID.
- Bổ sung closure table cho cây tổ chức khi cần tối ưu truy vấn sâu.
## Verification update 2026-10-03

- V10 da tach fixture truong phong va lanh dao chi nhanh.
- Truong phong chi thay phong truc tiep; lanh dao chi nhanh thay them don vi con.
- Cac luong tao tai khoan, ca, lich, don doi ca, chi nhanh/phong ban va audit log da gan tenant.
