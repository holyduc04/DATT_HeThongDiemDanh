# Database Architecture

## 1. Nguyên tắc

- MySQL 8 là nguồn dữ liệu nghiệp vụ chính.
- Schema thay đổi phải có migration versioned, rollback/recovery plan và changelog.
- Foreign key, unique constraint, status và audit fields phải được mô tả khi thêm bảng.
- Không lưu raw biometric data nếu không cần cho nghiệp vụ.

## 2. Nhóm dữ liệu hiện có

| Nhóm | Dữ liệu điển hình | Owner |
|---|---|---|
| Identity/RBAC | users, roles/job titles, departments, branches | Core Backend |
| Work planning | shifts, schedules | Core Backend |
| Attendance | attendance records, snapshots/reference paths | Core Backend + AI result |
| Requests | leaves, shift changes, corrections, approvals | Core Backend |
| Payroll/report | payroll output, aggregate reports | Core Backend |
| Configuration | metadata, holidays, leave policies | Admin metadata |
| Audit | audit logs | Core Backend |

## 3. Data flow biometric

```mermaid
flowchart LR
    FE[Camera on FE] --> BE[Core Backend]
    BE --> AI[AI Face Service]
    AI --> BE
    BE --> DB[(MySQL)]
    BE --> Storage[Image/Object Storage if configured]
```

Không đưa face encoding/ảnh vào log. Dữ liệu lưu trữ phải có access control, retention và cleanup policy.

## 4. Migration checklist

- [ ] Tên migration tăng tuần tự, mô tả rõ.
- [ ] Có precondition và backward compatibility nếu deploy rolling.
- [ ] Không xóa dữ liệu production không có backup/approval.
- [ ] Cập nhật entity/DTO/repository/service.
- [ ] Cập nhật OpenAPI nếu schema đi ra API.
- [ ] Test migration trên database sạch và database nâng cấp.
