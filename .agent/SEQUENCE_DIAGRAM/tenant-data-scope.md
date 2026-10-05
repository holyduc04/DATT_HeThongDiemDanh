# Tenant data scope

```mermaid
sequenceDiagram
    participant Client as Client
    participant Auth as JWT Authentication
    participant Scope as DataScopeService
    participant Service as Domain Service
    participant Repository as Scoped Repository
    participant DB as MySQL
    Client->>Auth: Gửi access token
    Auth->>Scope: Current user + tenant
    Scope->>DB: Tính cây phòng ban/chi nhánh được quản lý
    DB-->>Scope: visibleUserIds / visibleUnitIds
    Scope->>Service: AccessScope
    Service->>Repository: Query có tenant + scope
    Repository->>DB: SELECT giới hạn dữ liệu
    DB-->>Repository: Dữ liệu hợp lệ
    Repository-->>Client: Response không vượt scope
```

