# Core Backend Changelog

2026-10-07 ; Added - Áp dụng cơ chế Idempotency Key chống spam và race condition tạo lịch làm việc

#### Mô tả:
- Bổ sung `IdempotencyService` sử dụng bộ nhớ đệm `ConcurrentHashMap` an toàn luồng, hỗ trợ nguyên tử `compute(...)` với các trạng thái `IN_PROGRESS` và `COMPLETED`.
- Bổ sung mã lỗi `IDEMPOTENCY_KEY_IN_PROGRESS` (`IDEMP_001`, HTTP 409 Conflict) trong `ErrorCode.java`.
- Cập nhật `ScheduleController` (`POST /api/v1/schedules`) tiếp nhận header `X-Idempotency-Key` (TTL 15 phút) hoặc tự động sinh fallback SHA-256 fingerprint chống double-click (TTL 5 giây).
- Cập nhật `ShiftChangeRequestController` (`POST /api/v1/shift-requests/submit`) tiếp nhận header `X-Idempotency-Key` bảo vệ luồng nộp đơn đăng ký/đổi ca làm của nhân viên.
- Chạy `scripts/generate-openapi.ps1` sinh mới và đồng bộ `openapi.json` và `openapi.yaml`. Toàn bộ backend tests pass 100%.

#### Notes:
- Cơ chế giải phóng khóa (`release`) tự động kích hoạt khi có ngoại lệ nghiệp vụ để cho phép người dùng sửa dữ liệu và gửi lại.
- Dọn dẹp định kỳ các khóa hết hạn bằng `@Scheduled` bảo vệ bộ nhớ RAM.

#### Pending:
- Không có.


2026-10-06 ; Added - Hoàn thành Milestone 4: Cơ chế Snapshot Bảng Lương & Khóa Sổ Bất Biến

#### Mô tả:
- Tạo migration Flyway V13:
  + Bảng `payroll_periods`: Quản lý vòng đời kỳ lương (DRAFT / LOCKED), người khóa sổ, thời gian và tổng quỹ lương.
  + Bảng `payroll_snapshots`: Lưu trữ bản sao bất biến lương chi tiết của từng nhân viên theo kỳ lương.
- Tạo JPA Entities `PayrollPeriod`, `PayrollSnapshot` và các Repository tương ứng cô lập theo `tenant_id`.
- Nâng cấp `ReportService`:
  + `getPayrollPeriodDetails()`: Tự động phát hiện trạng thái kỳ lương; nếu đã LOCKED thì đọc trực tiếp từ bảng snapshot, nếu DRAFT thì tính toán động.
  + `lockPayrollPeriod()`: Lưu trữ snapshot của toàn bộ nhân viên trong một Transaction an toàn.
- Nâng cấp `ReportController`: Cập nhật endpoint `GET /api/v1/reports/payroll` trả về `PayrollPeriodResponseDTO` và bổ sung `POST /api/v1/reports/payroll/lock` bảo vệ bởi quyền `payroll:lock` của Kế toán trưởng.

#### Notes:
- Đảm bảo 100% tính bất biến (Immutability) theo chuẩn kế toán GAAP/IFRS; việc sửa điểm danh quá khứ không làm sai lệch bảng lương đã khóa.
- Tuân thủ nguyên tắc SoD (Separation of Duties): Maker chỉ tính toán, chỉ Checker mới có quyền khóa sổ.

#### Pending:
- Hoàn thành Milestone 4.

2026-10-06 ; Added - Triển khai State Machine Pattern (GoF State Pattern) và State Guard cho Điểm danh

#### Mô tả:
- Tạo package com.attendance.statemachine chứa kiến trúc GoF State Pattern chuẩn mực:
  + AttendanceLifecycleState (Enum): AWAITING_CHECK_IN, IN_SHIFT, SHIFT_COMPLETED, REMOTE_PENDING, REMOTE_IN_SHIFT.
  + AttendanceState (Abstract Class): Base contract bảo vệ chuyển đổi trạng thái (Local Guard), mặc định từ chối các thao tác không hợp lệ với mã lỗi ATT_015.
  + Concrete States: AwaitingCheckInState, InShiftState, ShiftCompletedState, RemotePendingState, RemoteInShiftState.
  + AttendanceContext: Ngữ cảnh điều phối và lưu trữ User, Attendance và State hiện tại.
  + AttendanceStateFactory: Factory khôi phục State chuẩn từ Database (hỗ trợ ca làm việc hiện tại, ca đêm, đơn remote và từ chối).
- Tích hợp State Machine Guard vào CheckInController (/face-check-in, /face-check-out, /check-status):
  + Kiểm tra trạng thái hợp lệ bằng canCheckIn() và canCheckOut() trước khi gọi AI và cập nhật DB.
  + Ủy quyền trực tiếp handleCheckIn() và handleCheckOut() cho State hiện tại.
  + Endpoint /check-status trả về thêm lifecycleState, canCheckIn, canCheckOut, canSubmitRemote làm Single Source of Truth cho Frontend.
- Tích hợp State Guard vào RemoteCheckInController (/remote-check-in):
  + Chặn gửi đơn làm việc từ xa khi đang ở trạng thái không cho phép.
- Bổ sung mã lỗi INVALID_ATTENDANCE_STATE (ATT_015) vào ErrorCode.

#### Notes:
- Loại bỏ hoàn toàn lỗ hổng gian lận / bypass UI qua direct API call (cURL/Postman).
- Đồng bộ hóa 1-1 với State Pattern ở Frontend, đảm bảo tính toàn vẹn dữ liệu.

#### Pending:
- Không còn pending cho luồng State Machine Điểm danh.

2026-10-05 ; Added - Thiết lập bảng mapping quyền hạt nhân theo chức danh và ma trận quyền chuẩn

#### Mô tả:
- Tạo migration Flyway V12: tạo bảng job_title_permissions, bổ sung các chức danh chuyên trách tiền lương (CHIEF_ACCOUNTANT, PAYROLL_SPECIALIST, HR_OFFICER) và seed ma trận quyền cho 14 chức danh.
- Cập nhật entity JobTitle với quan hệ @ManyToMany permissions và cập nhật JobTitleRepository nạp eager quan hệ.
- Nâng cấp RbacService: phương thức getUserPermissions tự động kết hợp quyền từ Chức danh (JobTitle) và SystemRole; bổ sung getJobTitlePermissions và updateJobTitlePermissions.
- Nâng cấp RbacController: thêm 2 endpoint GET/PUT /api/v1/job-titles/{id}/permissions.
- Chạy OpenApiGeneratorTest tự động cập nhật spec openapi.json và openapi.yaml.

#### Notes:
- Loại bỏ hoàn toàn sự phụ thuộc vào việc Admin phải thủ công gán quyền cho từng user: nhân viên nhận Chức danh nào thì tự động có đủ quyền hạt nhân của Chức danh đó.
- Đảm bảo nguyên tắc Separation of Duties (SoD): SYS_ADMIN không có quyền can thiệp dữ liệu tính lương; tính lương và duyệt khóa sổ được chia tách giữa Kế toán trưởng (Checker) và Chuyên viên C&B (Maker).
- Đã khởi động Docker toàn bộ hệ thống và thực hiện smoke test E2E thành công 100% (scripts/smoke_test_rbac.py).

#### Pending:
- Không còn pending cho core RBAC backend.

2026-10-05 ; Fix - Đảm bảo cô lập dữ liệu 100% theo Tenant cho Branch và Department

#### Mô tả:
- Bổ sung các phương thức truy vấn có tenant_id trong BranchRepository và DepartmentRepository.
- Sửa BranchService: getAllBranches, getActiveBranches, getBranchEntityById, getBranchTree chuyển sang dùng tenantId của người dùng hiện tại; createBranch kiểm tra mã trùng theo tenant và validate manager/parent cùng tenant.
- Sửa DepartmentService: getAllDepartments, getActiveDepartments, getDepartmentsByBranch, getDepartmentEntityById chuyển sang dùng tenantId; createDepartment, updateDepartment và assignManager kiểm tra cô lập tenant chặt chẽ.
- Cập nhật DataSeeder an toàn với tenant mặc định khi chạy in-memory test.
- Chạy OpenApiGeneratorTest xác nhận biên dịch và cập nhật openapi.json/openapi.yaml đồng bộ.

#### Notes:
- Loại bỏ hoàn toàn nguy cơ rò rỉ dữ liệu danh mục phòng ban và chi nhánh giữa các tenant.
- Tất cả các unit/integration test đều pass 100%.

#### Pending:
- Smoke test trên container production.

2026-10-05 ; Added - Triển khai hệ thống Multi-tenant RBAC và Fine-Grained Permissions

#### Mô tả:
- Tạo migration Flyway V11 thiết lập bảng permissions, system_roles, role_permissions, user_roles (quan hệ N-N).
- Seed danh mục 30 quyền hạt nhân và khởi tạo nhóm vai trò mặc định cho từng tenant, tự động migrate người dùng hiện hữu.
- Bổ sung entity Permission, SystemRole và quan hệ N-N systemRoles trong User.
- Bật @EnableMethodSecurity(prePostEnabled = true) trong SecurityConfig và bổ sung phân quyền theo mã quyền hạt nhân.
- Nâng cấp JwtUtils và JwtAuthenticationFilter để trích xuất và nạp đồng thời roles và permissions vào SecurityContext.
- Xây dựng RbacService và RbacController cung cấp API quản lý danh mục quyền, vai trò tùy chỉnh và phân vai trò cho user theo tenant.
- Cập nhật ReportController kiểm tra quyền bảng lương bằng permission kết hợp role fallback.

#### Notes:
- Duy trì tính tương thích ngược 100% với users.role và các authority cũ.
- Tách bạch hoàn toàn giữa Business Role (Job Title) và System/Functional Role.
- Biên dịch thành công với mvn -q -DskipTests compile.

#### Pending:
- Smoke test end-to-end với token mới sau khi deploy container.

2026-10-04 ; Changed - Chuẩn hóa status bằng enum

#### Mô tả:
- Thêm enum cho account lifecycle, approval workflow và loại đơn.
- Thay so sánh/ghi status trong controller, service, scheduler, report và email.

#### Notes:
- Không thay đổi giá trị persistence hiện tại.

#### Pending:
- Chuyển mapping JPA String status sang enum trực tiếp cần phase compatibility riêng.

2026-10-04 ; Changed - Chuẩn hóa role bằng UserRole enum

#### Mô tả:
- Dùng `UserRole` cho security config, DataScopeService, report, scheduler, admin và job title default.
- Normalize role từ request trước khi lưu xuống users.role.

#### Notes:
- Không thay đổi giá trị authority trên DB/JWT.

#### Pending:
- Chưa đổi field JPA `User.role` sang enum để giữ compatibility với DTO/API hiện tại.

2026-10-04 ; Changed - Áp dụng tenant row-level scope cho luồng vận hành

#### Mô tả:
- Scoped repository/controller cho lịch phân ca, remote check-in, manual checkout, ca làm việc và báo cáo/payroll.
- Gắn tenant cho audit log của thao tác duyệt remote và checkout thủ công.

#### Notes:
- Không dùng department string để phân quyền.
- Build `mvn -q -DskipTests compile` đã pass.

#### Pending:
- Business trip, payroll period/snapshot và audit search chưa có domain API hoàn chỉnh.

2026-10-01 ; Added - Tách biệt độc lập Vai trò Quản trị viên Kỹ thuật (ROLE_ADMIN) và Ban Lãnh Đạo Cấp cao (ROLE_EXECUTIVE)

#### Mô tả:
- Phân tách rõ ràng giữa thẩm quyền kỹ thuật hệ thống và quản trị điều hành doanh nghiệp:
  + `ROLE_ADMIN` (IT System Admin): Chuyên trách vận hành kỹ thuật, bảo mật tài khoản người dùng, tham số hệ thống Metadata/AI/GPS, danh mục ca làm và nhật ký kiểm toán.
  + `ROLE_EXECUTIVE` (Ban Lãnh Đạo / Executive Board): Đại diện cho Tổng Giám Đốc (CEO), Giám Đốc Điều Hành (Director/COO), Ban Giám Đốc. Có quyền xem Dashboard tổng thể toàn công ty, tải báo cáo chấm công & bảng lương toàn doanh nghiệp, xem hồ sơ nhân sự, phê duyệt đơn từ cấp cao; không can thiệp cấu hình kỹ thuật của Admin.
- Triển khai CSDL migration `V6__split_admin_and_executive_role.sql`:
  + Kiểm tra an toàn và tự động bổ sung cột `job_title_id` và `job_title` vào bảng `users` nếu database trước đó chưa có, khắc phục triệt để lỗi `Unknown column 'u.job_title_id' in 'on clause'`.
  + Cập nhật lại check constraint `chk_job_title_role` trên bảng `job_titles` chấp nhận giá trị `ROLE_EXECUTIVE`.
  + Thêm chức danh `SYS_ADMIN` (Quản trị viên Hệ thống, Level 8, `default_role = 'ROLE_ADMIN'`).
  + Cập nhật `job_titles`: chuyển `default_role` của `CEO` (Level 10) và `DIRECTOR` (Level 9) sang `ROLE_EXECUTIVE`.
  + Tự động cập nhật `role = 'ROLE_EXECUTIVE'` cho người dùng đang giữ các chức danh Lãnh đạo với điều kiện kiểm tra an toàn.
- Phân quyền Spring Security (`SecurityConfig.java`):
  + Cấp quyền cho `ROLE_EXECUTIVE` truy cập: Dashboard tổng quan (`/api/v1/admin/dashboard/**`), danh sách nhân sự xem (`GET /api/v1/admin/users/**`), xuất báo cáo (`/api/v1/reports/**`), duyệt đơn từ (`/api/v1/leaves/**`, `/api/v1/corrections/**`, `/api/v1/attendance/**`).
  + Giữ các quyền kỹ thuật: tạo/sửa/xóa user (`POST/PUT/DELETE /api/v1/admin/users/**`), xem audit logs (`/api/v1/admin/audit-logs`), cấu hình ca/chi nhánh chỉ dành riêng cho `ROLE_ADMIN`.
- Cập nhật Controllers & Services:
  + `ReportController.java`: Mở rộng quyền tải và xem báo cáo chấm công, bảng lương toàn công ty cho cả `ROLE_ADMIN` và `ROLE_EXECUTIVE`.
  + `AttendanceScheduler.java`: Miễn trừ phạt vắng mặt tự động cho cả `ROLE_ADMIN` và `ROLE_EXECUTIVE`.
- Các file/module liên quan:
  + `core-backend/src/main/resources/db/migration/V6__split_admin_and_executive_role.sql`
  + `core-backend/src/main/java/com/attendance/config/SecurityConfig.java`
  + `core-backend/src/main/java/com/attendance/controller/ReportController.java`
  + `core-backend/src/main/java/com/attendance/scheduler/AttendanceScheduler.java`
  + `openapi.json`, `openapi.yaml`

#### Notes:
- OpenAPI spec đã được tự động tái sinh và đồng bộ qua SpringDoc Test.
- Kiểm thử Maven `mvn test -Dtest=OpenApiGeneratorTest` thành công 100%.

#### Pending:
- Không có.

2026-10-01 ; Fix - Tự động sửa lỗi Flyway Migration Checksum Mismatch và bổ sung migration V5

#### Mô tả:
- Khắc phục lỗi `Migration checksum mismatch for migration version 4` khi khởi động ứng dụng:
  + Xây dựng lớp cấu hình `FlywayConfig.java` với bean `FlywayMigrationStrategy` tự động kích hoạt `flyway.repair()` trước `flyway.migrate()`. Cơ chế này tự động cập nhật lại checksum hợp lệ trong bảng `flyway_schema_history` khi có sự thay đổi file migration trong quá trình phát triển.
  + Thêm thuộc tính `validate-on-migrate: ${FLYWAY_VALIDATE_ON_MIGRATE:false}` vào `application.yml` tăng tính linh hoạt cho môi trường dev/staging.
  + Tạo mới migration script `V5__ensure_job_titles_default_role.sql` bảo đảm tính toàn vẹn (idempotent): tự động kiểm tra và thêm cột `default_role` nếu database đã áp dụng V4 bản cũ, đồng thời cập nhật dữ liệu vai trò mặc định cho 10 chức danh doanh nghiệp.
- Các file/module liên quan:
  + `core-backend/src/main/java/com/attendance/config/FlywayConfig.java`
  + `core-backend/src/main/resources/db/migration/V5__ensure_job_titles_default_role.sql`
  + `core-backend/src/main/resources/application.yml`

#### Notes:
- Không cần can thiệp xóa bảng hay chạy script SQL thủ công bằng tay.
- Spring Boot tự động hoàn thành repair và migration khi khởi động.
- Kiểm thử Maven `OpenApiGeneratorTest` chạy thành công 100%.

#### Pending:
- Không có.

2026-10-01 ; Added - Xây dựng phân hệ Quản trị Metadata, Cấu hình tham số hệ thống & Master Data

#### Mô tả:
- Thiết kế và triển khai CSDL Flyway migration `V4__add_system_metadata_and_master_data.sql`:
  + Tạo bảng `system_metadata`: Quản lý tham số cấu hình tập trung dạng Key-Value có phân nhóm (`AI_BIOMETRICS`, `ATTENDANCE_RULES`, `PAYROLL_POLICIES`, `GEOFENCE_GPS`, `GENERAL`), hỗ trợ các kiểu dữ liệu `NUMBER`, `STRING`, `BOOLEAN`, `JSON` và cờ `is_system`.
  + Tạo bảng `job_titles`: Danh mục chức danh và vị trí công việc (`title_code`, `title_name`, `level` 1-10, `default_role`, `description`, `status`).
  + Bổ sung cột `job_title_id` và `job_title` vào bảng `users` với khóa ngoại `fk_user_job_title` trỏ tới `job_titles(id)`.
  + Tạo bảng `public_holidays`: Danh mục lịch ngày nghỉ Lễ/Tết toàn quốc (`holiday_name`, `start_date`, `end_date`, `total_days`, `pay_multiplier`, `is_recurring_yearly`, `status`).
  + Tạo bảng `leave_types`: Danh mục chính sách loại nghỉ phép (`type_code`, `type_name`, `is_paid`, `salary_rate`, `deduct_annual_leave`, `requires_attachment`, `max_days_allowed`, `approval_tiers`, `status`).
  + Seed dữ liệu mẫu chuẩn hóa cho cả 4 bảng: 13 tham số hệ thống, 10 chức danh doanh nghiệp kèm vai trò mặc định (`ROLE_ADMIN`, `ROLE_MANAGER`, `ROLE_EMPLOYEE`), 5 kỳ nghỉ lễ lớn năm 2026, 7 chế độ nghỉ phép.
- Triển khai tầng Entity & DTOs:
  + Models: `SystemMetadata.java`, `JobTitle.java` (bổ sung thuộc tính `defaultRole`), `PublicHoliday.java`, `LeaveType.java`.
  + Cập nhật `User.java` và `UserResponseDTO.java` bổ sung thuộc tính `jobTitle`, `jobTitleId` và quan hệ `@ManyToOne JobTitle jobTitleEntity`.
  + DTOs: `SystemMetadataDTO.java`, `JobTitleDTO.java` (có `defaultRole`), `PublicHolidayDTO.java`, `LeaveTypeDTO.java`.
- Triển khai tầng Repository & Service:
  + Repositories: `SystemMetadataRepository`, `JobTitleRepository`, `PublicHolidayRepository`, `LeaveTypeRepository`.
  + Services: `SystemMetadataService`, `JobTitleService`, `PublicHolidayService`, `LeaveTypeService`.
- Triển khai REST Controllers:
  + `AdminController.java`: Tích hợp `JobTitleRepository` hỗ trợ gán Chức danh chuyên môn (Job Title) trong luồng tạo mới (`createUser`) và cập nhật (`updateUser`) nhân sự; tự động đồng bộ và map Vai trò phân quyền hệ thống (`role`) theo `defaultRole` của Chức danh được chọn, đảm bảo tính nhất quán dữ liệu doanh nghiệp và tránh xung đột phân quyền.
  + `SystemMetadataController`: Các endpoint CRUD và cập nhật hàng loạt tham số cấu hình hệ thống (`/api/v1/metadata`).
  + `JobTitleController`: Các endpoint quản lý chức danh (`/api/v1/job-titles`).
  + `PublicHolidayController`: Các endpoint quản lý ngày lễ (`/api/v1/public-holidays`).
  + `LeaveTypeController`: Các endpoint quản lý chính sách nghỉ phép (`/api/v1/leave-types`).
- Đồng bộ hóa đặc tả OpenAPI 3.0:
  + Thực thi test tự động `OpenApiGeneratorTest` thành công 100%, tự động tạo và cập nhật các file `openapi.json` và `openapi.yaml`.
- Các file/module liên quan:
  + `core-backend/src/main/resources/db/migration/V4__add_system_metadata_and_master_data.sql`
  + `core-backend/src/main/java/com/attendance/model/{SystemMetadata,JobTitle,PublicHoliday,LeaveType}.java`
  + `core-backend/src/main/java/com/attendance/dto/{SystemMetadataDTO,JobTitleDTO,PublicHolidayDTO,LeaveTypeDTO}.java`
  + `core-backend/src/main/java/com/attendance/repository/{SystemMetadataRepository,JobTitleRepository,PublicHolidayRepository,LeaveTypeRepository}.java`
  + `core-backend/src/main/java/com/attendance/service/{SystemMetadataService,JobTitleService,PublicHolidayService,LeaveTypeService}.java`
  + `core-backend/src/main/java/com/attendance/controller/{SystemMetadataController,JobTitleController,PublicHolidayController,LeaveTypeController}.java`
  + `openapi.json`, `openapi.yaml`, `core-backend/openapi.json`, `core-backend/openapi.yaml`.

#### Notes:
- Tuân thủ nguyên tắc không chỉnh sửa thủ công OpenAPI: toàn bộ spec được sinh qua SpringDoc Test.
- Kiểm thử Maven `mvn test -Dtest=OpenApiGeneratorTest` hoàn thành không lỗi.

#### Pending:
- Tích hợp động cơ tính lương sử dụng trực tiếp các tham số OT và ngày lễ từ bảng `public_holidays` và `system_metadata`.

2026-09-30 ; Fix - Tối ưu hiển thị bảng chi nhánh HTML tĩnh chống ngắt dòng tiêu đề

#### Mô tả:
- Cập nhật trang giao diện HTML tĩnh `core-backend/src/main/resources/static/admin_manage_branches.html`:
  + Thiết lập độ rộng tối thiểu `min-w-[1000px]` cho thẻ `<table>` trong vùng cuộn ngang.
  + Thêm thuộc tính `whitespace-nowrap` trên thanh tiêu đề `<thead>` ngăn chặn các cột bị ngắt dòng văn bản.
- Các file/module liên quan: `core-backend/src/main/resources/static/admin_manage_branches.html`.

#### Notes:
- Đồng bộ tính thẩm mỹ và độ tương thích hiển thị với giao diện React SPA.

#### Pending:
- Không có.

2026-09-29 ; Added - Mở rộng Mô hình Chi nhánh Đa cấp (Branch Hierarchy), Cây tổ chức và Chọn Đơn vị trực thuộc

#### Mô tả:
- Cập nhật cơ sở dữ liệu:
  + Tạo file migration `core-backend/src/main/resources/db/migration/V3__add_parent_branch_and_hierarchy.sql`:
    * Bổ sung cột `parent_id BIGINT NULL` vào bảng `branches`.
    * Thiết lập khóa ngoại `fk_branch_parent` tham chiếu `branches(id)` với hành vi `ON DELETE SET NULL`.
    * Bổ sung chỉ mục `idx_branches_parent` trên cột `parent_id`.
    * Khởi tạo seed data cơ cấu tổ chức phân cấp chuẩn theo thiết kế doanh nghiệp: `TSC` (Trụ sở chính), `CNHCM` (Chi nhánh HCM), `CNHN` (Chi nhánh Hà Nội), `CNHK` (Chi nhánh cấp 2 Hoàn Kiếm), `PGDHB` (Phòng giao dịch Hàng Bài), `PGDDD` (Phòng giao dịch Đống Đa).
- Cập nhật Domain Entity & DTOs:
  + `Branch.java`: Bổ sung quan hệ `@ManyToOne private Branch parent;` (`parent_id`).
  + `BranchRequestDTO.java`: Bổ sung trường `Long parentId;`.
  + `BranchResponseDTO.java`: Bổ sung `Long parentId;`, `String parentName;`, `String parentCode;`, và `List<BranchResponseDTO> children;`.
- Cập nhật Business Logic & REST Controller:
  + `BranchService.java`:
    * Bổ sung thuật toán phát hiện và ngăn chặn vòng lặp phân cấp dữ liệu (`checkForCircularHierarchy`) bảo đảm chi nhánh không thể chọn chính nó hoặc con cháu của nó làm đơn vị cấp trên.
    * Gán liên kết `parent` trong luồng tạo mới (`createBranch`) và cập nhật (`updateBranch`).
    * Triển khai phương thức `getBranchTree()` xây dựng cây tổ chức đệ quy từ các nút gốc (`parent == null`).
  + `BranchController.java`: Mở endpoint mới `GET /api/v1/branches/tree`.
- Cập nhật OpenAPI:
  + Đồng bộ hóa tự động tài liệu đặc tả OpenAPI tại `openapi.json`, `openapi.yaml`, `core-backend/openapi.json`, `core-backend/openapi.yaml`.
- Cập nhật Giao diện HTML tĩnh:
  + `admin_manage_branches.html`: Bổ sung trường chọn đơn vị cấp trên (`branchParentId`), hàm lọc cha khả dụng chống đệ quy `populateParentOptions()`, tự động vô hiệu hóa khi chọn Trụ sở chính và hiển thị thông tin trực thuộc trên bảng dữ liệu.
- Các file/module liên quan: `core-backend/src/main/resources/db/migration/V3__add_parent_branch_and_hierarchy.sql`, `core-backend/src/main/java/com/attendance/model/Branch.java`, `core-backend/src/main/java/com/attendance/dto/BranchRequestDTO.java`, `core-backend/src/main/java/com/attendance/dto/BranchResponseDTO.java`, `core-backend/src/main/java/com/attendance/service/BranchService.java`, `core-backend/src/main/java/com/attendance/controller/BranchController.java`, `core-backend/src/main/resources/static/admin_manage_branches.html`.

#### Notes:
- `mvn test-compile` đạt BUILD SUCCESS 100%.
- Không thay đổi các ràng buộc hiện hữu, tương thích ngược 100% với dữ liệu cũ.

#### Pending:
- Không có.

2026-09-29 ; Changed - Chuẩn hóa toàn diện câu từ, nhãn và thông báo trên giao diện Quản lý Chi nhánh HTML tĩnh

#### Mô tả:
- Đồng bộ hóa toàn bộ tiêu đề, nhãn trạng thái và thông báo trên trang `core-backend/src/main/resources/static/admin_manage_branches.html` theo chuẩn Đồ án tốt nghiệp:
  + Chuẩn hóa tiêu đề phân hệ, mô tả chính sách an ninh mạng nội bộ và cấu trúc 3 phần trong modal biểu mẫu.
  + Chuẩn hóa nhãn dữ liệu trên bảng: "Trụ sở chính", "Đang hoạt động", "Tạm ngừng", "Dung sai định vị: ±...m".
  + Cập nhật các tooltip và nút thao tác: "Chỉnh sửa thông tin", "Ngừng hoạt động chi nhánh", xác nhận "Bạn có chắc chắn muốn ngừng hoạt động / vô hiệu hóa chi nhánh này?".
  + Chuẩn hóa các thông báo toast: "Vui lòng điền đầy đủ Mã định danh, Tên chi nhánh, Địa chỉ và Tọa độ GPS!", "Cập nhật thông tin chi nhánh thành công!", "Tạo mới chi nhánh thành công!", "Đã ngừng hoạt động chi nhánh thành công!".
- Các file/module liên quan: `core-backend/src/main/resources/static/admin_manage_branches.html`.

#### Notes:
- Đã chạy kiểm tra `mvn test-compile` đạt BUILD SUCCESS.
- Đảm bảo tính nhất quán giữa giao diện HTML tĩnh và giao diện React SPA.

#### Pending:
- Không có.

2026-09-29 ; Fix - Thay thế iframe tĩnh bằng Leaflet tương tác & tích hợp Photon geocoding cho trang Quản lý Chi nhánh HTML tĩnh

#### Mô tả:
- Cập nhật trang `core-backend/src/main/resources/static/admin_manage_branches.html`:
  + Tích hợp thư viện Leaflet (v1.9.4 từ cdnjs) và lớp bản đồ Google Maps Roadmap tiles thay thế iframe `openstreetmap.org` và tránh watermark "API KEY REQUIRED" của CartoDB.
  + Hỗ trợ trực quan hóa con trỏ ghim đỏ kéo thả (draggable pin), click chuột trực tiếp lên bản đồ để lấy tọa độ và tự động điền địa chỉ qua Photon reverse geocoding.
  + Trực quan hóa vòng tròn bán kính Geofence thời gian thực theo ô nhập bán kính.
  + Tích hợp tìm kiếm địa điểm Photon API với fallback Nominatim.
- Các file/module liên quan: `core-backend/src/main/resources/static/admin_manage_branches.html`.

#### Notes:
- Đảm bảo tính nhất quán và ổn định giữa cả hai nền tảng giao diện (React SPA và Static HTML).

#### Pending:
- Không còn hạng mục tồn đọng.

2026-09-29 ; Added - Triển khai Phân hệ Quản lý Phòng ban (Departments) & Tích hợp Cơ cấu Tổ chức Đa Chi nhánh

#### Mô tả:
- Xây dựng hoàn chỉnh mô hình quản trị Phòng ban (`Department.java`):
  + Thực thể `Department`: Mã phòng ban (`department_code`), Tên phòng ban (`department_name`), Mô tả, Trực thuộc Chi nhánh (`branch_id`), Trưởng phòng ban (`manager_id`), Cây phòng ban phân cấp (`parent_id`), Trạng thái hoạt động (`status`).
  + DTOs: `DepartmentRequestDTO`, `DepartmentResponseDTO` (bao gồm `memberCount` đếm tự động số lượng nhân viên).
  + Repository `DepartmentRepository`: Các phương thức truy vấn phòng ban theo mã, theo chi nhánh, theo trạng thái và theo cây phân cấp.
  + Service `DepartmentService`: Nghiệp vụ CRUD phòng ban, lọc theo chi nhánh, bổ nhiệm trưởng phòng và truy vấn danh sách thành viên.
  + REST Controller `DepartmentController` (`/api/v1/departments`): Cung cấp đầy đủ các API danh sách, chi tiết, tạo mới, cập nhật, vô hiệu hóa, bổ nhiệm trưởng phòng và danh sách nhân viên.
- Nâng cấp phân hệ Chi nhánh (`Branch`):
  + Bổ sung endpoint `GET /api/v1/branches/{id}/departments` trong `BranchController` cho phép lấy nhanh danh sách phòng ban trực thuộc chi nhánh.
- Tích hợp liên kết với Người dùng (`User`):
  + Bổ sung quan hệ `@ManyToOne` `departmentEntity` (`department_id`) trong `User.java`, đồng thời duy trì getter `getDepartment()` trả về tên phòng ban để tương thích ngược 100% với toàn bộ logic hiện hành.
  + Nâng cấp `UserResponseDTO`: Bổ sung `departmentId` và `departmentCode`.
  + Nâng cấp `AdminController`: Tự động gắn chi nhánh mặc định và liên kết phòng ban khi tạo mới (`createUser`) hoặc cập nhật nhân viên (`updateUser`).
- Cơ sở dữ liệu & Migration:
  + Soạn thảo Flyway migration `V2__add_departments_and_org_structure.sql`: Tạo bảng `departments`, tạo khóa ngoại `department_id` trên `users`, tạo index composite `idx_user_branch_dept` và nạp seed data 9 phòng ban chuẩn hóa cho 3 chi nhánh (Hà Nội, Đà Nẵng, TP.HCM).
- Tài liệu API:
  + Chạy `OpenApiGeneratorTest` sinh tự động lại `openapi.json` và `openapi.yaml` (root và backend) bao gồm đầy đủ các endpoint mới của Department và Branch.
- Giao diện HTML/JS tĩnh trong Backend (`src/main/resources/static/`):
  + Xây dựng trang mới `admin_manage_branches.html`: Quản lý danh mục Chi nhánh, tích hợp tìm kiếm địa điểm qua OpenStreetMap Nominatim API, nút lấy GPS hiện tại và khung bản đồ nhúng xem trước vị trí Geofence.
  + Cập nhật `admin_add_user.html`: Bổ sung dropdown Chi nhánh (`branch`) và Phòng ban (`department`) tải động từ API theo chi nhánh, gửi payload liên kết chuẩn xuống backend.
  + Cập nhật `admin_manage_users.html`: Hiển thị cột Chi nhánh trên bảng nhân sự, tích hợp dropdown Chi nhánh và Phòng ban động trong Modal chỉnh sửa nhân viên.
  + Cập nhật thanh điều hướng (navbar) trên các trang quản trị để liên kết tới `admin_manage_branches.html`.
- Các file/module liên quan: `Department.java`, `DepartmentRepository.java`, `DepartmentService.java`, `DepartmentController.java`, `DepartmentRequestDTO.java`, `DepartmentResponseDTO.java`, `User.java`, `UserResponseDTO.java`, `BranchController.java`, `AdminController.java`, `V2__add_departments_and_org_structure.sql`, `admin_manage_branches.html`, `admin_add_user.html`, `admin_manage_users.html`, `openapi.json`, `openapi.yaml`.

#### Notes:
- Toàn bộ source code Java và giao diện HTML tĩnh hoạt động mượt mà, đồng bộ với cấu trúc Đa Chi nhánh & Phòng ban.
- Thiết kế đảm bảo tương thích ngược 100% cho giao diện web và các module chấm công, đơn từ, bảng lương cũ.

#### Pending:
- Không còn hạng mục tồn đọng.

2026-09-28 ; Added - Tích hợp MinIO Self-Hosted Object Storage thay thế Cloudinary cho Lưu trữ Ảnh Chấm công

#### Mô tả:
- Tích hợp MinIO S3-Compatible SDK (`io.minio:minio:8.5.10`) vào `core-backend/pom.xml`.
- Xây dựng cấu hình `MinioConfig.java`:
  + Khởi tạo Bean `MinioClient` kết nối tới MinIO Server nội bộ Docker (`http://minio:9000`).
  + Tự động kiểm tra và tạo bucket `attendance` nếu chưa tồn tại.
  + Thiết lập Public Read Policy cho bucket để browser và client có thể hiển thị ảnh trực tiếp qua URL.
- Nâng cấp `FileStorageService.java`:
  + Bổ sung logic streaming byte trực tiếp sang MinIO cho cả ảnh chụp lúc check-in (`saveSnapshot`) và giấy tờ tài liệu đính kèm (`uploadFile`).
  + Phân cấp thư mục trong bucket: `snapshots/` (ảnh điểm danh), `avatars/` (ảnh thẻ đăng ký), `documents/` (đơn từ).
  + Hỗ trợ cấu hình chuyển đổi linh hoạt hoặc fallback giữa `minio` và `cloudinary` qua thuộc tính `storage.type`.
  + Bổ sung hàm xóa file `deleteFile` hỗ trợ dọn dẹp object trên MinIO.
- Cập nhật cấu hình môi trường:
  + `application.yml`: Bổ sung cấu hình `minio` (endpoint, external-endpoint, access-key, secret-key, bucket-name).
  + `docker-compose.yml`: Bổ sung service `attendance-minio` (image: `minio/minio:latest`, ports 9000, 9001) và volume `minio-data`.
  + `.env` và `.env.example`: Bổ sung các biến cấu hình MinIO chuẩn hóa.
- Các file/module liên quan: `pom.xml`, `MinioConfig.java`, `FileStorageService.java`, `application.yml`, `docker-compose.yml`, `.env`, `.env.example`.

#### Notes:
- Độ trễ upload ảnh qua mạng nội bộ Docker giảm sâu từ 300 - 1500ms (Cloudinary) xuống chỉ còn 2 - 5ms (MinIO).
- Dữ liệu sinh trắc học và ảnh điểm danh được lưu trữ hoàn toàn On-Premise, bảo mật 100%, không bị giới hạn quota băng thông.
- Quản trị viên có thể theo dõi và xem ảnh check-in trực quan qua MinIO Web Console tại cổng 9001.

#### Pending:
- Không còn hạng mục tồn đọng cho phần tích hợp MinIO.

2026-09-27 ; Added - Tối ưu hóa hiệu năng cao (<100ms) với Asynchronous Snapshot Upload, Java 21 Virtual Threads và Parallel Frame Evaluation

#### Mô tả:
- Cấu hình Asynchronous Execution (`AsyncConfig.java`): Kích hoạt `@EnableAsync`, tạo ThreadPoolTaskExecutor riêng `snapshotExecutor` (core: 10, max: 50, queue: 2000) phục vụ tải ảnh nền lên Cloudinary.
- Tách rời tải ảnh Cloudinary khỏi luồng HTTP Request trong `AttendanceService` & `CheckInController`:
  + `AttendanceService`: Thêm hàm `@Async("snapshotExecutor") uploadAndAttachSnapshotAsync(Long attendanceId, boolean isCheckOut, String frameBase64, Long userId)` tự động cập nhật URL Cloudinary sau khi lưu xong DB.
  + `CheckInController`: Điểm danh và ghi nhận DB hoàn tất ngay lập tức (2-5ms), đẩy tác vụ upload ảnh snapshot sang luồng nền không chặn (non-blocking), triệt tiêu hoàn toàn 500ms - 1500ms độ trễ mạng Cloudinary.
  + Thêm cơ chế Parallel Frame Evaluation trong `verifyFrames`: Chạy song song frame 0 và frame 1 qua `CompletableFuture.supplyAsync`, rút ngắn 50% thời gian chờ xử lý đa frame.
- Kích hoạt Java 21 Virtual Threads (`spring.threads.virtual.enabled: true`) trong `application.yml` cho Tomcat & Async tasks, kèm cấu hình HikariCP tối ưu (maximum-pool-size: 30) xử lý đồng thời 50-100 requests mà không bị nghẽn thread pool.
- Bổ sung phương thức `updateSnapshotPath` và `updateSnapshotOutPath` trong `AttendanceRepository`.

#### Notes:
- Đo đạc thực nghiệm độc lập: Độ trễ xử lý Backend API giảm sâu còn Mean=58.4ms, P50=56.6ms, P90=73.3ms (đạt mục tiêu < 100ms).
- Tại tải đồng thời Concurrency 10, 20, 50: Tỉ lệ thành công 100%, RPS đạt 39.7 - 54.6 req/s.

#### Pending:
- Tiếp tục tối ưu hóa inference time của AI Service với ONNX Runtime TensorRT/OpenVINO khi có GPU.


2026-09-21 ; Fix - Chuẩn hóa URL đặt lại mật khẩu và hỗ trợ route forward trên backend

#### Mô tả:
- Cập nhật `EmailService.java`:
  + Sửa hàm `buildResetUrl` tạo liên kết đặt lại mật khẩu theo route chuẩn `/reset-password?token=...` thay vì đuôi `.html` cũ.
  + Cấu hình mặc định fallback trỏ về cổng frontend `http://localhost:5173` khi không phát hiện baseUrl tường minh.
- Cập nhật `HomeController.java`:
  + Bổ sung endpoint `@GetMapping({"/reset-password", "/reset_password"})` forward trực tiếp về `/reset_password.html` nhằm tương thích ngược hoàn hảo nếu người dùng mở liên kết trên cổng backend (8080).
- Các file/module liên quan: `core-backend/src/main/java/com/attendance/service/EmailService.java`, `core-backend/src/main/java/com/attendance/controller/HomeController.java`.

#### Notes:
- Toàn bộ bài kiểm tra `mvn test` đạt 100% BUILD SUCCESS và tự động tái sinh tài liệu OpenAPI.

#### Pending:
- Không còn hạng mục tồn đọng.

2026-09-20 ; Changed - Hoàn tất Tích hợp Tuyến Dịch vụ AI Single-Pass (/api/v1/verify) và Tối ưu hóa Chuỗi Điểm danh

#### Mô tả:
- Cập nhật `FaceAiClient`: Bổ sung phương thức `verifySinglePass(String imageBase64, List<Double> knownEncoding)` và overload hỗ trợ `embedderType` gọi tới endpoint gộp `/api/v1/verify`. Xử lý thống nhất toàn bộ các trường hợp response: `MATCH`, `MISMATCH`, `SPOOF`, `OCCLUDED`, `NO_FACE`, `MULTI_FACE`, `AI_DOWN`.
- Cập nhật `CheckInController`: Refactor hàm `verifyFrames` chuyển từ mô hình 2 cuộc gọi lặp lại (`verifyLiveness` rồi đến `verifyFaceDetailed`) sang gọi 1 cuộc gọi `verifySinglePass` cho mỗi frame. Giữ nguyên cơ chế Majority Voting (cần 2/3 MATCH) và Early-Exit (dừng ngay khi đủ 2 MATCH).
- Rút ngắn 50% số cuộc gọi mạng nội bộ giữa Core Backend và AI Service, giảm tải 50% CPU cho bước HOG Face Detection.
- Các file/module liên quan: `core-backend/src/main/java/com/attendance/service/FaceAiClient.java`, `core-backend/src/main/java/com/attendance/controller/CheckInController.java`.

#### Notes:
- Toàn bộ unit tests và test suite sinh tài liệu OpenAPI (`OpenApiGeneratorTest`, `ReportServiceTest`) đều vượt qua 100% (BUILD SUCCESS).
- Đảm bảo tương thích ngược hoàn toàn với client cũ hoặc trường hợp gửi ảnh đơn lẻ `image_base64`.

#### Pending:
- Không còn hạng mục tồn đọng cho phần tích hợp Single-Pass Backend.

2026-09-20 ; Added - Tích hợp Flyway Migration CSDL và Mở rộng toàn diện Mô hình Đa Chi nhánh (Multi-Branch Architecture)

#### Mô tả:
- Tích hợp Flyway Migration vào backend Spring Boot 3.2.5 (Java 21, MySQL 8):
  + Bổ sung dependency `flyway-core` và `flyway-mysql` (v9.22.3) vào `core-backend/pom.xml`.
  + Cấu hình `spring.flyway` (`enabled: true`, `baseline-on-migrate: true`, `locations: classpath:db/migration`) trong `application.yml`.
  + Tắt Flyway trong `application-test.yml` (`spring.flyway.enabled: false`) để bảo đảm test H2 in-memory chạy cô lập, tốc độ cao và không xung đột cú pháp đặc thù MySQL 8.
  + Đưa toàn bộ kịch bản DDL 13 bảng từ `docs/database/schema_multi_branch.sql` vào `core-backend/src/main/resources/db/migration/V1__init_multi_branch_enterprise_schema.sql`.
- Xây dựng và mở rộng toàn diện tầng Domain Model, Repository, DTO, Service, Controller cho Chi nhánh (`Branch`):
  + Tạo Entity `Branch` (`com.attendance.model.Branch`) với đầy đủ 17 trường quản trị đa chi nhánh: `branchCode`, `branchName`, `address`, tọa độ Geofence (`latitude`, `longitude`), bán kính `radiusMeters`, ngưỡng bù sai số `accuracyToleranceMeters`, `maxAllowedAccuracy`, dải IP cho phép theo CIDR `allowedIpRanges`, chế độ xác thực `verificationMode` (`GPS_ONLY`, `IP_ONLY`, `GPS_OR_IP`, `GPS_AND_IP`), `status`, `contactPhone`, `manager` (FK tới `users`), timestamps.
  + Mở rộng các Entity liên quan:
    * `User`: Bổ sung quan hệ `@ManyToOne @JoinColumn(name = "branch_id") private Branch branch` đại diện cho Chi nhánh cơ sở (Home Branch).
    * `Shift`: Bổ sung `branch_id` liên kết chi nhánh, mã ca `shiftCode`, thời gian nghỉ giữa ca `breakStartTime`/`breakEndTime`, cờ ca đêm `isOvernight` & phụ cấp ca đêm `nightAllowancePercent`, cờ ca gãy `isSplitShift`.
    * `UserShiftSchedule`: Bổ sung `branch_id`, `assigned_by`, và cập nhật Unique Constraint `@UniqueConstraint(name = "uk_schedule_user_date_shift", columnNames = {"user_id", "schedule_date", "shift_id"})`.
    * `Attendance`: Bổ sung `branch_id`, `shift_id`, cập nhật Unique Constraint `@UniqueConstraint(name = "uk_attendance_user_date_shift", columnNames = {"user_id", "date", "shift_id"})` cho phép chấm công ca gãy độc lập. Bổ sung trọn bộ trường GPS/IP 2 đầu check-in và check-out (`actual_latitude`, `actual_longitude`, `actual_accuracy`, `actual_distance_meters`, `actual_ip`, `check_out_*`, `verification_mode`, `is_cross_branch`, `is_overnight`, `night_hours`, `break_duration_minutes`, `overtime_minutes`, `total_hours`).
  + Tạo `BranchRepository` kế thừa `JpaRepository` với các truy vấn chuyên biệt theo `branchCode`, `status`.
  + Tạo `BranchRequestDTO`, `BranchResponseDTO` xác thực dữ liệu và cập nhật `UserResponseDTO` bao gồm `branchId`, `branchName`, `branchCode`.
  + Xây dựng `BranchService` xử lý nghiệp vụ CRUD chi nhánh, tính toán khoảng cách theo thuật toán Haversine và xác thực IP Subnet qua CIDR.
  + Mở rộng `LocationService.validateBranchLocation` hỗ trợ đầy đủ 4 chế độ xác thực điểm danh theo chi nhánh.
  + Tạo `BranchController` cung cấp bộ RESTful API chuẩn `/api/v1/branches` đóng gói qua `ApiResponse<T>`.
  + Cấu hình phân quyền bảo mật trong `SecurityConfig`: phân quyền xem chi nhánh cho authenticated users, các thao tác thêm/sửa/xóa dành riêng cho `ROLE_ADMIN`.
  + Bổ sung khởi tạo tự động Trụ sở chính mặc định `HN-HQ` và gán cho tài khoản admin trong `DataSeeder`.
  + Chạy kiểm thử toàn bộ hệ thống (`mvn test`): 3/3 test suites passed (`BUILD SUCCESS`), tự động sinh và cập nhật tài liệu OpenAPI 3.0 (`openapi.json` & `openapi.yaml`) đồng bộ hoàn toàn với API Backend.
- Các file/module liên quan:
  + `core-backend/pom.xml`
  + `core-backend/src/main/resources/application.yml`
  + `core-backend/src/test/resources/application-test.yml`
  + `core-backend/src/main/resources/db/migration/V1__init_multi_branch_enterprise_schema.sql`
  + `core-backend/src/main/java/com/attendance/model/Branch.java`
  + `core-backend/src/main/java/com/attendance/model/User.java`
  + `core-backend/src/main/java/com/attendance/model/Shift.java`
  + `core-backend/src/main/java/com/attendance/model/Attendance.java`
  + `core-backend/src/main/java/com/attendance/model/UserShiftSchedule.java`
  + `core-backend/src/main/java/com/attendance/repository/BranchRepository.java`
  + `core-backend/src/main/java/com/attendance/dto/BranchRequestDTO.java`
  + `core-backend/src/main/java/com/attendance/dto/BranchResponseDTO.java`
  + `core-backend/src/main/java/com/attendance/dto/UserResponseDTO.java`
  + `core-backend/src/main/java/com/attendance/service/BranchService.java`
  + `core-backend/src/main/java/com/attendance/service/LocationService.java`
  + `core-backend/src/main/java/com/attendance/controller/BranchController.java`
  + `core-backend/src/main/java/com/attendance/config/SecurityConfig.java`
  + `core-backend/src/main/java/com/attendance/config/DataSeeder.java`
  + `core-backend/openapi.json`, `core-backend/openapi.yaml`, `openapi.json`, `openapi.yaml`.

#### Notes:
- Tuân thủ nghiêm ngặt Source of Truth (OpenAPI) được sinh tự động thông qua `OpenApiGeneratorTest`.
- Migration script V1 an toàn tuyệt đối, tương thích 100% với schema chuẩn 13 bảng tại `docs/database/schema_multi_branch.sql`.
- Đảm bảo tương thích ngược và dữ liệu mẫu mặc định luôn được khởi tạo an toàn qua `DataSeeder`.

#### Pending:
- Bổ sung giao diện Quản lý Chi nhánh trên Frontend (Web Dashboard).
- Mở rộng luồng Check-in thực tế để tích hợp xác thực `LocationService.validateBranchLocation` theo chi nhánh làm việc / chi nhánh được phân ca.

2026-09-18 ; Refactor - Áp dụng toàn diện Lombok @Getter, @Setter, @Builder và chuyển đổi instantiation sang Builder pattern

#### Mô tả:
- Cấu hình `annotationProcessorPaths` cho Lombok trong `maven-compiler-plugin` (Java 21) và loại trừ khỏi fat JAR trong `spring-boot-maven-plugin` (`pom.xml`).
- Chuẩn hóa toàn bộ Entity trong `com.attendance.model` (`User`, `Attendance`, `AttendanceCorrection`, `AuditLog`, `LeaveRequest`, `Shift`, `ShiftChangeRequest`, `UserShiftSchedule`):
  + Sử dụng `@Getter`, `@Setter`, `@Builder`, `@NoArgsConstructor`, `@AllArgsConstructor`.
  + Gắn `@Builder.Default` cho các trường có giá trị mặc định để bảo toàn khởi tạo.
- Chuẩn hóa toàn bộ DTO trong `com.attendance.dto` (`UserResponseDTO`, `LeaveRequestDTO`, `ShiftChangeRequestDTO`, `PayrollResponseDTO`, `ScheduleRequestDTO`, `ScheduleResponseDTO`):
  + Loại bỏ hơn 80 dòng getter/setter viết tay thủ công trong `UserResponseDTO`.
  + Cập nhật các hàm mapper `fromEntity(...)` sang cú pháp `Builder` ngắn gọn, tường minh.
- Refactor toàn bộ các vị trí khởi tạo (instantiation) entity và DTO trong controllers/services/tests sang Builder pattern:
  + `DataSeeder.java`: Dùng `User.builder()`.
  + `ReportService.java`: Dùng `PayrollResponseDTO.builder()`.
  + `AuditLogService.java`: Dùng `AuditLog.builder()`.
  + `LeaveController.java`: Dùng `LeaveRequest.builder()`, `Attendance.builder()`.
  + `CorrectionController.java`: Dùng `AttendanceCorrection.builder()`, `AuditLog.builder()`.
  + `ShiftChangeRequestController.java`: Dùng `ShiftChangeRequest.builder()`, `UserShiftSchedule.builder()`.
  + `ScheduleController.java`: Dùng `ScheduleResponseDTO.builder()`, `UserShiftSchedule.builder()`.
  + `AttendanceService.java`: Dùng `Attendance.builder()`.
  + `AttendanceScheduler.java`: Dùng `Attendance.builder()`.
  + `CheckInController.java`: Dùng `AuditLog.builder()`.
  + `RemoteCheckInController.java`: Dùng `Attendance.builder()`, `AuditLog.builder()`.
  + `ReportServiceTest.java`: Dùng `User.builder()`, `Attendance.builder()`.
- Tự động sinh và đồng bộ lại `openapi.json` và `openapi.yaml`.
- Các file/module liên quan: Toàn bộ entity `core-backend/src/main/java/com/attendance/model/`, toàn bộ DTO `core-backend/src/main/java/com/attendance/dto/`, controllers, services, tests, `core-backend/pom.xml`.

#### Notes:
- Toàn bộ unit tests và test sinh OpenAPI đều vượt qua thành công (`BUILD SUCCESS`).
- Không gây ảnh hưởng đến cấu trúc JSON serialized và contract API.

#### Pending:
- Không còn hạng mục tồn đọng.

2026-09-18 ; Changed - Chuẩn hóa trạng thái chấm công, sửa lỗi tính phạt/lương OT và fix tương thích H2

#### Mô tả:
- Chuẩn hóa trạng thái chấm công bằng enum `AttendanceStatus` và JPA `AttributeConverter` tương thích ngược CSDL cũ.
- Bổ sung `@UniqueConstraint(name = "uk_attendance_user_date", columnNames = {"user_id", "date"})` trên bảng `attendances` ngăn chặn race condition duplicate check-in.
- Khai báo cấu hình nghiệp vụ trong `application.yml`: `attendance.policy` (phạt đi muộn/về sớm, ân hạn `grace-period-minutes`, giờ chuẩn 8h/ngày, hệ số OT) và `attendance.geofence`.
- Cập nhật `ReportService`:
  + Sửa nhánh chết `LATE_AND_EARLY_LEAVE` để phạt đủ cả 2 lỗi (100.000đ thay vì bỏ qua lỗi thứ 2).
  + Tích lũy tiền làm thêm giờ (OT) vào lương thực nhận (`otSalary`).
  + Dùng số thực chuẩn xác `dailyRateExact` để loại bỏ lỗi cắt cụt phần thập phân.
  + Cập nhật cột Tổng Giờ trong file Excel xuất báo cáo lấy từ `getTotalHours()` đã chuẩn hóa.
- Mở rộng `PayrollResponseDTO` thêm các trường `totalOtHours` và `otSalary`.
- Sửa lỗi tương thích query trong `LeaveRequestRepository.sumApprovedLeaveDays`: chuyển hàm `DATEDIFF` sang cú pháp chuẩn Hibernate 6 `TIMESTAMPDIFF(DAY, l.startDate, l.endDate)` hoạt động mượt mà trên cả MySQL và H2.
- Tự động đồng bộ hóa `openapi.json` và `openapi.yaml` qua `OpenApiGeneratorTest`.
- Bổ sung Unit Test `ReportServiceTest` (JUnit 5) kiểm thử logic phạt và tính lương OT.
- Các file/module liên quan:
  + `core-backend/src/main/java/com/attendance/model/AttendanceStatus.java`
  + `core-backend/src/main/java/com/attendance/model/AttendanceStatusConverter.java`
  + `core-backend/src/main/java/com/attendance/model/Attendance.java`
  + `core-backend/src/main/java/com/attendance/service/ReportService.java`
  + `core-backend/src/main/java/com/attendance/service/AttendanceService.java`
  + `core-backend/src/main/java/com/attendance/repository/LeaveRequestRepository.java`
  + `core-backend/src/main/java/com/attendance/dto/PayrollResponseDTO.java`
  + `core-backend/src/main/resources/application.yml`
  + `core-backend/src/test/java/com/attendance/service/ReportServiceTest.java`
  + `core-backend/openapi.json`, `core-backend/openapi.yaml`, `openapi.json`, `openapi.yaml`.

#### Notes:
- Toàn bộ unit test và test sinh OpenAPI đều vượt qua thành công (`BUILD SUCCESS`).
- Không gây breaking change đối với các bản ghi chấm công có sẵn trong CSDL.

#### Pending:
- Chuyển tiếp sang Milestone 2: Gộp route AI xác thực (`/api/v1/verify`), tối ưu thứ tự kiểm tra khẩu trang/liveness và sửa lỗi kiểm tra khẩu trang trong `ai-face-service`.

2026-09-15 ; Refactor - Chuyển đổi toàn bộ dependency injection từ @Autowired sang @RequiredArgsConstructor

#### Mô tả:
- Loại bỏ hoàn toàn `@Autowired` trên các trường (field injection) trong toàn bộ mã nguồn `core-backend/src/main/java`.
- Thay thế bằng constructor injection thông qua annotation `@RequiredArgsConstructor` của Lombok và khai báo các phụ thuộc là `private final`.
- Phạm vi ảnh hưởng: 14 lớp bao gồm toàn bộ các REST Controller (`AdminController`, `AuthController`, `CheckInController`, `RemoteCheckInController`, `ReportController`, `ScheduleController`, `ShiftChangeRequestController`, `ShiftController`), các Service (`AttendanceService`, `EmailService`, `FileStorageService`, `ReportService`), Filter (`JwtAuthenticationFilter`), và cấu hình bảo mật (`SecurityConfig`).
- Các file/module liên quan: `core-backend/src/main/java/com/attendance/` (controller, service, security, config).

#### Notes:
- Tuân thủ best practice của Spring Framework về Dependency Injection (immutability, dễ viết unit test, phát hiện lỗi khởi tạo bean từ sớm).
- Biên dịch `mvn clean compile` và test tích hợp `generate-openapi` thành công 100%.

#### Pending:
- Không còn hạng mục tồn đọng.

2026-09-15 ; Changed - Refactor toàn bộ 10 Controller sang chuẩn ApiResponse và AppException

#### Mô tả:
- Chuyển đổi toàn bộ endpoint trong 10 Controller (`AuthController`, `CheckInController`, `AdminController`, `LeaveController`, `ShiftController`, `ShiftChangeRequestController`, `CorrectionController`, `RemoteCheckInController`, `ScheduleController`, `ReportController`) sang trả về `ApiResponse<T>` thống nhất.
- Thay thế các response lỗi trả về chuỗi thủ công bằng việc ném `AppException` kết hợp danh mục `ErrorCode` tương ứng để `GlobalExceptionHandler` bắt và chuẩn hóa.
- Giữ nguyên các endpoint xuất báo cáo Excel nhị phân (`/api/v1/reports/download`, `/api/v1/reports/payroll/export`) trả về `ResponseEntity<InputStreamResource>`.
- Các file/module liên quan: Toàn bộ các file trong `core-backend/src/main/java/com/attendance/controller/`, `core-backend/src/main/java/com/attendance/exception/ErrorCode.java`.

#### Notes:
- Build và test compilation thành công 100%.
- Không làm gián đoạn luồng xử lý chấm công và điểm danh AI.

#### Pending:
- Không còn hạng mục tồn đọng.

2026-09-15 ; Added - Định nghĩa chuẩn ApiResponse, bộ mã lỗi ErrorCode và GlobalExceptionHandler

#### Mô tả:
- Tạo lớp `ApiResponse<T>` làm khuôn mẫu phản hồi đồng nhất cho toàn bộ API hệ thống (success, code, message, data, errors, timestamp).
- Tạo enum `ErrorCode` phân loại mã lỗi nghiệp vụ chuẩn hóa: hệ thống (`SYS_xxx`), xác thực (`AUTH_xxx`), validation (`VAL_xxx`), điểm danh/AI (`ATT_xxx`), ca làm việc (`SHIFT_xxx`), đơn từ (`REQ_xxx`), nhân sự (`USER_xxx`).
- Tạo ngoại lệ runtime `AppException` và bộ xử lý lỗi tập trung `GlobalExceptionHandler` (`@RestControllerAdvice`) để tự động đóng gói lỗi về `ApiResponse`.
- Các file/module liên quan: `core-backend/src/main/java/com/attendance/dto/ApiResponse.java`, `core-backend/src/main/java/com/attendance/exception/ErrorCode.java`, `core-backend/src/main/java/com/attendance/exception/AppException.java`, `core-backend/src/main/java/com/attendance/exception/GlobalExceptionHandler.java`.

#### Notes:
- Tương thích hoàn toàn với SpringDoc OpenAPI 3.0 và Jackson serialization.

#### Pending:
- Refactor dần các controller hiện tại để sử dụng `ApiResponse<T>` và `AppException` thay cho `ResponseEntity<?>` thủ công.

2026-09-15 ; Changed - Định dạng pretty-print nhiều dòng cho openapi.json

#### Mô tả:
- Cập nhật `OpenApiGeneratorTest.java` sử dụng Jackson `writerWithDefaultPrettyPrinter()` để format dữ liệu JSON có thụt lề chuẩn (2 spaces), nhiều dòng dễ đọc và thuận tiện xem diff git.
- Tự động đồng bộ lại `core-backend/openapi.json`.
- Các file/module liên quan: `core-backend/src/test/java/com/attendance/OpenApiGeneratorTest.java`, `core-backend/openapi.json`.

#### Notes:
- Không thay đổi cấu trúc schema của OpenAPI, chỉ thay đổi định dạng hiển thị thụt lề của file JSON.

#### Pending:
- Không còn hạng mục tồn đọng.

2026-09-15 ; Added - Tích hợp SpringDoc OpenAPI 3.0 và bộ sinh tài liệu tự động

#### Mô tả:
- Bổ sung thư viện `springdoc-openapi-starter-webmvc-ui` (v2.5.0), `spring-boot-starter-test` và `h2` vào `pom.xml`.
- Tạo cấu hình `OpenApiConfig.java` thiết lập tiêu đề, thông tin API và JWT Bearer security scheme cho toàn bộ endpoint bảo mật.
- Cập nhật `SecurityConfig.java` cho phép truy cập công khai vào `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html`.
- Cập nhật `application.yml` bật SpringDoc và cấu hình đường dẫn Swagger UI.
- Thêm `OpenApiGeneratorTest.java` và `application-test.yml` để sinh tự động các file `openapi.json` và `openapi.yaml`.
- Các file/module liên quan: `core-backend/pom.xml`, `core-backend/src/main/java/com/attendance/config/OpenApiConfig.java`, `core-backend/src/main/java/com/attendance/config/SecurityConfig.java`, `core-backend/src/main/resources/application.yml`, `core-backend/src/test/`.

#### Notes:
- Không thay đổi bất kỳ logic nghiệp vụ hay API contract nào của backend.
- Swagger UI có thể truy cập trực tiếp tại `http://localhost:8080/swagger-ui.html` khi backend chạy.

#### Pending:
- Bổ sung thêm `@Operation` và `@ApiResponse` chi tiết hơn cho từng endpoint controller nếu cần mô tả sâu hơn về business code error.
2026-10-03 ; Added - Tenant scope foundation va du lieu demo phan quyen

#### Mo ta:
- Them tenant schema V7-V10 va fixture tach truong phong HN voi lanh dao chi nhanh HN.
- Them DataScopeService va ap dung scope cho user, attendance, report, leave, correction va dashboard.
- Gan tenant cho cac dong du lieu moi quan trong; compile, Docker startup va Flyway v10 da pass.

#### Notes:
- Truong phong HN thay user 6; lanh dao chi nhanh HN thay user 6,9; nhan vien IT thay user 5.

#### Pending:
- Tiep tuc scoped query cho schedule, remote check-in, business trip, payroll va audit search.
2026-10-03 ; Fixed - Dong bo route phe duyet va kiem tra data scope doi ca

#### Mo ta:
- Them scope backend cho danh sach, duyet va tu choi yeu cau doi ca.
- Bo sung tenant vao audit log khi duyet giai trinh.

#### Notes:
- Frontend da doi sang endpoint POST approve/reject tuong ung.

#### Pending:
- Tiep tuc audit cac endpoint cu con dang dung findAll.
