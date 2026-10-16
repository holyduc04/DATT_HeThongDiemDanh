# 02. Kiến trúc hệ thống mục tiêu

## 1. Mô hình triển khai

Đề xuất modular monolith vì dữ liệu nhân sự, đơn từ, công và lương có quan hệ chặt chẽ và cùng MySQL. Tách microservice ngay sẽ thêm chi phí nhất quán mà repo chưa cần. AI tiếp tục là dịch vụ riêng vì phụ thuộc Python/model và tài nguyên tính toán khác Java. Frontend không trực tiếp gọi AI hay DB.

```mermaid
flowchart TB
  ESS[React ESS] --> HTTP[Backend HTTP Interface]
  Admin[React quản trị tenant] --> HTTP
  Platform[React nền tảng] --> HTTP
  HTTP --> Identity[Identity và Authorization]
  HTTP --> App[Application commands và queries]
  App --> Org[Tổ chức và Nhân sự]
  App --> Time[Ca và Chấm công]
  App --> Workflow[Đơn từ và Phê duyệt]
  App --> Sheet[Bảng công]
  App --> Pay[Lương và Thanh toán]
  App --> SaaS[Quản trị nền tảng]
  App --> Audit[Audit và thông báo]
  Org --> DB[(MySQL)]
  Time --> DB
  Workflow --> DB
  Sheet --> DB
  Pay --> DB
  Identity --> DB
  SaaS --> DB
  Audit --> DB
  Time --> AI[Flask AI Adapter]
  App --> Files[File access Module]
  Files --> Store[(MinIO hoặc storage hiện có)]
  Pay --> Export[UNC export Adapter]
  Pay -. Giai đoạn tùy chọn .-> Bank[Bank Adapter]
```

Các mũi tên thể hiện phụ thuộc, không tự tạo quyền đọc. Authorization áp dụng mọi command/query; platform chỉ dùng dữ liệu tenant directory và sức khỏe hạ tầng, không gọi nghiệp vụ payroll/attendance.

## 2. Module, Interface, trách nhiệm

Tên Interface dưới đây là thiết kế nội bộ, không phải endpoint đã tồn tại.

| Module đích | Interface và invariant chính | Nguồn hiện có / thay đổi |
| --- | --- | --- |
| Identity | `authenticate`, `selectMembership`, `resolveActor`, `changeAccountStatus`; `accounts` giữ danh tính, `tenant_memberships` giữ tenant/phòng/quyền. Token chọn đúng một membership | JwtAuthenticationFilter, AuthenticatedUserService, User legacy; không tin tenant/membership từ request |
| Authorization | `authorize(actor, action, resource)`, `scopeForQuery(actor, action)`, `projectFields`; deny khi thiếu quyền/scope hoặc invariant | Thay cách dùng RbacService/DataScopeService; không trả danh sách mọi user ID cho mọi query |
| Organization | `proposeStructure`, `approveStructure`, `configureLocation`; không trộn thay cơ cấu với cấu hình GPS | BranchService, DepartmentService, JobTitleService; lưu revision được phê duyệt |
| Personnel | `onboard`, `updateProfile`, `proposeSalary`, `approveSalary`, `verifyFace`; không cho update hành chính đổi quyền/lương | AdminController phân tách use case, không bind trực tiếp User entity |
| Scheduling | `assignSchedule`, `proposeSwap`, `acceptSwap`, `approveSwap`; cả hai người/lịch cùng tenant, scope đúng | ScheduleController, AsyncScheduleBatchWriter, ShiftQuotaService; quyền chốt ở command owner |
| Attendance | `checkIn`, `checkOut`, `approveRemote`; chỉ actor SELF chấm công, lưu event và kết quả AI | AttendanceService, State Pattern hiện có; AI không tự ghi công |
| Requests | `submit`, `withdraw`, `decide`; permission theo loại đơn, cấm tự duyệt, hồ sơ đã xử lý không sửa trực tiếp | LeaveController, CorrectionController; giữ typed payload riêng, không workflow engine đa năng |
| Timesheet | `confirmDepartment`, `rejectDepartment`, `lockPeriod`, `reopenPeriod`; owner duy nhất trạng thái khóa công | Module mới, gom attendance/leave/correction đã duyệt thành bản công theo revision |
| Payroll | `calculate`, `verify`, `reject`, `approve`, `createAdjustment`; owner revision số liệu và SoD | Tách tính toán/khóa/export trong ReportService; công thức chỉ từ policy được duyệt |
| Disbursement | `create`, `sign`, `exportApproved`, `reconcile`; snapshot người nhận, nguồn tiền, quyền ký độc lập | Tách DigitalSignatureService thành signing Adapter và lệnh chi; không equate SIGNED với PAID |
| Platform | `createTenant`, `readTenants`, `changeTenantStatus`, `assignInitialAdmin`, `monitor` | TenantManagementService, SystemMonitoringService; không impersonate tenant mặc định |
| Audit/File/Notification | Audit append-only theo mục đích; tải file cần resource authorization; thông báo chỉ gửi người được phép | AuditLogService, FileStorageService, WebSocket; không gửi embedding/STK trong event phổ thông |
| Reporting | Query read model theo permission từng loại, không thay đổi trạng thái | ReportController; không gọi hàm unscoped hoặc lọc dữ liệu tài chính ở FE |

## 3. Tổ chức mã đề xuất

Giữ root package `com.attendance`; chuyển dần từng lát cắt, không big-bang rename:

```text
com.attendance
  identity/      application, domain, infrastructure, web
  authorization/ policy, grant, scope, projection
  organization/  branches, departments, jobtitles, proposals
  personnel/     profile, employment, contract, faceenrollment
  timekeeping/   scheduling, attendance, requests, timesheet
  payroll/       calculation, review, snapshots
  payment/       orders, obligations, signing, reconciliation
  platform/      tenants, monitoring
  shared/        audit, files, errors, clock, outbox
```

Chỉ tạo Interface/Adapter ở seam có biến thiên thực: AI, file storage, chữ ký, ngân hàng. Không tạo interface cho mỗi entity/service chỉ để tăng số lớp. Domain không biết HttpServletRequest, JPA session hay React; application chịu trách nhiệm authorize và transaction cho command.

## 4. Luồng xử lý chung và trách nhiệm

1. HTTP Interface validate schema, lấy account và membership từ token; tenant lấy từ membership đã ký, không nhận actor/tenant/membership đáng tin từ payload.
2. Application tải resource đúng tenant, yêu cầu Authorization quyết định action + target scope + field + invariant.
3. Domain kiểm trạng thái/revision, áp dụng thay đổi; DB commit trạng thái, lịch sử và audit trong cùng đơn vị công việc.
4. I/O AI có thể thực hiện trước transaction ngắn; kết quả phải gắn đúng ảnh/user/request, kiểm lại trạng thái trước ghi.
5. Side effect sau commit (thông báo/upload nền/export job) có outbox/record công việc khi cần retry; không coi gọi mạng thành công là bằng chứng DB đã commit.
6. Response dùng projection/DTO tối thiểu và allowed actions cho resource. FE chỉ trình bày, không tự suy ra quyền.

## 5. Lý do và đánh đổi

- Authorization tập trung tạo **Depth**: caller không phải biết grant đa nguồn, cây tổ chức và ngoại lệ chủ sở hữu; test được qua cùng Interface.
- Quan hệ phòng/chi nhánh hiện tại được giữ, không ép chuyển toàn bộ sang mô hình tổ chức mới. `UNIT_TREE` dùng target có loại rõ ràng và cây cha; không so tên hay level chức danh.
- Ban đầu kiểm quyền hiện hành từ DB cho mỗi request/command quan trọng, không bắt buộc Redis. Thêm cache chỉ sau khi đo, với hợp đồng thu hồi rõ; không thay đổi nghĩa quyền.
- Dữ liệu lương đã duyệt có revision và bản chụp: tốn dung lượng nhưng tránh sửa lùi và tái tính theo hợp đồng mới.
- Monolith dễ giữ giao dịch công/lương, nhưng cần kiểm phụ thuộc Module; không cho controller gọi repository của mọi domain tùy ý.

## 6. Yêu cầu phi chức năng và vận hành

- Fail closed khi không xác định tenant/quyền/target; không fallback một role ít quyền nhưng vẫn thực thi command sai loại.
- Pagination cho danh sách; scope chuyển thành predicate SQL có index tenant trước. Cấm load toàn tenant rồi stream lọc để thực thi quyền.
- Timestamp kỹ thuật UTC, ngày công theo timezone tenant (mặc định cấu hình hiện tại cần xác minh); ca qua đêm gắn work_date của ca, không ngày calendar của checkout.
- Lưu tiền VND bằng số nguyên/BigDecimal với quy tắc làm tròn phiên bản hóa; không dùng double cho tiền. Không tự chốt thuế/phạt/hệ số pháp lý trong hồ sơ này.
- Audit không chứa password/OTP/raw secret/embedding; không ghi cả hash của password/OTP. Bí mật kỹ thuật chỉ ghi định danh/phiên bản cần thiết, không payload bí mật. Metrics chỉ aggregate kỹ thuật, không cho platform đọc payload nghiệp vụ.
- Backup DB và storage có phục hồi thử; không tự đặt SLA/RPO/RTO khi chưa đo/chốt quy mô.
- Hệ thống ở chế độ UNC xuất file trước; ngân hàng tự động là Adapter có điều kiện, không phải chức năng được tuyên bố đã có.
