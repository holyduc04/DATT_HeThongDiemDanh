# Bản đồ vai trò → giao diện

Cập nhật: 2026-10-23. **Nguồn chạy thật:** `frontend/src/config/roleUiMap.tsx` (role, component, route, menu, permission, trang đầu). Tài liệu này ghi kết quả rà soát và khoảng trống; chưa phải xác nhận đăng nhập từng tài khoản demo.

## Cách đọc và nguồn

- Role mặc định và permission bundle: `V20__implement_authority_sources_and_scope_engine.sql`; quyền `user:create` của `ROLE_ADMIN` được bổ sung ở V29; `ROLE_SUPER_ADMIN` nền tảng đã nghỉ ở V30.
- Route/guard: `frontend/src/App.jsx`; khung và menu chung cho mọi role: `frontend/src/components/layout/WorkspaceLayout.jsx`; catalogue component/route/permission: `frontend/src/config/roleUiMap.tsx`; trang đầu: `frontend/src/utils/navigation.js`; API contract: `openapi.yaml`.
- Cả sáu role dùng cùng sidebar, header, khoảng nội dung và hành vi mobile. Các cột cá nhân/nghiệp vụ dưới đây là nhóm chức năng trong cùng giao diện, không phải hai thiết kế riêng.
- Sidebar dùng cặp `UI_ROUTES.portal` và `UI_ROUTES.section` để tạo nhóm có thể mở/thu; chỉ có route có grant mới xuất hiện. Các route tự phục vụ chia thành **Chấm công** (`attendance:*`), **Lịch làm việc** (`schedule:*`), **Đơn từ** (`leave:*`, `correction:submit`, `shift:swap_*`) và **Cá nhân** (`user:read_own`). Nhóm chứa trang hiện tại tự mở; các role nghiệp vụ thấy bốn nhóm tự phục vụ sau các nhóm nghiệp vụ. Không thêm “của tôi” vào tên nhóm vì route tự phục vụ vốn đã theo tài khoản đăng nhập.
- **Role chỉ mô tả bộ quyền dự kiến.** UI và API phải dựa vào `permission_grants` hiệu lực của tài khoản. Một tài khoản có thể có nhiều role, grant tùy chỉnh, hoặc grant bị thu hồi. Dấu **Có lối vào** bên dưới chỉ có nghĩa menu và route xuất hiện khi có permission; chưa chứng minh toàn bộ thao tác trong trang hoạt động.
- `ROLE_MANAGER` dùng cùng bundle với `ROLE_LINE_MANAGER`. `ROLE_HR_PAYROLL` là mã hiển thị legacy, không có bundle riêng trong V20; phải đọc grant thực tế, không suy ra quyền từ tên role này.

## Role → trang đầu → các màn hình có lối vào

| Role | Trang đầu theo grant mặc định | Cổng cá nhân | Cổng nghiệp vụ / quản trị |
| --- | --- | --- | --- |
| `ROLE_EMPLOYEE` | `/employee/dashboard` | Điểm danh, Lịch sử công, Lịch làm việc, Đơn từ, Thông tin cá nhân | Không có |
| `ROLE_LINE_MANAGER` / `ROLE_MANAGER` | `/admin/dashboard` | Năm mục cá nhân | Tổng quan; Hồ sơ nhân sự; Phân công ca; Bảng chấm công; Bảng công kỳ; Phê duyệt đơn từ; Nhật ký kiểm toán |
| `ROLE_HR_OFFICER` | `/admin/dashboard` | Năm mục cá nhân | Tổng quan; Hồ sơ nhân sự; Thêm nhân viên; Chi nhánh; Phòng ban; Phân công ca và định biên phòng ban; Bảng chấm công; Bảng công kỳ; Phê duyệt đơn từ; Chính sách và ngày nghỉ |
| `ROLE_PAYROLL_OFFICER` | `/admin/payroll` | Năm mục cá nhân | Quản lý bảng lương; Hồ sơ nhân sự; Bảng chấm công; Bảng công kỳ; Phê duyệt đơn từ |
| `ROLE_EXECUTIVE` | `/admin/dashboard` | Năm mục cá nhân | Tổng quan; Hồ sơ nhân sự; Bảng chấm công; Bảng công kỳ; Phê duyệt đơn từ; Quản lý bảng lương; Nhật ký kiểm toán; Chính sách phép |
| `ROLE_ADMIN` | `/admin/system-monitoring` | Năm mục cá nhân | Giám sát hệ thống; Hồ sơ nhân sự; Thêm nhân viên; Khung giờ ca; Bảng chấm công; Nhật ký kiểm toán; Cấu hình hệ thống; Quản lý vai trò |

**Năm mục cá nhân** là `/employee/dashboard`, `/employee/history`, `/employee/schedule`, `/employee/leaves`, `/employee/profile`. Các tài khoản demo đa role chỉ thấy mục có grant hiệu lực. Đường dẫn đầu là kết quả của thứ tự ưu tiên trong `ROLE_UI_MAP`, sau khi lọc theo grant; nếu grant thay đổi thì trang đầu cũng có thể thay đổi.

Bộ demo hiện có bảy tài khoản đại diện sáu role: `admin@congty.com`, `ceo@demo.local`, `manager.hn@demo.local`, `nhung.dh@demo.local`, `cb.specialist@demo.local`, `chief.accountant@demo.local`, `employee.hn@demo.local`. Hai tài khoản kế toán cùng thuộc `ROLE_PAYROLL_OFFICER`; tên Maker/Checker không tạo thêm role hoặc quyền tự động.

## Route → permission → role dự kiến

`Có` = role mặc định có ít nhất một permission của menu và route. Quyền ghi riêng trong một trang vẫn phải kiểm tra ở nút/form. `—` = bundle mặc định không mở route. Bảng này không cấp quyền.

| Màn hình | Permission mở route/menu | NV | QL | NS | Lương | BGĐ | IT |
| --- | --- | :---: | :---: | :---: | :---: | :---: | :---: |
| Điểm danh `/employee/dashboard` | `attendance:checkin` hoặc `attendance:read_own` ở menu và route | Có | Có | Có | Có | Có | Có |
| Lịch sử `/employee/history` | `attendance:read_own` | Có | Có | Có | Có | Có | Có |
| Lịch làm việc `/employee/schedule` | `schedule:read_own` / `schedule:read` / `schedule:assign` | Có | Có | Có | Có | Có | Có |
| Đơn từ `/employee/leaves` | `leave:read_own` / `leave:submit` / `leave:submit_own` / `shift:swap_propose` / `shift:swap_accept` / `correction:submit` | Có | Có | Có | Có | Có | Có |
| Thông tin cá nhân `/employee/profile` | `user:read_own`; sửa ngân hàng cần thêm `user:update_bank_own` | Có | Có | Có | Có | Có | Có |
| Tổng quan `/admin/dashboard` | `report:executive` / `report:department` | — | Có | Có | — | Có | — |
| Hồ sơ nhân sự `/admin/users` | `user:read_core` / `user:read` | — | Có | Có | Có | Có | Có |
| Thêm nhân viên `/admin/users/add` | `user:create` | — | — | Có | — | — | Có* |
| Chi nhánh `/admin/branches` | `org:write` | — | — | Có | — | — | — |
| Phòng ban `/admin/departments` | `org:write` | — | — | Có | — | — | — |
| Phân công ca `/admin/schedules` | `schedule:assign` | — | Có | Có | — | — | — |
| Khung giờ ca `/admin/shifts` | `shift:write` | — | — | — | — | — | Có |
| Bảng chấm công `/admin/attendance` | `attendance:read*` theo route hoặc `attendance:approve_remote` | — | Có | Có | Có | Có | Có |
| Bảng công kỳ `/admin/timesheets` | `timesheet:read_locked` / `confirm_dept` / `reject_dept` / `lock_company` / `unlock` | — | Có | Có | Có | Có | — |
| Phê duyệt đơn từ `/admin/leaves` | `leave:read*` / `leave:approve*` / `correction:approve` / `shift:swap_approve` | — | Có | Có | Có | Có | — |
| Bảng lương `/admin/payroll` | `payroll:read_all` / `calculate` / `verify` / `reject` / `approve` / `sign_lock` | — | — | — | Có | Có | — |
| Nhật ký `/admin/audit-logs` | `audit:read` / `audit:read_tenant` / `audit:read_platform` | — | Có | — | — | Có | Có |
| Chính sách/cấu hình `/admin/metadata` | `system:config` / `holiday:manage` / `leave:policy_manage` | — | — | Có | — | Có | Có |
| Vai trò `/admin/roles` | `role:manage` | — | — | — | — | — | Có |
| Giám sát `/admin/system-monitoring` | `system:config` | — | — | — | — | — | Có |

`*` Quyền `user:create` cho IT được cấp ở V29, không có trong danh sách V20 ban đầu. `read*`/`approve*` trong cột permission là cách viết gọn; danh sách mã chính xác nằm trong `roleUiMap.tsx` và `permission-ui-matrix.md`.

## Quyền được cấp nhưng UI chưa hoàn chỉnh

| Role bị ảnh hưởng | Quyền / nhu cầu | Trạng thái hiện tại |
| --- | --- | --- |
| Cả sáu role | `user:update_contact_own`, `user:request_info_change`, `payroll:read_own`, `face:register_first`, `face:request_reregister`, `leave:cancel_own` | Hồ sơ và sửa ngân hàng đã có. Cập nhật liên hệ và các workflow còn lại chưa có; không tính bảng lương toàn doanh nghiệp là phiếu lương cá nhân. |
| Nhân viên và các role có `shift:read` | Xem danh mục ca chỉ đọc | Lịch cá nhân đã có, nhưng chưa có trang chỉ đọc danh mục ca theo `shift:read`. |
| Quản lý đơn vị | `approval:delegate`, `org:read`, `shift:read` | Chưa có luồng ủy quyền; các quyền đọc cơ cấu/ca không có trang chỉ đọc riêng. Phải kiểm tra scope phòng ban của các trang hiện có. |
| Nhân sự | `user:import`, `user:onboard`, `user:profile_update`, `face:verify_manage`, `contract:salary_propose`, `org:structure_propose`, `shift:policy_propose`, `role:assign_privileged_propose` | Chưa có workflow đúng nghĩa; một số API cần contract rõ trước khi nối UI. |
| Kế toán lương | `payroll:verify`, `payroll:reject`, `payroll:confirm_paid`, `payroll:adjustment_create`, `payroll:dispute_handle`, `payroll:reconcile_paid`, `disbursement:create`, `report:payroll_summary` | Trang bảng lương hiện hữu chỉ bao phủ một phần; cần đối chiếu từng hành động với run/revision và contract. Chưa có báo cáo quỹ lương riêng. |
| Ban giám đốc | `org:structure_approve`, `shift:policy_approve`, `salary:change_approve`, `payroll:reopen`, `disbursement:sign_approve`, `role:assign_privileged_approve`, `bank:config_approve` | Chưa có luồng duyệt tương ứng; bảng lương/chính sách đang có không chứng minh các quyền này đã dùng được. |
| Quản trị IT | `user:lock`, `user:reset_pwd_tech`, `role:assign_standard`, `org:device_location_manage`, `bank:config` | Chưa có thao tác/luồng riêng đúng permission; `role:manage` chỉ quản lý định nghĩa role, không tương đương cấp role cho người dùng. |

Danh sách chi tiết theo **từng permission** nằm ở [permission-ui-matrix.md](permission-ui-matrix.md). IL-037 vẫn mở cho đến khi các quyền cần dùng có đủ menu, route, thao tác, API contract và xác minh với tài khoản demo.

## Quy tắc giữ bản đồ đồng bộ

1. Khi thêm/sửa role hoặc grant mặc định: cập nhật `ROLE_UI_MAP` và `UI_ROUTES` trong `frontend/src/config/roleUiMap.tsx`, rồi đối chiếu lại bảng role và ma trận route ở tài liệu này. Component, menu, trang đầu và guard đọc từ file `.tsx`; mọi role dùng `WorkspaceLayout.jsx`.
2. Khi thêm route/action: ghi permission ở đây và `permission-ui-matrix.md`; chỉ đánh dấu hoàn chỉnh sau khi xác minh menu → route → nút/form → API → scope dữ liệu bằng tài khoản đại diện.
3. Role tùy chỉnh hoặc tài khoản nhiều role phải dựa vào grant trả về khi đăng nhập. Không dùng bảng này làm logic cấp quyền frontend/backend.
4. Sau khi DB đổi migration, đối chiếu lại grant hiệu lực; không lấy bảng V20 làm bằng chứng rằng môi trường đang chạy đã cập nhật.
