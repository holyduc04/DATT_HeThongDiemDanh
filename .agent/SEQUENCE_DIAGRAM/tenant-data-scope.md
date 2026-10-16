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
    Auth->>Scope: Account + membership + tenant đã ký trong token
    Scope->>DB: Tính cây phòng ban/chi nhánh được quản lý
    DB-->>Scope: visibleMembershipIds / visibleUnitIds
    Scope->>Service: AccessScope
    Service->>Repository: Query theo tenant suy ra của actor/tài nguyên + scope
    Repository->>DB: SELECT giới hạn dữ liệu
    DB-->>Repository: Dữ liệu hợp lệ
    Repository-->>Client: Response không vượt scope
```
