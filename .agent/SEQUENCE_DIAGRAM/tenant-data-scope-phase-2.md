# Sequence Diagram - Multi-tenant Phase 2

```mermaid
sequenceDiagram
    participant U as User/Frontend
    participant A as JWT Filter
    participant C as Controller
    participant S as DataScopeService
    participant R as Tenant Scoped Repository
    participant DB as MySQL
    U->>A: Request + Bearer token
    A->>C: Authenticated principal
    C->>S: Đọc tenant membership trong token và visibleMembershipIds
    S->>DB: Read manager assignment and unit hierarchy
    DB-->>S: Direct department or branch subtree
    S-->>C: Scope decision
    alt Target outside scope
        C-->>U: 403 Forbidden
    else Target inside scope
        C->>R: Query theo tenant của resource và scoped membership IDs
        R->>DB: Execute bounded query/update
        DB-->>R: Tenant-scoped result
        R-->>C: Result
        C-->>U: Response
    end
```

Phạm vi: schedule, remote check-in, manual checkout, shifts và report/payroll.
