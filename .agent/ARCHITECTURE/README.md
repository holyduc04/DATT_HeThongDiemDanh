# Architecture

Tài liệu kiến trúc chuyên cho câu hỏi về boundary, module và dữ liệu. Đọc phần liên quan; implementation và config hiện hành là nguồn xác minh cuối cùng.

## System context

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

Backend thực thi nghiệp vụ và quyền; frontend trình bày/gọi API; AI service xử lý khuôn mặt; MySQL lưu dữ liệu nghiệp vụ. Xác minh lại boundary với code/config khi sửa kiến trúc.

## Ghi quyết định kiến trúc

Quyết định dài hạn được ghi ở memory theo miền. Dùng cấu trúc sau khi cần lưu ADR riêng:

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

- [modules.md](modules.md): ownership và trách nhiệm giữa backend, frontend, AI service.
- [database.md](database.md): nhóm dữ liệu, boundary tenant, integrity và migration.
- [Sơ đồ luồng runtime](../SEQUENCE_DIAGRAM/README.md): danh mục sequence diagram và quy tắc cập nhật.
- Quyết định lâu dài theo miền nằm trong `memory/`; hồ sơ milestone chỉ dùng khi task thuộc milestone.
