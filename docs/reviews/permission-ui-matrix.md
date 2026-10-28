# Ma trận vai trò → route → permission → giao diện

Cập nhật: 2026-10-23. **Nguồn chạy thật:** `frontend/src/config/roleUiMap.tsx` (role, component, route, menu, permission, trang đầu). Tài liệu này ghi kết quả rà soát và khoảng trống; chưa phải xác nhận đăng nhập từng tài khoản demo.

Ngày hợp nhất tài liệu: 2026-10-25. Bảng role, route và permission cùng nằm ở đây; thay đổi UI/quyền cần sửa một ma trận này. Dữ liệu rà soát nguồn vẫn mang mốc 2026-10-23 cho đến khi được kiểm chứng lại.

## Nguồn và cách đọc

- Nguồn role mặc định: `V20__implement_authority_sources_and_scope_engine.sql` (104 mã quyền xuất hiện trong file, gồm quyền nền tảng/multi tenant cũ). Grant hiệu lực khi đăng nhập vẫn lấy từ `permission_grants`.
- Contract API: `openapi.yaml`; route và nút: `frontend/src`. `Có UI` chỉ có nghĩa có màn hình/thao tác trong source, chưa phải xác nhận runtime hoặc bảo đảm scope backend.
- `Một phần`: có màn hình đọc hoặc nút tương tự nhưng chưa thể coi toàn bộ permission là workflow hoàn chỉnh. `Thiếu contract`: OpenAPI chưa đủ endpoint hoặc schema để tạo thao tác an toàn.
- Nhóm menu trong `roleUiMap.tsx` phản ánh miền permission của route: hai route chấm công thuộc **Chấm công**, lịch tuần thuộc **Lịch làm việc**, đơn/đổi ca/giải trình thuộc **Đơn từ**, hồ sơ thuộc **Cá nhân**. Tên nhóm chỉ giúp điều hướng; grant hiệu lực mới quyết định route và thao tác.

## Role → trang đầu → các màn hình có lối vào

| Role | Trang đầu theo grant mặc định | Cổng cá nhân | Cổng nghiệp vụ / quản trị |
| --- | --- | --- | --- |
| `ROLE_EMPLOYEE` | `/employee/dashboard` | Điểm danh, Lịch sử công, Lịch làm việc, Đơn từ, Thông tin cá nhân | Không có |
| `ROLE_LINE_MANAGER` / `ROLE_MANAGER` | `/admin/dashboard` | Năm mục cá nhân | Tổng quan; Hồ sơ nhân sự; Phân công ca; Bảng chấm công; Bảng công kỳ; Phê duyệt đơn từ; Nhật ký kiểm toán |
| `ROLE_HR_OFFICER` | `/admin/dashboard` | Năm mục cá nhân | Tổng quan; Hồ sơ nhân sự; Thêm nhân viên; Chi nhánh; Phòng ban; Phân công ca và định biên phòng ban; Bảng chấm công; Bảng công kỳ; Phê duyệt đơn từ; Tạm ứng lương (xem chính sách); Chính sách và ngày nghỉ |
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
| Phê duyệt đơn từ `/admin/leaves` | `leave:read*` / `leave:approve*` / `leave:policy_manage` / `correction:approve` / `shift:swap_approve` | — | Có | Có | Có | Có | — |
| Bảng lương `/admin/payroll` | `payroll:read_all` / `calculate` / `verify` / `reject` / `approve` / `sign_lock` | — | — | — | Có | Có | — |
| Tạm ứng lương `/admin/advances` | `payroll:read_all` / `payroll:adjustment_create` / `payroll:hr_confirm` / `disbursement:create` / `salary-advance:policy_manage` | — | — | Có | Có | Có | — |
| Nhật ký `/admin/audit-logs` | `audit:read` / `audit:read_tenant` / `audit:read_platform` | — | Có | — | — | Có | Có |
| Chính sách/cấu hình `/admin/metadata` | `system:config` / `holiday:manage` / `leave:policy_manage` | — | — | Có | — | Có | Có |
| Vai trò `/admin/roles` | `role:manage` | — | — | — | — | — | Có |
| Giám sát `/admin/system-monitoring` | `system:config` | — | — | — | — | — | Có |

`*` Quyền `user:create` cho IT được cấp ở V29, không có trong danh sách V20 ban đầu. `read*`/`approve*` trong cột permission là cách viết gọn; danh sách mã chính xác nằm trong `roleUiMap.tsx` và bảng quyền theo phân hệ bên dưới.

## Map quyền theo phân hệ

| Permission | UI / route | Trạng thái và phần còn thiếu |
| --- | --- | --- |
| `attendance:checkin`, `attendance:read_own` | `/employee/dashboard`, `/employee/history` | Có UI điểm danh và trang 30 bản ghi chấm công gần nhất; menu và route lịch sử cần `attendance:read_own`. |
| `attendance:read`, `attendance:read_all`, `attendance:read_dept`, `attendance:read_scope` | `/admin/attendance` | Có UI bản ghi; phạm vi bản ghi do backend kiểm soát. |
| `attendance:approve_remote` | `/admin/attendance` | Có UI duyệt/từ chối. |
| `attendance:export` | Chưa có lối vào riêng | Một phần: nút xuất tại dashboard hiện kiểm `report:export`, cần xác định contract/scope riêng cho xuất chấm công. |
| `audit:read`, `audit:read_tenant`, `audit:read_platform` | `/admin/audit-logs` | Có UI xem; tên quyền legacy `read_tenant` cần rà sau gỡ tenant. |
| `correction:submit` | `/employee/leaves` | Có UI giải trình. |
| `correction:approve` | `/admin/leaves` | Có UI duyệt/từ chối. |
| `holiday:manage` | `/admin/metadata` → Ngày nghỉ lễ | Có UI; tab và API chỉ tải khi có grant. |
| `leave:submit`, `leave:submit_own`, `leave:read_own` | `/employee/leaves` | Có UI tạo/xem đơn, đăng ký OT qua nửa đêm tối đa 4 giờ theo ngày giờ thực. |
| `leave:read`, `leave:read_all`, `leave:read_scope`, `leave:approve`, `leave:approve_ot` | `/admin/leaves` | Có UI đọc/duyệt; nút duyệt OT chỉ hiện với `requestKind=OVERTIME` và grant tương ứng. Backend vẫn phải kiểm scope. |
| `leave:cancel_own` | `/employee/leaves` | Có thao tác rút đơn chờ hoặc hủy đơn đã duyệt; hủy đơn đã duyệt yêu cầu lý do. UI báo lỗi khi kỳ công đã khóa hoặc trạng thái đã đổi; chưa nghiệm thu với dữ liệu thật. |
| `leave:policy_manage` | `/admin/metadata` → Chính sách nghỉ phép; `/admin/leaves` → xác nhận quyền phép năm, hồ sơ nghỉ chế độ và chính sách OT | Có UI chọn nhân viên, xem số dư cũ, xác minh mốc thâm niên/nhóm định mức, chốt số tháng đủ điều kiện và số dư đã đối chiếu; form chính sách OT chọn loại ngày và DAY/NIGHT theo OpenAPI V58. Cần kiểm phạm vi dữ liệu và MySQL thực. |
| `payroll:hr_confirm` | `/admin/payroll` → Nhân sự xác nhận/trả lại bảng lương | Role HR có lối vào khi được cấp grant; nút chỉ hiện sau thẩm tra, trước khi Giám đốc phê duyệt. Chưa nghiệm thu runtime. |
| `salary-advance:policy_manage` | `/admin/advances` → Chính sách tạm ứng | Người có grant xem lịch sử và ban hành hạn mức hiệu lực theo ngày, kèm căn cứ công ty. Nhân viên xem hạn mức kỳ đã chọn tại `/employee/compensation`; HR có lối đọc chính sách tại `/admin/advances` qua `payroll:hr_confirm`. Không cho gửi đơn nếu kỳ chưa có chính sách. |
| `shift:swap_propose` | `/employee/leaves` | Có form gửi yêu cầu; schema submit trong OpenAPI chỉ khai báo map tổng quát, cần làm rõ hợp đồng request. |
| `shift:swap_accept` | `/employee/leaves` | Có nút xác nhận/từ chối và API danh sách lời mời đồng nghiệp; chưa kiểm runtime. |
| `shift:swap_approve` | `/admin/leaves` → Đổi ca | Có UI từ chối theo quyền duyệt; nút duyệt và ghi lịch còn cần `schedule:assign` đúng scope của cả hai nhân viên. |
| `schedule:read_own`, `schedule:read`, `schedule:assign` | `/employee/schedule`; `/admin/schedules` cho quyền phân ca | Có trang lịch tuần cá nhân. Backend lọc theo phạm vi `schedule:read`/`schedule:assign` hoặc chính chủ với `schedule:read_own`; UI chỉ hiển thị bản ghi của người đăng nhập. `shift:read` vẫn chưa có trang danh mục ca chỉ đọc. |
| `shift:write` | `/admin/shifts` | Admin định nghĩa tên và giờ ca; không có thao tác phân công hoặc định biên. V33 cấp grant mặc định cho Admin, thu khỏi bundle HR; grant tùy chỉnh khác vẫn theo runtime. |
| `schedule:assign` | `/admin/schedules` | Quản lý đơn vị/nhân sự phân ca và đặt định biên theo phòng ban × ca; API kiểm scope từng phòng ban/nhân viên. Đơn đổi ca chỉ kiểm định biên khi duyệt. |
| `timesheet:confirm_dept`, `timesheet:reject_dept`, `timesheet:lock_company`, `timesheet:unlock`, `timesheet:read_locked` | `/admin/timesheets` | Có UI kỳ công, xác nhận/trả phòng ban, khóa/mở và xem số liệu. Cần kiểm scope thực tế theo tài khoản. |
| `org:write` | `/admin/branches`, `/admin/departments` | Có UI quản lý cơ cấu. |
| `org:read` | Chưa có route đọc riêng | Một phần: dữ liệu tổ chức xuất hiện trong nhiều form nhưng chưa có trang chỉ đọc. |
| `user:read`, `user:read_core`, `user:create`, `user:update`, `user:delete`, `user:reset_password` | `/admin/users`, `/admin/users/add` | Có UI quản lý hồ sơ; form tạo/sửa không nhận các khoản lương, phụ cấp, bảo hiểm tùy ý. Quyết định lương xem và xử lý tại `/admin/compensation` theo quyền riêng. |
| `user:read_own`, `user:update_bank_own` | `/employee/profile` | Có trang xem hồ sơ cá nhân và cập nhật ngân hàng của chính người đăng nhập. Ngân hàng được chọn từ danh mục VietQR, gửi cả tên và BIN; GET `/api/v1/profile` và PUT `/api/v1/profile/bank-account` kiểm quyền riêng, số tài khoản trả về được che bớt. Chưa xác nhận runtime bằng tài khoản demo. |
| `user:lock`, `user:reset_pwd_tech` | Chưa có thao tác riêng | Một phần: đã bỏ quyền khóa khỏi nút xóa. Cần endpoint khóa và reset kỹ thuật riêng để nối UI đúng nghĩa. |
| `role:manage` | `/admin/roles` | Có UI tạo/sửa/xóa vai trò tùy chỉnh và chọn quyền. |
| `system:config` | `/admin/metadata`, `/admin/system-monitoring` | Có UI cấu hình/giám sát. |
| `report:executive`, `report:department`, `report:export` | `/admin/dashboard` | Một phần: dashboard chung, chưa tách báo cáo theo scope; nút xuất phụ thuộc `report:export`. |
| `payroll:read_all`, `payroll:calculate`, `payroll:verify`, `payroll:approve`, `payroll:export_unc`, `disbursement:create`, `disbursement:sign_approve` | `/admin/payroll`, `/admin/disbursements` | Bảng lương mới dùng kỳ/revision theo phạm vi, cho tính/thẩm tra/phê duyệt theo grant; lệnh chi tách route/action theo quyền. `payroll:export`, `payroll:sign_lock` của luồng cũ chưa có lối tương đương trong workflow mới. |

### Quyền chưa có workflow hoàn chỉnh

| Nhóm quyền | Permission | Rào cản hiện tại |
| --- | --- | --- |
| Hồ sơ tự phục vụ còn thiếu | `user:update_contact_own`, `user:request_info_change`, `user:read_bank_details` | Hồ sơ và cập nhật ngân hàng đã có; chưa có dữ liệu/contract cập nhật liên hệ, yêu cầu sửa thông tin hoặc xem đầy đủ số tài khoản theo quyền riêng. |
| Nhân sự nâng cao | `user:import`, `user:onboard`, `user:profile_update`, `face:manage`, `face:verify_manage`, `face:register_first`, `face:request_reregister` | Chỉ có endpoint trích xuất ảnh quản trị; thiếu contract luồng xác minh/onboarding và tự đăng ký. |
| Lương cá nhân và hợp đồng | `payroll:read_own`, `contract:salary_read`, `contract:salary_propose`, `salary:change_approve` | `/admin/compensation` chọn nhân viên qua `/compensation/employees?permission=<grant>` cho từng action/scope, xem lịch sử quyết định lương, đề xuất và duyệt theo grant; người đề xuất không tự duyệt. `/employee/compensation` dùng `GET /api/v1/compensation/me` và `/payroll/workflow/my/payslips` để xem lương, bảo hiểm và phiếu lương đã duyệt theo `payroll:read_own`; chưa xác nhận toàn luồng bằng tài khoản demo tại runtime. |
| Workflow lương | `payroll:verify`, `payroll:approve`, `payroll:reopen`, `payroll:adjustment_create`, `payroll:confirm_paid`, `payroll:dispute_handle`, `payroll:reconcile_paid`, `disbursement:create` | `/admin/payroll` chọn kỳ/revision để tính, thẩm tra và phê duyệt; `/admin/advances` tạo hộ/duyệt/từ chối tạm ứng, xem chính sách, gửi yêu cầu chi thành PROCESSING rồi nạp kết quả ngân hàng có chữ ký. Chỉ kết quả đã chi thành công mới được coi là tiền đã ứng. Các hành động mở lại và tranh chấp chưa có UI/contract đầy đủ. |
| Lệnh chi | `disbursement:create`, `disbursement:sign_approve`, `payroll:export_unc`, `payroll:reconcile_paid` | `/admin/disbursements` chọn revision đã duyệt trong phạm vi đầy đủ từ kỳ lương; tạo, ký, ghi nhận xuất, nạp phản hồi ngân hàng ký số và thử lại các khoản FAILED của lần chi đang hoạt động theo `activeAttempt`. Dòng SUCCESS lịch sử được giữ nguyên. `export-unc` trong OpenAPI trả order, không trả file tải xuống. Chưa kiểm tra runtime với tài khoản demo. |
| Cơ cấu/chính sách | `org:device_location_manage`, `org:structure_propose`, `org:structure_approve`, `shift:policy_propose`, `shift:policy_approve`, `approval:delegate` | Chưa có contract đề xuất/phê duyệt/ủy quyền riêng. |
| Báo cáo chuyên biệt | `report:branch`, `report:payroll_summary` | OpenAPI chưa có endpoint báo cáo chuyên biệt tương ứng. |
| Role assignment | `role:assign_standard`, `role:assign_privileged_propose`, `role:assign_privileged_approve` | Chỉ có POST gán danh sách role; thiếu GET role assignment hiện tại để tránh ghi đè và thiếu luồng đề xuất/duyệt. |
| Cấu hình ngân hàng | `bank:config`, `bank:config_propose`, `bank:config_approve` | Chưa có endpoint theo quyền. |
| Legacy nền tảng | `platform:break_glass`, `platform:monitoring`, `tenant:create`, `tenant:read_all`, `tenant:update`, `tenant:update_status`, `tenant:assign_admin` | Còn trong migration V20; không có UI sau quyết định một doanh nghiệp, cần dọn nguồn RBAC riêng. |

## Quy tắc triển khai tiếp

1. Mỗi quyền hành động cần nút/form đúng nghĩa, route guard, điều kiện theo grant và API contract rõ ràng; trang đọc chung không được tính là đủ.
2. Không dùng role code làm bypass quyền; backend quyết định phạm vi dữ liệu và chống tự duyệt.
3. Không tạo nút giả cho quyền chưa có endpoint. Khi Backend bổ sung OpenAPI generated, nối UI rồi chuyển trạng thái từng dòng sang `Có UI` sau xác minh runtime.
