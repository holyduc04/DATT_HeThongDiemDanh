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

## 3. Baseline một doanh nghiệp và phạm vi đơn vị

- Hệ thống vận hành cho **một doanh nghiệp duy nhất** có nhiều chi nhánh (`branches`) và cây phòng ban phân cấp (`departments` với `branch_id`, `parent_id`, `manager_id`, `domain`).
- `users` là bảng định danh nhân sự cốt lõi gắn với phòng ban/chi nhánh và chức danh (`job_titles`); phân quyền runtime dựa trên `permission_grants` hiệu lực theo phạm vi (`SELF`, `DEPT_DIRECT`, `UNIT_TREE`, toàn doanh nghiệp).
- `departments.domain` kết hợp `domain_permissions` ánh xạ miền chuyên môn của phòng ban (`GENERAL`, `HR`, `PAYROLL`, `TECH`, `BUSINESS`) tới tập quyền nghiệp vụ tương ứng.
- Nghiệp vụ phép năm tách riêng ở bảng `annual_leave_periods` theo từng năm (`leave_year`), không lưu `leaveBalance` trên `users`.
- Bảng công (`timesheets`) và bảng lương (`payroll_runs` / phiên bản) hỗ trợ kiểm soát phê duyệt đa bước (Maker/Checker/Approver) và đối chiếu lệnh chi.

## 4. Data flow biometric

```mermaid
flowchart LR
    FE[Camera on FE] --> BE[Core Backend]
    BE --> AI[AI Face Service]
    AI --> BE
    BE --> DB[(MySQL)]
    BE --> Storage[Image/Object Storage if configured]
```

Không đưa face encoding/ảnh vào log. Dữ liệu lưu trữ phải có access control, retention và cleanup policy.

## 5. Migration checklist

- [ ] Tên migration Flyway tăng tuần tự (`V{N}__...sql`), mô tả rõ.
- [ ] Có precondition và backward compatibility nếu deploy rolling.
- [ ] Không xóa dữ liệu production không có backup/approval.
- [ ] Cập nhật entity/DTO/repository/service.
- [ ] Cập nhật OpenAPI nếu schema đi ra API.
- [ ] Test migration trên database sạch và database nâng cấp.
