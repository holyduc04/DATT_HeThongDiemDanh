# Milestone 2 - Row-level scope cho luồng vận hành

## 1. Kiến trúc triển khai

Request đi qua JWT, lấy `tenantId` của tài khoản hiện tại, sau đó `DataScopeService` tính tập `visibleUserIds`. Các controller dùng tenant và tập user này khi đọc hoặc cập nhật dữ liệu attendance, schedule, remote check-in, shift và payroll/report.

Nguyên tắc scope: nhân viên chỉ bản ghi của chính mình; trưởng phòng chỉ phòng được gán trực tiếp; lãnh đạo đơn vị được thấy cây đơn vị con; admin/ executive chỉ trong tenant hiện tại.

## 2. Components Breakdown

- `DataScopeService`: tính tenant và tập user được phép.
- `AttendanceRepository`, `UserShiftScheduleRepository`, `ShiftRepository`: query theo tenant/scope.
- `ScheduleController`, `RemoteCheckInController`, `CheckInController`, `ShiftController`: kiểm tra quyền trước thao tác theo ID.
- `ReportController`/`ReportService`: payroll và export trực tiếp trên dữ liệu scoped.

## 3. Responsibilities

- Repository dùng tenant và tập user ở các luồng đã triển khai.
- Controller không tin `userId`, `department` hoặc `id` do client gửi; mọi target đều được kiểm tra lại backend.
- Audit log remote/manual checkout được gắn tenant.
- Payroll/export không lấy toàn bộ tenant rồi mới lọc ở bộ nhớ.

## 4. Why & Rationale

Đưa điều kiện tenant/scope xuống repository làm giảm dữ liệu được đọc từ database và tránh lộ dữ liệu qua lỗi mapping, log hoặc tính toán trung gian. `DataScopeService` là boundary duy nhất để controller không tự diễn giải phòng ban bằng chuỗi tên.

Business trip và payroll snapshot có schema tenant nhưng chưa có domain API hoàn chỉnh; đây là phase riêng.

## 5. Sequence Diagram

```mermaid
sequenceDiagram
    participant Client
    participant Auth as JWT/Auth
    participant Scope as DataScopeService
    participant Controller
    participant Repo as Scoped Repository
    participant DB as MySQL
    Client->>Auth: Gửi access token
    Auth->>Controller: Principal hiện tại
    Controller->>Scope: currentTenantId(), visibleUserIds()
    Scope->>DB: Tính phòng/chi nhánh được quản lý
    DB-->>Scope: Tập user thuộc scope
    Controller->>Scope: canAccessUser(targetUserId)
    Scope-->>Controller: Cho phép / từ chối
    Controller->>Repo: Query tenant_id + user_id IN scope
    Repo->>DB: SELECT/UPDATE có điều kiện tenant và scope
    DB-->>Repo: Dữ liệu hợp lệ
    Repo-->>Client: Response không vượt scope
```

## Verification

- `mvn -q -DskipTests compile` tại `core-backend/` pass.
- Đã bổ sung tenant/scope cho schedule, remote check-in, manual checkout, shift và payroll/report.
- Cần chạy smoke matrix sau khi rebuild container: employee self, department manager direct department, branch leader subtree.

## Pending

- Business trip, payroll period/snapshot và audit search cần domain API/repository riêng.
