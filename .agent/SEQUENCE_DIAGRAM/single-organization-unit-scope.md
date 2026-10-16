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

`tenant_id` không được nhận từ client và không dùng để chọn doanh nghiệp. Nó chỉ là khóa tương thích cho một doanh nghiệp vận hành duy nhất.
