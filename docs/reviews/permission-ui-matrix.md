# Ma trận quyền → giao diện — 2026-10-23

Đối chiếu theo chiều **vai trò → trang đầu → menu/route → phần thiếu** tại [role-ui-map.md](role-ui-map.md). Hai bảng phải được cập nhật cùng nhau khi role hoặc UI thay đổi.

## Nguồn và cách đọc

- Nguồn role mặc định: `V20__implement_authority_sources_and_scope_engine.sql` (104 mã quyền xuất hiện trong file, gồm quyền nền tảng/multi tenant cũ). Grant hiệu lực khi đăng nhập vẫn lấy từ `permission_grants`.
- Contract API: `openapi.yaml`; route và nút: `frontend/src`. `Có UI` chỉ có nghĩa có màn hình/thao tác trong source, chưa phải xác nhận runtime hoặc bảo đảm scope backend.
- `Một phần`: có màn hình đọc hoặc nút tương tự nhưng chưa thể coi toàn bộ permission là workflow hoàn chỉnh. `Thiếu contract`: OpenAPI chưa đủ endpoint hoặc schema để tạo thao tác an toàn.
- Nhóm menu trong `roleUiMap.tsx` phản ánh miền permission của route: hai route chấm công thuộc **Chấm công**, lịch tuần thuộc **Lịch làm việc**, đơn/đổi ca/giải trình thuộc **Đơn từ**, hồ sơ thuộc **Cá nhân**. Tên nhóm chỉ giúp điều hướng; grant hiệu lực mới quyết định route và thao tác.

| Vai trò demo | Khu vực chính theo grant | Khoảng trống lớn |
| --- | --- | --- |
| Nhân viên | Điểm danh, lịch sử công, lịch phân ca cá nhân, đơn từ cá nhân, hồ sơ và ngân hàng | Cập nhật liên hệ, phiếu lương, Face ID |
| Quản lý đơn vị | Báo cáo phòng ban, nhân sự, phân ca, duyệt đơn/đổi ca, bảng công kỳ | Ủy quyền, đối chiếu scope của từng đơn và bảng công |
| Nhân sự | Nhân sự, tổ chức, phân ca và định biên phòng ban, đơn từ, ngày nghỉ, chính sách phép, bảng công kỳ | Xác minh Face ID, hợp đồng lương, đề xuất quy chế |
| Kế toán lương | Nhân sự cơ bản, bảng công kỳ, bảng lương | Workflow thẩm tra/điều chỉnh/chi trả và báo cáo quỹ lương |
| Ban lãnh đạo | Báo cáo, bảng lương, đơn từ, bảng công kỳ | Phê duyệt cơ cấu/quy chế/role đặc quyền, ký lệnh chi |
| Quản trị IT | Cấu hình, vai trò, nhật ký, giám sát, nhân sự cơ bản, định nghĩa khung giờ ca | Gán role tiêu chuẩn an toàn, địa điểm/thiết bị, cấu hình ngân hàng |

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
| `leave:submit`, `leave:submit_own`, `leave:read_own` | `/employee/leaves` | Có UI tạo/xem đơn. |
| `leave:read`, `leave:read_all`, `leave:read_scope`, `leave:approve`, `leave:approve_ot` | `/admin/leaves` | Có UI đọc/duyệt; nút duyệt OT chỉ hiện cho loại đơn làm thêm giờ khi chỉ có quyền OT. Backend vẫn phải kiểm scope. |
| `leave:cancel_own` | Chưa có | Thiếu contract: OpenAPI không có endpoint hủy đơn. |
| `leave:policy_manage` | `/admin/metadata` → Chính sách nghỉ phép | Có UI; tab và API chỉ tải khi có grant. |
| `shift:swap_propose` | `/employee/leaves` | Có form gửi yêu cầu; schema submit trong OpenAPI chỉ khai báo map tổng quát, cần làm rõ hợp đồng request. |
| `shift:swap_accept` | `/employee/leaves` | Có nút xác nhận khi danh sách cá nhân trả về yêu cầu nhắm tới người dùng. Cần kiểm runtime điều kiện API trả bản ghi của đồng nghiệp. |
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
| Workflow lương | `payroll:verify`, `payroll:approve`, `payroll:reopen`, `payroll:adjustment_create`, `payroll:confirm_paid`, `payroll:dispute_handle`, `payroll:reconcile_paid` | `/admin/payroll` chọn kỳ, revision và thao tác tính/thẩm tra/phê duyệt/trả lại theo grant; `/admin/advances` mở tạm ứng theo kỳ, tạo hộ/duyệt/từ chối theo `payroll:adjustment_create`. Các hành động mở lại, xác nhận đã chi và tranh chấp chưa có UI/contract đầy đủ. |
| Lệnh chi | `disbursement:create`, `disbursement:sign_approve`, `payroll:export_unc`, `payroll:reconcile_paid` | `/admin/disbursements` chọn revision đã duyệt trong phạm vi đầy đủ từ kỳ lương; tạo, ký, ghi nhận xuất, đối soát và thử lại lệnh thất bại theo grant; GET order theo revision, xem khoản chi với quyền đọc hoặc quyền thao tác chi trả. `export-unc` trong OpenAPI trả order, không trả file tải xuống. Chưa kiểm tra runtime với tài khoản demo. |
| Cơ cấu/chính sách | `org:device_location_manage`, `org:structure_propose`, `org:structure_approve`, `shift:policy_propose`, `shift:policy_approve`, `approval:delegate` | Chưa có contract đề xuất/phê duyệt/ủy quyền riêng. |
| Báo cáo chuyên biệt | `report:branch`, `report:payroll_summary` | OpenAPI chưa có endpoint báo cáo chuyên biệt tương ứng. |
| Role assignment | `role:assign_standard`, `role:assign_privileged_propose`, `role:assign_privileged_approve` | Chỉ có POST gán danh sách role; thiếu GET role assignment hiện tại để tránh ghi đè và thiếu luồng đề xuất/duyệt. |
| Cấu hình ngân hàng | `bank:config`, `bank:config_propose`, `bank:config_approve` | Chưa có endpoint theo quyền. |
| Legacy nền tảng | `platform:break_glass`, `platform:monitoring`, `tenant:create`, `tenant:read_all`, `tenant:update`, `tenant:update_status`, `tenant:assign_admin` | Còn trong migration V20; không có UI sau quyết định một doanh nghiệp, cần dọn nguồn RBAC riêng. |

## Quy tắc triển khai tiếp

1. Mỗi quyền hành động cần nút/form đúng nghĩa, route guard, điều kiện theo grant và API contract rõ ràng; trang đọc chung không được tính là đủ.
2. Không dùng role code làm bypass quyền; backend quyết định phạm vi dữ liệu và chống tự duyệt.
3. Không tạo nút giả cho quyền chưa có endpoint. Khi Backend bổ sung OpenAPI generated, nối UI rồi chuyển trạng thái từng dòng sang `Có UI` sau xác minh runtime.
