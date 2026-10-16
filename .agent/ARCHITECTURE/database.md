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

## 3. Baseline identity và tenant boundary đích

- `accounts` giữ email/password/lifecycle toàn cục; `tenant_memberships` giữ account–tenant–department, trạng thái nhân sự và permission revision.
- Một account có thể có nhiều membership; token chọn đúng một membership. Mọi dữ liệu nhân sự/nghiệp vụ FK theo `(tenant_id, membership_id)`.
- `departments.tenant_id` và composite FK với branch/membership ép cùng doanh nghiệp. Không dùng `users` legacy làm đồng thời credential, nhân sự và ranh giới tenant.
- `employment_assignments` là lịch sử điều chuyển; membership giữ pointer tới assignment/phòng hiện tại. Chuyển tenant là đóng membership cũ và tạo membership mới.
- Payroll REGULAR luôn settlement cấp tenant; pay_period canonical và generated regular-period key chặn hai run REGULAR cùng kỳ. Bảng công có timesheet_revisions; điều chuyển liên chi nhánh được phân bổ bằng payroll_line_allocations, không tạo run chi nhánh. Thanh toán baseline là một obligation–một item hold, không dùng reservation từng phần.
- Payroll revision có approved_key generated + UNIQUE tenant/key, nên mỗi run chỉ một bản APPROVED/PAID; run có obligation không được VOID. Obligation amount/currency khớp line.net bằng composite FK; item/order/obligation cùng revision và tổng item được kiểm khi ký.
- Approval subject revision giữ SoD profile duy nhất; participant/stage/decision dùng FK composite, strict_key và source_grant_id. Grant role/direct kiểm allowed scope ở permission level, role level và provenance từ approval item/source.
- Membership profile giữ PII theo tenant; employment spells giữ lịch sử đợt làm việc. PII và tài khoản ngân hàng có ciphertext, key_id và blind index; payroll chỉ dùng bank revision VERIFIED.

Chi tiết ERD, invariant và cơ chế MySQL: [impl/04-database-design.md](../../impl/04-database-design.md), [impl/10-data-integrity-and-mysql.md](../../impl/10-data-integrity-and-mysql.md).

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

- [ ] Tên migration tăng tuần tự, mô tả rõ.
- [ ] Có precondition và backward compatibility nếu deploy rolling.
- [ ] Không xóa dữ liệu production không có backup/approval.
- [ ] Cập nhật entity/DTO/repository/service.
- [ ] Cập nhật OpenAPI nếu schema đi ra API.
- [ ] Test migration trên database sạch và database nâng cấp.
- [ ] Backfill accounts/memberships, kiểm email trùng và đối chiếu composite FK trước khi tắt write vào users legacy.
- [ ] Phân loại user thiếu department, lịch sử tái tuyển dụng, mã nhân viên trùng và PII về membership profile trước khi đặt FK/UNIQUE.
