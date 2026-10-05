# Architecture Base

Khung tài liệu kết hợp arc42 (context/constraints/decisions) và C4 (context/container/component). Tham khảo [arc42](https://docs.arc42.org/) và [C4 model](https://c4model.com/diagrams).

## 1. System context

```mermaid
flowchart LR
    User[Nhân viên / Quản lý / Admin]
    FE[React Frontend]
    BE[Spring Boot Core Backend]
    AI[Flask AI Face Service]
    DB[(MySQL 8)]
    User --> FE
    FE --> BE
    BE --> DB
    BE --> AI
```

## 2. Container responsibilities

| Container | Trách nhiệm | Boundary |
|---|---|---|
| React Frontend | UI, route guard, form, API consumption, display mapping | Không quyết định quyền bảo mật |
| Core Backend | Auth, RBAC, nghiệp vụ, transaction, audit | Source of truth nghiệp vụ |
| AI Face Service | Face encoding, match, anti-spoof/liveness | Không sở hữu nghiệp vụ chấm công |
| MySQL | Persistence và integrity constraint | Không truy cập trực tiếp từ FE/AI |

## 3. Architecture decision record

Mỗi quyết định quan trọng ghi theo mẫu:

```markdown
## ADR-NNN: Tên quyết định
### Status: Proposed | Accepted | Superseded
### Context
### Decision
### Alternatives
### Rationale
### Consequences
### Security/operational impact
```

## 4. Tài liệu liên quan

- [database.md](database.md): schema, ownership, migration, data lifecycle.
- [modules.md](modules.md): module boundaries và trách nhiệm.
- `.agent/SEQUENCE_DIAGRAM/README.md`: luồng runtime.
