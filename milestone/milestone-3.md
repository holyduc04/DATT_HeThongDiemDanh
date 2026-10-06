# Milestone 3 — Multi-tenant & Hệ thống Phân quyền RBAC nâng cao (Fine-Grained Permissions)

## 1. Kiến trúc triển khai (Architecture)

Kiến trúc bảo mật và phân quyền được xây dựng theo mô hình **4 lớp phòng thủ độc lập (Layered Defense)**:

1. **Lớp 0 - Tenant Isolation (Cô lập doanh nghiệp):** `tenant_id` là trường bắt buộc trên toàn bộ các thực thể dữ liệu (`users`, `attendances`, `shifts`, `branches`, `departments`, `system_roles`, `payroll_periods`...), ngăn chặn tuyệt đối rò rỉ dữ liệu chéo giữa các tổ chức.
2. **Lớp 1 - Organization & Job Hierarchy (Cơ cấu tổ chức & Chức danh nghiệp vụ):** Quản lý sơ đồ phòng ban, chi nhánh và vị trí công việc (`job_titles`). Tách biệt hoàn toàn chức danh nhân sự khỏi quyền hạn kỹ thuật.
3. **Lớp 2 - Functional RBAC (Quyền chức năng hạt nhân - Fine-Grained Permissions):** Người dùng được gán một hoặc nhiều vai trò (`system_roles`). Mỗi vai trò chứa một tập các quyền nguyên tử (`permissions` dạng `<module>:<action>`, ví dụ: `payroll:calculate`, `payroll:approve`, `leave:approve`).
4. **Lớp 3 - Row-Level Data Scope (Phạm vi dữ liệu ngữ cảnh):** Sử dụng `DataScopeService` để giới hạn phạm vi tác vụ (Chính mình, Phòng ban quản lý trực tiếp, Toàn bộ chi nhánh con, hay Toàn bộ doanh nghiệp).

## 2. Các thành phần bên trong kiến trúc (Components Breakdown)

### A. Cơ sở dữ liệu (Database Schema)
- `tenants`: Bảng quản lý thông tin các tổ chức/doanh nghiệp.
- `permissions`: Bảng danh mục quyền hạt nhân toàn hệ thống (`id`, `code`, `name`, `module`, `description`).
- `system_roles`: Bảng nhóm vai trò chức năng (`id`, `tenant_id`, `role_code`, `role_name`, `description`, `is_system_default`).
- `role_permissions`: Bảng liên kết $N-N$ giữa vai trò và quyền hạt nhân (`role_id`, `permission_id`).
- `user_roles`: Bảng liên kết $N-N$ giữa người dùng và vai trò (`user_id`, `role_id`).
- `job_titles`: Giữ nguyên danh mục chức vụ phục vụ hồ sơ nhân sự và sơ đồ tổ chức, loại bỏ ràng buộc kỹ thuật cứng với quyền hạn.

### B. Tầng Backend (`core-backend`)
- `Permission`, `SystemRole`, `UserRoleMapping` (JPA Entities).
- `CustomUserDetails` & `CustomUserDetailsService`: Nạp danh sách quyền hạt nhân thành các `GrantedAuthority` của Spring Security.
- `JwtUtils`: Nhúng `tenant_id`, danh sách vai trò (`roles`) và quyền (`permissions`) vào JWT Claims.
- `SecurityConfig`: Bật `@EnableMethodSecurity(prePostEnabled = true)` và thiết lập các endpoint bảo vệ theo `hasAuthority('...')`.
- `DataScopeService`: Đối soát quan hệ quản lý thực tế (`manager_id`, `parent_id`) để xác định `visibleUserIds` thuộc phạm vi quản lý.
- `RoleController` & `PermissionController`: Cung cấp API quản trị vai trò, gán quyền và phân quyền người dùng.

### C. Tầng Giao diện (`frontend`)
- `AuthContext`: Quản lý trạng thái xác thực, tenant hiện tại và tập `permissions`.
- `PermissionGate`: Component kiểm soát hiển thị các nút thao tác nghiệp vụ nhạy cảm.
- Navigation/Sidebar: Render menu động theo danh sách quyền hạn.
- Tuân thủ AGENTS §9 và IL-010: Form nhân sự không để lộ dữ liệu kỹ thuật RBAC.

## 3. Nhiệm vụ xử lý của từng thành phần (Responsibilities)

- **Flyway Migration (`V11`)**: Khởi tạo schema RBAC hoàn chỉnh, seed danh mục quyền hạt nhân và chuyển đổi dữ liệu hiện hữu sang mô hình mới an toàn.
- **`JwtAuthenticationFilter`**: Đọc token ở mỗi request, giải mã `tenant_id` và tập `permissions`, nạp `UsernamePasswordAuthenticationToken` vào `SecurityContextHolder`.
- **Spring Security (`@PreAuthorize`)**: Kiểm tra quyền thực thi API ở mức gateway; từ chối `403 Forbidden` nếu người dùng không sở hữu quyền tương ứng.
- **`DataScopeService`**: Kiểm tra quyền truy cập bản ghi dữ liệu cụ thể (`canAccessUser`), chống lỗi bảo mật IDOR.
- **Service & Repository**: Thực thi nghiệp vụ có điều kiện `tenant_id` và tập `visibleUserIds`.
- **AuditLogService**: Ghi vết mọi hành vi thay đổi quyền hạn hoặc tác vụ quản trị.

## 4. Lý do thiết kế & Cơ sở kỹ thuật (Why & Rationale)

1. **Khắc phục triệt để lỗi Over-privileged và vi phạm Least Privilege**:
   - Quản trị viên IT (`IT_ADMIN`) chỉ quản lý tài khoản và tham số kỹ thuật, không được đọc dữ liệu bảng lương (`payroll:read`).
   - Kế toán viên có quyền lập bảng lương (`payroll:calculate`), nhưng không có quyền tự phê duyệt hoặc khóa sổ kỳ lương (`payroll:approve`, `payroll:lock`).
2. **Hỗ trợ kiêm nhiệm (Multi-role)**: Một nhân sự có thể vừa là Trưởng phòng Kỹ thuật (duyệt phép cho phòng) vừa tham gia Ban dự án hoặc phụ trách nghiệp vụ khác.
3. **Tránh bùng nổ vai trò (Role Explosion)**: Danh mục quyền hạt nhân là cố định theo tính năng phần mềm; doanh nghiệp có thể tùy ý tạo ra nhiều vai trò mới mà không cần can thiệp mã nguồn backend.
4. **Tách biệt HR Master Data và Security Master Data**: Thay đổi vị trí công việc, chức danh không làm gãy vỡ hệ thống kiểm soát truy cập phần mềm.

## 5. Sơ đồ tuần tự luồng triển khai (Sequence Diagram)

```mermaid
sequenceDiagram
    autonumber
    participant Client as Frontend (SPA)
    participant Filter as JwtAuthenticationFilter
    participant Sec as Spring Security (@PreAuthorize)
    participant Ctrl as Domain Controller (e.g. PayrollController)
    participant Scope as DataScopeService
    participant Repo as Scoped Repository
    participant DB as MySQL Database

    Client->>Filter: Request + Bearer JWT Token
    Filter->>Filter: Verify chữ ký & giải mã Claims (tenantId, userId, permissions)
    Filter->>Sec: Nạp Authentication vào SecurityContext
    
    Sec->>Sec: Kiểm tra @PreAuthorize("hasAuthority('payroll:approve')")
    alt User KHÔNG có Permission
        Sec-->>Client: 403 Forbidden ("Bạn không có quyền thực hiện chức năng này")
    else User CÓ Permission
        Sec->>Ctrl: Cho phép gọi Controller
        Ctrl->>Scope: canAccessUser(targetUserId) / visibleUserIds()
        Scope->>DB: Đọc cây cơ cấu phòng ban/chi nhánh của Tenant
        DB-->>Scope: Trả về danh sách User IDs được phép quản lý
        
        alt Target User nằm NGOÀI phạm vi quản lý
            Scope-->>Ctrl: false
            Ctrl-->>Client: 403 Forbidden ("Dữ liệu nằm ngoài phạm vi đơn vị quản lý của bạn")
        else Target User HỢP LỆ trong Scope
            Ctrl->>Repo: Query có điều kiện tenant_id = currentTenantId()
            Repo->>DB: UPDATE / SELECT an toàn
            DB-->>Repo: Kết quả thực thi
            Repo-->>Ctrl: Dữ liệu nghiệp vụ
            Ctrl-->>Client: 200 OK + Payload
        end
    end
```

## 6. Lộ trình triển khai & Trạng thái

- [x] **Phase 1**: Flyway Migration `V11` — Tạo bảng `permissions`, `system_roles`, `role_permissions`, `user_roles`, seed permissions và migrate dữ liệu.
- [x] **Phase 2**: Backend JPA Entities & Repositories cho RBAC (`Permission`, `SystemRole`, `PermissionRepository`, `SystemRoleRepository`, quan hệ N-N trong `User`).
- [x] **Phase 3**: CustomUserDetails, JwtUtils & SecurityConfig với `@EnableMethodSecurity`.
- [x] **Phase 4**: Tích hợp DataScopeService và chuyển đổi các controller hiện hữu sang quyền hạt nhân (`ReportController`, `SecurityConfig`).
- [x] **Phase 5**: API Quản trị Vai trò & Quyền (`RbacController` & `RbacService`).
- [x] **Phase 6**: Frontend AuthContext & Permission Guard (`AuthContext.jsx` lưu và kiểm tra `hasPermission`, `rbacApi.js`).
- [x] **Phase 7**: Verification & Cập nhật Issue Loop/Changelog.
- [x] **Phase 8**: Job Title Permissions & Matrix Mapping (Flyway `V12`: bảng `job_title_permissions`, seed ma trận quyền cho 14 chức danh, API nạp/cập nhật quyền theo chức danh, Modal phân quyền trực quan trên frontend).
- [x] **Phase 9**: Phân hóa giao diện toàn diện theo 6 Roles & Nguyên tắc Phân tách nhiệm vụ SoD (`AdminLayout`, `Payroll`, `ManageLeaves`, `ManageShifts`, `ManageBranches`, `ManageDepartments`, `AdminDashboard`, `EmployeeLayout`).

## 7. Verification

- `mvn -q -DskipTests compile` tại `core-backend/` thành công (exit code 0).
- `mvn -Dtest=OpenApiGeneratorTest test` tại `core-backend/` thành công (tự động cập nhật `openapi.json` và `openapi.yaml`).
- `npm run lint` và `npm run build` tại `frontend/` thành công (exit code 0, 0 error).
- **Docker Compose & Smoke Test E2E**: Chạy thành công 100% qua script `scripts/smoke_test_rbac.py` trên toàn bộ 5 containers (`db`, `ai-face-service`, `minio`, `backend`, `frontend`). Đã kiểm chứng:
  - Frontend Nginx trả HTTP 200 OK.
  - Đăng nhập JWT nạp chính xác `tenantId`, danh sách `roles` và `permissions`.
  - API `/permissions`, `/roles`, `/job-titles/{id}/permissions` hoạt động chuẩn xác.
  - Phân tách nhiệm vụ (SoD) hoạt động thực tế: `SYS_ADMIN` không có quyền xem lương; `CHIEF_ACCOUNTANT` có quyền khóa sổ; `PAYROLL_SPECIALIST` chỉ có quyền tính lương.
  - Thao tác cập nhật quyền cho chức danh qua PUT API thành công.
  - Bảo vệ bảo mật (Negative test) chặn request không token bằng HTTP 403 Forbidden.
- **Kiểm thử tự động Phân hóa Giao diện E2E (`scripts/test_all_roles_ui.py`)**: Đạt 100% Pass trên toàn bộ 6 vai trò:
  1. `ROLE_ADMIN` (`admin@congty.com`): Cổng Quản Trị Hệ Thống, ẨN Bảng lương (SoD), nút Thêm ca & Thêm chi nhánh hiển thị.
  2. `ROLE_EXECUTIVE` (`ceo@demo.local`): Cổng Điều Hành Ban Lãnh Đạo, hiện Bảng lương giám sát, ẩn xếp ca chi tiết, hiển thị khối cấp cao CƠ CẤU TỔ CHỨC.
  3. `ROLE_LINE_MANAGER` (`manager.hn@demo.local`): Cổng Quản Lý Đơn Vị, phê duyệt đơn từ, phân công ca, ẩn Audit IT.
  4. `ROLE_HR_PAYROLL` Maker (`cb.specialist@demo.local`): Chuyên viên C&B, badge Maker, nút Tính toán lại & Xuất Excel, ẩn nút Khóa sổ.
  5. `ROLE_HR_PAYROLL` Checker (`chief.accountant@demo.local`): Kế toán trưởng, badge Checker, nút Khóa sổ kỳ lương.
  6. `ROLE_EMPLOYEE` (`employee.hn@demo.local`): Cổng Nhân Viên Cá Nhân, chỉ có điểm danh & đơn từ, chặn truy cập trang quản trị.
- Tương thích ngược 100%: người dùng chưa chuyển đổi vẫn giữ nguyên `users.role` và fallback quyền tự động.
- 95% nhân sự nhận quyền tự động theo Chức danh (Job Title), loại bỏ việc Admin phải phân quyền thủ công từng tài khoản.

