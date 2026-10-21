# Phạm vi dữ liệu một doanh nghiệp, nhiều đơn vị

```mermaid
sequenceDiagram
    actor User as Người dùng
    participant API as Backend API
    participant Auth as Xác thực
    participant Scope as DataScopeService
    participant Org as Cơ cấu đơn vị
    participant DB as MySQL

    User->>API: Yêu cầu dữ liệu nghiệp vụ
    API->>Auth: Xác thực danh tính
    Auth-->>API: Người dùng hiện tại
    API->>Scope: Tính phạm vi SELF / phòng trực tiếp / cây đơn vị
    Scope->>Org: Đọc quan hệ quản lý và đơn vị được giao
    Org-->>Scope: Tập người dùng/đơn vị được phép
    Scope-->>API: Predicate phạm vi
    API->>DB: Query dữ liệu + predicate phạm vi
    DB-->>API: Dữ liệu trong phạm vi
    API-->>User: Kết quả
```

Client không gửi mã tenant. Sau khi áp V31, schema không còn bảng `tenants` hoặc cột `tenant_id`; phạm vi dữ liệu được xác định từ danh tính, permission grant và cơ cấu đơn vị.

## Giám sát hệ thống sau khi gỡ Super Admin

```mermaid
sequenceDiagram
    actor Admin as Admin doanh nghiệp
    participant UI as Frontend
    participant Auth as Xác thực và SecurityConfig
    participant Monitor as SystemMonitoringController
    participant DB as MySQL

    Admin->>UI: Mở Giám sát hệ thống
    UI->>UI: Kiểm permission system:config
    UI->>Auth: GET /api/v1/system/monitoring/health và /metrics
    Auth->>Auth: Kiểm token và system:config
    alt Có quyền
        Auth->>Monitor: Chuyển yêu cầu
        Monitor->>DB: Đọc chỉ số nhân sự và chấm công
        DB-->>Monitor: Chỉ số một doanh nghiệp
        Monitor-->>UI: Dữ liệu giám sát
        UI-->>Admin: Hiển thị trạng thái hệ thống
    else Thiếu quyền hoặc token Super Admin cũ
        Auth-->>UI: 403 hoặc 401
    end
    Admin->>Auth: Gọi API /api/v1/system/tenants cũ
    Auth-->>Admin: 403 (đã ngừng phục vụ)
```

Tài khoản nền tảng lịch sử ở trạng thái `INACTIVE`, role nền tảng đã gỡ khỏi bảng phân quyền. V31 xóa bảng `tenants` sau khi gỡ các khóa ngoại phụ thuộc; bản ghi user lịch sử vẫn được giữ.
