# Ma trận vai trò → route → permission → giao diện

Cập nhật: 2026-10-28. **Nguồn chạy thật:** `frontend/src/config/roleUiMap.tsx` (role, component, route, menu, permission, trang đầu). Tài liệu này ghi kết quả rà soát và khoảng trống; chưa phải xác nhận đăng nhập từng tài khoản demo.

Ngày hợp nhất tài liệu: 2026-10-25. Bảng role, route và permission cùng nằm ở đây; thay đổi UI/quyền cần sửa một ma trận này. Dữ liệu rà soát nguồn vẫn mang mốc 2026-10-23 cho đến khi được kiểm chứng lại.

## Nguồn và cách đọc

- Nguồn role mặc định: `V20__implement_authority_sources_and_scope_engine.sql` (104 mã quyền xuất hiện trong file, gồm quyền nền tảng/multi tenant cũ). Grant hiệu lực khi đăng nhập vẫn lấy từ `permission_grants`.
- Contract API: `openapi.yaml`; route và nút: `frontend/src`. `Có UI` chỉ có nghĩa có màn hình/thao tác trong source, chưa phải xác nhận runtime hoặc bảo đảm scope backend.
- `Một phần`: có màn hình đọc hoặc nút tương tự nhưng chưa thể coi toàn bộ permission là workflow hoàn chỉnh. `Thiếu contract`: OpenAPI chưa đủ endpoint hoặc schema để tạo thao tác an toàn.
- Nhóm menu trong `roleUiMap.tsx` phản ánh miền permission của route: hai route chấm công thuộc **Chấm công**, lịch tuần thuộc **Lịch làm việc**, đơn/đổi ca/giải trình thuộc **Đơn từ**, hồ sơ thuộc **Cá nhân**. Tên nhóm chỉ giúp điều hướng; grant hiệu lực mới quyết định route và thao tác.

## Role → trang đầu → các màn hình có lối vào

| Role | Trang đầu theo grant mặc định | Cổng cá nhân | Cổng nghiệp vụ / quản trị |
| --- | --- | --- | --- |
| `ROLE_EMPLOYEE` | `/employee/dashboard` | Điểm danh, Lịch sử công, Lịch làm việc, Đơn từ, Đơn sau kỳ lương, Thông tin cá nhân, Lương và bảo hiểm của tôi | Không có |
| `ROLE_LINE_MANAGER` / `ROLE_MANAGER` | `/manager/dashboard` | Bảy mục cá nhân | Portal `/manager`: Tổng quan; Hồ sơ nhân sự; Phân công ca; Bảng chấm công; Bảng công kỳ; Phê duyệt đơn từ; Nhật ký kiểm toán |
| `ROLE_HR_OFFICER` | `/hr/dashboard` | Bảy mục cá nhân | Portal `/hr`: nhân sự, tổ chức, ca, chấm công, đơn từ, tiếp nhận đơn muộn, phần HR trong bảng lương/kỳ điều chỉnh, tạm ứng, lương chế độ và chính sách |
| `ROLE_PAYROLL_OFFICER` / `ROLE_HR_PAYROLL` | `/payroll/payroll` | Bảy mục cá nhân | Portal `/payroll`: bảng lương, kỳ điều chỉnh, tạm ứng, lệnh chi, lương chế độ và các màn đối chiếu nhân sự/công/đơn theo grant |
| `ROLE_EXECUTIVE` | `/executive/dashboard` | Bảy mục cá nhân | Portal `/executive`: tổng quan, phê duyệt công/đơn/lương/kỳ điều chỉnh, ký lệnh chi, chính sách và kiểm toán theo grant |
| `ROLE_ADMIN` | `/admin/system-monitoring` | Không có | Portal `/admin`: thêm tài khoản, giám sát hệ thống, nhật ký kỹ thuật và quản lý vai trò. Không có chấm công, duyệt đơn, bảng lương, kỳ điều chỉnh hoặc lệnh chi. |

**Bảy mục cá nhân** là các route `/employee/*`: điểm danh, lịch sử công, lịch làm việc, đơn từ, đơn sau kỳ lương, thông tin cá nhân, lương và bảo hiểm của tôi. Admin IT không nhận baseline tự phục vụ vì đây là tài khoản kỹ thuật. Khi tạo tài khoản, chức danh gán role mặc định; runtime dùng role đó làm baseline portal và grant hiệu lực tiếp tục lọc menu, route, action. Cấp nhầm grant nghiệp vụ cho admin không làm xuất hiện chức năng nghiệp vụ.

Các component có thể dùng chung giữa các portal để đồng bộ thiết kế, nhưng URL không dùng chung `/admin`: quản lý dùng `/manager/*`, HR dùng `/hr/*`, kế toán dùng `/payroll/*`, Ban Giám đốc dùng `/executive/*`. Guard kiểm tra đồng thời role baseline và permission.

Bộ demo hiện có bảy tài khoản đại diện sáu role: `admin@congty.com`, `ceo@demo.local`, `manager.hn@demo.local`, `nhung.dh@demo.local`, `cb.specialist@demo.local`, `chief.accountant@demo.local`, `employee.hn@demo.local`. Hai tài khoản kế toán cùng thuộc `ROLE_PAYROLL_OFFICER`; tên Maker/Checker không tạo thêm role hoặc quyền tự động.

## Route → permission → role dự kiến

`Có` = role mặc định có ít nhất một permission của menu và route. Quyền ghi riêng trong một trang vẫn phải kiểm tra ở nút/form. `—` = bundle mặc định không mở route. Bảng này không cấp quyền.

| Màn hình | Permission mở route/menu | NV | QL | NS | Lương | BGĐ | IT |
| --- | --- | :---: | :---: | :---: | :---: | :---: | :---: |
| Điểm danh `/employee/dashboard` | `attendance:checkin` hoặc `attendance:read_own` ở menu và route | Có | Có | Có | Có | Có | — |
| Lịch sử `/employee/history` | `attendance:read_own` | Có | Có | Có | Có | Có | — |
| Lịch làm việc `/employee/schedule` | `schedule:read_own` / `schedule:read` / `schedule:assign` | Có | Có | Có | Có | Có | — |
| Đơn từ `/employee/leaves` | `leave:read_own` / `leave:submit` / `leave:submit_own` / `shift:swap_propose` / `shift:swap_accept` / `correction:submit` | Có | Có | Có | Có | Có | — |
| Đơn sau kỳ lương `/employee/late-requests` | `leave:submit` / `leave:submit_own` / `correction:submit` | Có | Có | Có | Có | Có | — |
| Thông tin cá nhân `/employee/profile` | `user:read_own`; sửa ngân hàng cần thêm `user:update_bank_own` | Có | Có | Có | Có | Có | — |
| Lương và bảo hiểm của tôi `/employee/compensation` | `payroll:read_own`; gửi tạm ứng cần thêm `salary-advance:submit_own` | Có | Có | Có | Có | Có | — |
| Tổng quan `/{manager|hr|executive}/dashboard` | `report:executive` / `report:department` | — | Có | Có | — | Có | — |
| Hồ sơ nhân sự `/{manager|hr|payroll|executive}/users` | `user:read_core` / `user:read` | — | Có | Có | Có | Có | — |
| Thêm nhân viên `/hr/users/add`, `/admin/users/add` | `user:create` | — | — | Có | — | — | Có* |
| Chi nhánh `/{hr|admin}/branches` | `org:read` / `org:write` | — | — | Có (chỉ xem) | — | — | Có (toàn quyền) |
| Phòng ban `/{hr|admin}/departments` | `org:read` / `org:write` | — | — | Có (chỉ xem) | — | — | Có (toàn quyền) |
| Phân công ca `/{manager|hr}/schedules` | `schedule:assign` | — | Có | Có | — | — | — |
| Khung giờ ca `/hr/shifts` | `shift:write` | — | — | Có | — | — | — |
| Bảng chấm công `/{manager|hr|payroll|executive}/attendance` | `attendance:read*` theo route hoặc `attendance:approve_remote` | — | Có | Có | Có | Có | — |
| Bảng công kỳ `/{manager|hr|payroll|executive}/timesheets` | `timesheet:read_locked` / `confirm_dept` / `reject_dept` / `lock_company` / `unlock` | — | Có | Có | Có | Có | — |
| Phê duyệt đơn từ `/{manager|hr|payroll|executive}/leaves` | `leave:read*` / `leave:approve*` / `leave:policy_manage` / `correction:approve` / `shift:swap_approve` | — | Có | Có | Có | Có | — |
| Bảng lương `/{hr|payroll|executive}/payroll` | `payroll:read_all` / `calculate` / `verify` / `hr_confirm` / `approve` | — | — | Có | Có | Có | — |
| Kỳ điều chỉnh `/{hr|payroll|executive}/payroll-adjustments` | quyền lập, HR xác nhận, Giám đốc duyệt, kế toán chi/thu hồi | — | — | Có | Có | Có | — |
| Tạm ứng lương `/{hr|payroll|executive}/advances` | `salary-advance:read` / `salary-advance:approve` / `salary-advance:create_for_employee` / `disbursement:create` / `payroll:reconcile_paid` / `salary-advance:policy_manage` | — | — | Có | Có | Có | — |
| Nhật ký `/{manager|executive|admin}/audit-logs` | `audit:read` / `audit:read_tenant` / `audit:read_platform` | — | Có | — | — | Có | Có |
| Cấu hình & Master data `/{admin|executive}/metadata` | `system:config` / `holiday:manage` / `leave:policy_manage` | — | — | — | — | Có | Có |
| Vai trò `/admin/roles` | `role:manage` | — | — | — | — | — | Có |
| Giám sát `/admin/system-monitoring` | `system:config` | — | — | — | — | — | Có |

`*` Quyền `user:create` cho IT được cấp ở V29. Admin chỉ có form tạo tài khoản, không có màn hồ sơ nhân sự hoặc thao tác nghiệp vụ. `read*`/`approve*` là cách viết gọn; danh sách mã chính xác nằm trong `roleUiMap.tsx`.

## Map quyền theo phân hệ

| Permission | UI / route | Trạng thái và phần còn thiếu |
| --- | --- | --- |
| `attendance:checkin`, `attendance:read_own` | `/employee/dashboard`, `/employee/history` | Có UI điểm danh và trang 30 bản ghi chấm công gần nhất; menu và route lịch sử cần `attendance:read_own`. |
| `attendance:read`, `attendance:read_all`, `attendance:read_dept`, `attendance:read_scope` | Route `attendance` trong portal nghiệp vụ của role | Có UI bản ghi; phạm vi bản ghi do backend kiểm soát. |
| `attendance:approve_remote` | Route `attendance` trong portal nghiệp vụ của role | Có UI duyệt/từ chối. |
| `attendance:export` | Chưa có lối vào riêng | Một phần: nút xuất tại dashboard hiện kiểm `report:export`, cần xác định contract/scope riêng cho xuất chấm công. |
| `audit:read`, `audit:read_tenant`, `audit:read_platform` | Route `audit-logs` trong portal của role; `/admin/audit-logs` dành cho Admin IT | Có UI xem; tên quyền legacy `read_tenant` cần rà sau gỡ tenant. |
| `correction:submit` | `/employee/leaves` | Có UI giải trình. |
| `correction:approve` | Route `leaves` trong portal nghiệp vụ của role | Có UI duyệt/từ chối. |
| `holiday:manage` | `/admin/metadata` hoặc `/executive/metadata` → Ngày nghỉ lễ | Admin quản lý danh mục ngày lễ; tab và API chỉ tải khi có grant. |
| `leave:submit`, `leave:submit_own`, `leave:read_own` | `/employee/leaves` | Có UI tạo/xem đơn, đăng ký OT qua nửa đêm theo ngày giờ thực; backend kiểm thời lượng tối đa từ chính sách hiệu lực của từng đoạn. |
| `leave:read`, `leave:read_all`, `leave:read_scope`, `leave:approve`, `leave:approve_ot` | Route `leaves` trong portal nghiệp vụ của role | Có UI đọc/duyệt; nút duyệt OT chỉ hiện với `requestKind=OVERTIME` và grant tương ứng. Backend vẫn phải kiểm scope. |
| `leave:cancel_own` | `/employee/leaves` | Có thao tác rút đơn chờ hoặc hủy đơn đã duyệt; hủy đơn đã duyệt yêu cầu lý do. UI báo lỗi khi kỳ công đã khóa hoặc trạng thái đã đổi; chưa nghiệm thu với dữ liệu thật. |
| `leave:policy_manage` | `/admin/metadata`, `/executive/metadata`; route `leaves` tương ứng | Admin quản lý cấu hình loại phép; UI xác minh quyền phép năm và phân loại tính công/lương theo grant. |
| `payroll:hr_confirm` | `/hr/payroll` → Nhân sự xác nhận/trả lại bảng lương | Nút chỉ hiện sau thẩm tra, trước khi Giám đốc phê duyệt. Chưa nghiệm thu runtime. |
| `salary-advance:submit_own` | `/employee/compensation` | Nhân viên có grant được gửi yêu cầu tạm ứng của chính mình; quyền xem lương `payroll:read_own` không tự mở action gửi đơn. |
| `salary-advance:read`, `salary-advance:approve`, `salary-advance:create_for_employee` | Route `advances` trong portal được phép | Tách riêng quyền xem danh sách, duyệt/từ chối và tạo hộ nhân viên; không dùng `payroll:adjustment_create` hoặc `payroll:hr_confirm` thay thế. |
| `salary-advance:policy_manage` | Route `advances` trong portal được phép | Người có grant xem lịch sử và ban hành hạn mức hiệu lực; nhân viên xem hạn mức tại `/employee/compensation`. |
| `shift:swap_propose` | `/employee/leaves` | Có form gửi yêu cầu; schema submit trong OpenAPI chỉ khai báo map tổng quát, cần làm rõ hợp đồng request. |
| `shift:swap_accept` | `/employee/leaves` | Có nút xác nhận/từ chối và API danh sách lời mời đồng nghiệp; chưa kiểm runtime. |
| `shift:swap_approve` | Route `leaves` trong portal nghiệp vụ của role | Có UI từ chối theo quyền duyệt; nút duyệt và ghi lịch còn cần `schedule:assign` đúng scope của cả hai nhân viên. |
| `schedule:read_own`, `schedule:read`, `schedule:assign` | `/employee/schedule`; route `schedules` trong portal `/manager` hoặc `/hr` cho quyền phân ca | Có trang lịch tuần cá nhân. Backend lọc theo phạm vi `schedule:read`/`schedule:assign` hoặc chính chủ với `schedule:read_own`; UI chỉ hiển thị bản ghi của người đăng nhập. `shift:read` vẫn chưa có trang danh mục ca chỉ đọc. |
| `shift:write` | `/hr/shifts` | HR định nghĩa tên và giờ ca; không có thao tác phân công hoặc định biên. Admin IT không có route nghiệp vụ này. |
| `schedule:assign` | `/manager/schedules`, `/hr/schedules` | Quản lý đơn vị/nhân sự phân ca và đặt định biên theo phòng ban × ca; API kiểm scope từng phòng ban/nhân viên. Đơn đổi ca chỉ kiểm định biên khi duyệt. |
| `timesheet:confirm_dept`, `timesheet:reject_dept`, `timesheet:lock_company`, `timesheet:unlock`, `timesheet:read_locked` | Route `timesheets` trong portal nghiệp vụ của role | Có UI kỳ công, xác nhận/trả phòng ban, khóa/mở và xem số liệu. Cần kiểm scope thực tế theo tài khoản. |
| `org:read`, `org:write` | `/{hr|admin}/branches`, `/{hr|admin}/departments` | Admin quản lý thêm/sửa/xóa cơ cấu và Geofence; HR có quyền xem danh sách và cơ cấu phòng ban (chỉ đọc). |
| `org:read` | Chưa có route đọc riêng | Một phần: dữ liệu tổ chức xuất hiện trong nhiều form nhưng chưa có trang chỉ đọc. |
| `user:read`, `user:read_core`, `user:update`, `user:delete`, `user:reset_password` | Route `users` trong portal nghiệp vụ | Có UI quản lý hồ sơ theo role và grant. `user:create` dùng `/hr/users/add` hoặc `/admin/users/add`; admin không có danh sách hồ sơ nghiệp vụ. |
| `user:read_own`, `user:update_bank_own` | `/employee/profile` | Có trang xem hồ sơ cá nhân và cập nhật ngân hàng của chính người đăng nhập. Ngân hàng được chọn từ danh mục VietQR, gửi cả tên và BIN; GET `/api/v1/profile` và PUT `/api/v1/profile/bank-account` kiểm quyền riêng, số tài khoản trả về được che bớt. Chưa xác nhận runtime bằng tài khoản demo. |
| `user:lock`, `user:reset_pwd_tech` | Chưa có thao tác riêng | Một phần: đã bỏ quyền khóa khỏi nút xóa. Cần endpoint khóa và reset kỹ thuật riêng để nối UI đúng nghĩa. |
| `role:manage` | `/admin/roles` | Có UI tạo/sửa/xóa vai trò tùy chỉnh và chọn quyền. |
| `system:config` | `/admin/system-monitoring`, `/admin/metadata` | Giám sát kỹ thuật và cấu hình tham số hệ thống & metadata tập trung. |
| `report:executive`, `report:department`, `report:export` | Route `dashboard` trong portal quản lý/HR/điều hành | Một phần: dashboard chung, chưa tách báo cáo theo scope; nút xuất phụ thuộc `report:export`. |
| `payroll:read_all`, `payroll:calculate`, `payroll:verify`, `payroll:approve`, `payroll:export_unc`, `disbursement:create`, `disbursement:sign_approve` | Route `payroll`/`disbursements` trong portal HR, kế toán hoặc điều hành | Bảng lương dùng kỳ/revision theo phạm vi; lệnh chi tách action theo quyền. |

| `payroll:adjustment_create`, `payroll:hr_confirm`, `payroll:approve`, `disbursement:create`, `disbursement:sign_approve`, `payroll:export_unc`, `payroll:reconcile_paid` | `/{hr|payroll|executive}/payroll-adjustments` | Có UI theo từng bước của đúng role; chỉ chứng từ thu hồi đã được người kế toán khác xác minh mới tất toán. |

| `policy:read`, `policy:manage` | `/employee/policies`; `/admin/policies` | Có danh mục tách biệt PUBLIC/PRIVATE. PRIVATE yêu cầu permission hiệu lực, tùy chọn giới hạn phòng ban; HR/Executive quản lý bằng `policy:manage`, Admin bằng `system:config`. |

### Quyền chưa có workflow hoàn chỉnh

| Nhóm quyền | Permission | Rào cản hiện tại |
| --- | --- | --- |
| Hồ sơ tự phục vụ còn thiếu | `user:update_contact_own`, `user:request_info_change`, `user:read_bank_details` | Hồ sơ và cập nhật ngân hàng đã có; chưa có dữ liệu/contract cập nhật liên hệ, yêu cầu sửa thông tin hoặc xem đầy đủ số tài khoản theo quyền riêng. |
| Nhân sự nâng cao | `user:import`, `user:onboard`, `user:profile_update`, `face:manage`, `face:verify_manage`, `face:register_first`, `face:request_reregister` | Chỉ có endpoint trích xuất ảnh quản trị; thiếu contract luồng xác minh/onboarding và tự đăng ký. |
| Lương cá nhân và hợp đồng | `payroll:read_own`, `contract:salary_read`, `contract:salary_propose`, `salary:change_approve` | Route `compensation` trong portal HR/kế toán/điều hành xử lý theo grant; `/employee/compensation` chỉ xem dữ liệu của chính người đăng nhập. |
| Workflow lương | `payroll:verify`, `payroll:approve`, `payroll:reopen`, `payroll:adjustment_create`, `payroll:confirm_paid`, `payroll:dispute_handle`, `payroll:reconcile_paid`, `disbursement:create` | Route `payroll` xử lý bảng lương và kỳ điều chỉnh theo grant. Route `advances` dùng các quyền `salary-advance:*` chuyên biệt, kết hợp quyền chi và đối soát ở đúng bước. |
| Lệnh chi | `disbursement:create`, `disbursement:sign_approve`, `payroll:export_unc`, `payroll:reconcile_paid` | `/payroll/disbursements` hoặc `/executive/disbursements` theo role và grant; admin không có route này. |
| Cơ cấu/chính sách | `org:device_location_manage`, `org:structure_propose`, `org:structure_approve`, `shift:policy_propose`, `shift:policy_approve`, `approval:delegate` | Chưa có contract đề xuất/phê duyệt/ủy quyền riêng. |
| Báo cáo chuyên biệt | `report:branch`, `report:payroll_summary` | OpenAPI chưa có endpoint báo cáo chuyên biệt tương ứng. |
| Role assignment | `role:assign_standard`, `role:assign_privileged_propose`, `role:assign_privileged_approve` | UI đã cấu hình scope cho từng permission khi tạo/sửa role tùy chỉnh; backend lưu `permissionScopeTypes` và từ chối scope thiếu/sai. Vẫn thiếu GET role assignment hiện tại và workflow đề xuất/duyệt gán role đặc quyền; OpenAPI generated cần tái sinh và chưa xác minh runtime. |
| Cấu hình ngân hàng | `bank:config`, `bank:config_propose`, `bank:config_approve` | Chưa có endpoint theo quyền. |
| Legacy nền tảng | `platform:break_glass`, `platform:monitoring`, `tenant:create`, `tenant:read_all`, `tenant:update`, `tenant:update_status`, `tenant:assign_admin` | Còn trong migration V20; không có UI sau quyết định một doanh nghiệp, cần dọn nguồn RBAC riêng. |

## Quy tắc triển khai tiếp

1. Mỗi quyền hành động cần nút/form đúng nghĩa, route guard, điều kiện theo grant và API contract rõ ràng; trang đọc chung không được tính là đủ.
2. Không dùng role code làm bypass quyền; backend quyết định phạm vi dữ liệu và chống tự duyệt.
3. Không tạo nút giả cho quyền chưa có endpoint. Khi Backend bổ sung OpenAPI generated, nối UI rồi chuyển trạng thái từng dòng sang `Có UI` sau xác minh runtime.
