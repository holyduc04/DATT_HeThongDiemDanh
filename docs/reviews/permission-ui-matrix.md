# Ma trận vai trò → route → permission → giao diện

## Hậu kiểm bổ sung 02–03/12/2026

- Ma trận 20 actor trên QA: phiếu lương có dữ liệu chỉ thuộc chính chủ, thêm userId khác không đổi chủ hồ sơ/phiếu. HR manager, maker, checker, CEO đọc được revision 12 dòng; actor khác bị chặn.
- Form ngân hàng cá nhân lưu và che số tài khoản; form chính sách public/private tạo/sửa thành công. Policy private phòng 18 chỉ 4 actor phòng 18 và Admin đọc được, 15 actor khác nhận 404; phòng con không được suy rộng.
- Admin mở monitoring/audit/metadata/branches/departments/roles không có request API lỗi trong lượt quan sát; CRUD cơ cấu, role QA và metadata có bằng chứng API. Role QA chỉ kiểm tạm, không gán cho user và đã xóa.
- Không actor nào sửa/xóa được nhân sự QA hoặc khởi tạo khóa ký: IL-096 boundary còn thiếu. Không cấp thêm quyền cho Admin IT chỉ để vượt bài test.
- Export lương maker/checker và export công manager/director trả XLSX 200 nhưng chỉ có tiêu đề: IL-112. Không coi HTTP 200 hoặc route mở được là nghiệm thu báo cáo. Các khoảng trống contract policies/date report được ghi IL-100/IL-104.
- Chi/PAID/điều chỉnh sau chi và nhận diện camera vẫn chưa hoàn tất. Chi tiết: [báo cáo bổ sung](../testing/remaining-role-domain-flow-2026-12-02.md).

## Sửa quyền lương và chế độ 28/11/2026

- Boundary thiếu quyền trong lần QA dưới đây đã được xử lý bằng payrollGrants; 10 actor regrant, giữ 20 tài khoản/6 chức danh/catalog. HR manager có bảng công và xác nhận lương, HR staff có quyết định lương; maker có lập chi, checker có đối soát. Director chi nhánh không nhận quyền duyệt bảng lương toàn công ty; Admin IT/intern không nhận quyền mới.
- Chrome kiểm HR `/hr/payroll`, HR staff `/hr/compensation` và form đề xuất sau chọn nhân viên; Payroll maker/checker `/payroll/disbursements`. Maker chọn tháng 10, revision đã duyệt, bấm tạo và xác nhận: API 400 vì phần lẻ VND (IL-110), không phải 403 quyền.
- API clone kỳ 10 đi đủ khóa công → CALCULATED → VERIFIED → HR_CONFIRMED → APPROVED bằng 4 actor khác nhau. Kiểm scope phòng/chi nhánh và sai thứ tự bị chặn. 18 test backend + 1 test preview đạt; 20 login/quyền và 39 request đọc nguồn khớp kỳ vọng sau deploy.
- Chưa nghiệm thu ký/xuất UNC/đối soát/PAID. Tạm ứng có quyền maker/checker nhưng fixture thiếu tài khoản nhận và khóa xác minh ngân hàng. IL-109 đã sửa 400 JSON; kết quả trước sửa dưới đây được giữ làm lịch sử.

## Hậu kiểm lương và chế độ 28/11/2026

- 20 actor kiểm màn cá nhân: 15 actor nghiệp vụ vào được, 4 intern/Admin bị chặn UI; đối chiếu dữ liệu own 16 actor có grant qua API khớp user_id trong DB.
- Maker/Checker/CEO mở bảng lương nhưng không có snapshot/revision để thực hiện. Không actor nào có quyền xác nhận phòng/khóa kỳ; thiếu HR-confirm, đề xuất lương, lập chi và đối soát. HR không mở được bảng lương/chế độ theo grant hiện hành. IL-096 tái diễn boundary lương, chưa nghiệm thu workflow toàn chuỗi.
- CEO ban hành phụ cấp đúng domain và kê khai BH qua API; Payroll manager lưu hồ sơ BH qua API và UI, nhân viên đọc đúng bản ghi mới. Hai enum BH không hợp lệ trả 500 (IL-109).
- Chi tiết: [báo cáo lương và chế độ](../testing/payroll-benefits-role-domain-flow-2026-11-28.md). Không coi route mở được hay grant tồn tại là bằng chứng đã tính hoặc chi lương.

## Hậu kiểm đơn từ 27/11/2026

- Nghỉ/OT/giải trình: manager HR/PAYROLL/TECH/BUSINESS cấp 1 xử lý phòng trực tiếp, director BUSINESS1 chi nhánh, GENERAL2 tenant. 8 quản lý có đủ tab/menu/route; API thực tế duyệt nghỉ/OT và chặn ngoài scope. HR đọc đơn tenant để phân loại chế độ, quyền duyệt vẫn chỉ phòng trực tiếp.
- Tạm ứng: HR/PAYROLL manager1 và staff0 đọc/lập hồ sơ; director chi nhánh/CEO duyệt. Selector dùng đúng grant lập hộ, DTO tối thiểu. UI HR staff tạo hồ sơ 26 → CEO duyệt → chính chủ thấy APPROVED; tự duyệt không có nút và backend chặn.
- Admin IT không đọc danh sách đơn bằng quyền chính sách. Admin/nhân viên BUSINESS/intern bị chặn route quản lý tạm ứng.
- HR manager có timesheet:unlock và mở màn tiếp nhận; thiếu fixture PAID nên chưa nghiệm thu trọn chuỗi. Giải trình HR/TECH manager còn thiếu attendance của nhân viên trong phòng; các nhóm khác có 6 lượt duyệt thành công. Chi tiết trong báo cáo đơn từ tại docs/testing.

> Mô hình 23/11/2026: bốn role nghiệp vụ `ROLE_INTERN`, `ROLE_STAFF`, `ROLE_MANAGER`, `ROLE_DIRECTOR` và ngoại lệ `ROLE_ADMIN` IT. Cặp role–domain và cấp bổ nhiệm tạo quyền runtime; chức danh chỉ mở rộng trong giới hạn đó. Ma trận lịch sử phía dưới còn ghi các role cũ để đối chiếu; [bộ tài khoản demo](../testing/domain-role-seed-2026-11-23.md) là nguồn cho cohort hiện hành.

## Ma trận hiện hành theo domain

| Domain | Role/cấp bổ nhiệm | Quyền nghiệp vụ hiện thực hóa | Portal sau lọc grant |
| --- | --- | --- | --- |
| GENERAL | Giám đốc cấp 2 | Catalog GENERAL và đọc/duyệt remote, tenant | Executive |
| BUSINESS | Giám đốc cấp 1 | Báo cáo/phòng ban và đọc/duyệt remote, chi nhánh được giao | Manager |
| BUSINESS | Trưởng phòng cấp 1 | Báo cáo/phòng ban và đọc/duyệt remote, phòng trực tiếp được giao | Manager |
| HR | Trưởng phòng cấp 1 | Phân ca, onboard, quản lý khuôn mặt, xuất/đọc công tenant; duyệt remote phòng trực tiếp được giao | HR |
| HR | Nhân viên | Onboard và quản lý khuôn mặt từ role + domain; xuất công qua chức danh chuẩn | HR theo grant |
| PAYROLL | Trưởng phòng cấp 1 | Kiểm tra lương, bảo hiểm, xuất lương; đọc/duyệt remote phòng trực tiếp được giao | Payroll |
| PAYROLL | Nhân viên | Tính lương từ role + domain; xuất lương qua chức danh chuẩn | Payroll theo grant |
| TECH | Trưởng phòng cấp 1 | Quản lý vị trí thiết bị; đọc/duyệt remote phòng trực tiếp được giao | Manager cho chấm công; thiết bị còn thiếu UI chuyên biệt |
| TECH | Quản trị IT | Bộ quyền quản trị kỹ thuật hiện hành | Admin |
| HR/PAYROLL/TECH/BUSINESS | Thực tập sinh | Chỉ quyền cá nhân tối thiểu | Employee |

Hai nhân viên HR/PAYROLL hiện cùng dùng `OFFICIAL_STAFF`; chức danh chuyên viên đã bị xóa, còn grant lõi vẫn theo role + domain. Các role nhân viên thường ở TECH/BUSINESS chỉ nhận quyền tự phục vụ. `ROLE_MANAGER` tại TECH có grant `org:device_location_manage` nhưng chưa có màn chuyên biệt được nghiệm thu; đây là khoảng trống UI còn lại. Mọi route vẫn cần grant hiệu lực; `ROLE_UI_MAP` chỉ là baseline. Cần kiểm từng action/API và phạm vi dữ liệu trước khi đóng IL-096.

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

**Bảy mục cá nhân** là các route `/employee/*`: điểm danh, lịch sử công, lịch làm việc, đơn từ, đơn sau kỳ lương, thông tin cá nhân, lương và bảo hiểm của tôi. Admin IT không nhận baseline tự phục vụ vì đây là tài khoản kỹ thuật. Khi tạo tài khoản, hệ thống gán `ROLE_STAFF`; thay role và cấp bổ nhiệm qua API phân vai trò, không qua chức danh. Grant hiệu lực tiếp tục lọc menu, route, action.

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
| Hồ sơ nhân sự `/{manager|hr|payroll|executive}/users` | `user:read_core` / `user:read` / `user:onboard` (chỉ HR) | — | Có | Có | Có | Có | — |

| Thêm nhân viên `/hr/users/add`, `/admin/users/add` | `user:onboard` (HR) / `user:create` (IT) | — | — | Có | — | — | Có* |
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

Hậu kiểm HR 25/11/2026: HR `ROLE_MANAGER` và `ROLE_STAFF` có `user:onboard`, tạo nhân sự qua API được nhưng không có `user:read_core`/`user:read`; route `/hr/users` và API danh sách đều bị chặn. Sau khi tạo, form điều hướng về chính route này. Cần chốt quyền đọc và data scope cho người làm onboarding; xem `docs/testing/hr-role-domain-flow-2026-11-25.md` và IL-096. Preview quyền trên form còn suy từ chức danh thay vì role + domain + cấp bổ nhiệm; xem IL-102.

Hậu kiểm tiếp khi Docker hoạt động lại: form HR tạo hồ sơ qua UI thành công nhưng quay về form trống; HR manager phân ca và xem lịch thành công. `GET /api/v1/departments/{id}/members` trả PII của phòng HR cho BUSINESS staff không có quyền đọc nhân sự (IL-103). OpenAPI lịch ca khai báo `date-time` nhưng runtime chỉ nhận `YYYY-MM-DD` (IL-104).

Sửa lỗi 25/11/2026: route hồ sơ HR mở bằng grant `user:onboard`; backend dùng cùng grant này để lọc danh sách trong phạm vi grant và trả DTO nhân sự cơ bản, không có PII. API thành viên phòng ban yêu cầu grant tổ chức/nhân sự có scope tới phòng đích và dùng DTO tối thiểu. Form tạo tài khoản yêu cầu chọn phòng ban để xác định domain, mặc định `ROLE_STAFF`; chức danh không cấp role hoặc quyền quản lý trong preview. Clone QA xác nhận HR manager/staff GET danh sách 200, BUSINESS/PAYROLL staff và HR intern 403, BUSINESS staff GET thành viên HR 403; xem tài liệu kiểm thử cùng ngày. Việc nghiệm thu tất cả workflow HR/Payroll và route/action còn theo IL-096.

Hậu kiểm UI 26/11/2026: HR manager/staff có landing và menu `/hr/users`; BUSINESS staff không mở được route HR. HR manager tạo hồ sơ từ form, sau lưu về danh sách và thấy bản ghi mới. Nhân sự mới là `ROLE_STAFF` trong phòng HR, chức danh Nhân viên; route, action, API và scope của luồng onboarding đã được kiểm trên clone. Các workflow còn lại tiếp tục theo IL-096.

## Map quyền theo phân hệ

Hậu kiểm chấm công 26/11/2026: bộ 20 tài khoản không có actor mang `attendance:approve_remote`, nên đề nghị từ xa bị kẹt ở PENDING_REMOTE. Trưởng phòng HR/BUSINESS và giám đốc chi nhánh không mở được bảng công; CEO có `attendance:read_scope` mở route được nhưng API daily-records chỉ lọc bằng `attendance:read` nên rỗng (IL-106). Lịch sử cá nhân đã đối chiếu ID với DB: 349 dòng, 0 dòng khác chủ. Xem `docs/testing/attendance-role-domain-flow-2026-11-26.md`; không coi các workflow chấm công này đã nghiệm thu đầy đủ.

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
| Nhân sự nâng cao | `user:import`, `user:profile_update`, `face:manage`, `face:verify_manage`, `face:register_first`, `face:request_reregister` | `user:onboard` đã có form tạo và danh sách cơ bản; còn thiếu import, cập nhật hồ sơ nâng cao và nghiệm thu đăng ký/xác minh khuôn mặt. |
| Lương cá nhân và hợp đồng | `payroll:read_own`, `contract:salary_read`, `contract:salary_propose`, `salary:change_approve` | Route `compensation` trong portal HR/kế toán/điều hành xử lý theo grant; `/employee/compensation` chỉ xem dữ liệu của chính người đăng nhập. |
| Workflow lương | `payroll:verify`, `payroll:approve`, `payroll:reopen`, `payroll:adjustment_create`, `payroll:confirm_paid`, `payroll:dispute_handle`, `payroll:reconcile_paid`, `disbursement:create` | Route `payroll` xử lý bảng lương và kỳ điều chỉnh theo grant. Route `advances` dùng các quyền `salary-advance:*` chuyên biệt, kết hợp quyền chi và đối soát ở đúng bước. |
| Lệnh chi | `disbursement:create`, `disbursement:sign_approve`, `payroll:export_unc`, `payroll:reconcile_paid` | `/payroll/disbursements` hoặc `/executive/disbursements` theo role và grant; admin không có route này. |
| Cơ cấu/chính sách | `org:device_location_manage`, `org:structure_propose`, `org:structure_approve`, `shift:policy_propose`, `shift:policy_approve`, `approval:delegate` | Chưa có contract đề xuất/phê duyệt/ủy quyền riêng. |
| Báo cáo chuyên biệt | `report:branch`, `report:payroll_summary` | OpenAPI chưa có endpoint báo cáo chuyên biệt tương ứng. |
| Role assignment | `role:assign_standard`, `role:assign_privileged_propose`, `role:assign_privileged_approve` | UI đã cấu hình scope cho từng permission khi tạo/sửa role tùy chỉnh; backend lưu `permissionScopeTypes` và từ chối scope thiếu/sai. Vẫn thiếu GET role assignment hiện tại và workflow đề xuất/duyệt gán role đặc quyền; OpenAPI generated cần tái sinh và chưa xác minh runtime. |
| Cấu hình ngân hàng | `bank:config`, `bank:config_propose`, `bank:config_approve` | Chưa có endpoint theo quyền. |
| Legacy nền tảng | `platform:break_glass`, `platform:monitoring`, `tenant:create`, `tenant:read_all`, `tenant:update`, `tenant:update_status`, `tenant:assign_admin` | Còn trong migration V20; không có UI sau quyết định một doanh nghiệp, cần dọn nguồn RBAC riêng. |

## Quy tắc triển khai tiếp

Hậu kiểm lịch nhân viên 26–27/11/2026: Chrome 20 actor xác nhận 19 role nghiệp vụ mở `/employee/schedule` và chỉ hiển thị ca chính chủ, Admin IT bị chặn; chuyển tuần, tuần trống, làm mới và mobile đạt. API lịch khớp scope cụ thể ở 20 actor; HR manager đọc tenant từ schedule:assign nhưng màn cá nhân vẫn chỉ ca của mình. Form đổi ca và đồng nghiệp xác nhận hoạt động, song cả cohort thiếu shift:swap_approve nên 20 lượt duyệt đều 403; không thể nghiệm thu bước cập nhật hai lịch. Cả cohort cũng thiếu shift:write, chưa dựng được ca đêm qua API. Xem `docs/testing/employee-schedule-role-domain-flow-2026-11-26.md` và IL-096/070/104/107; không coi grant tự phục vụ hoặc form gửi được là đủ workflow đổi ca.

Hậu kiểm bản sửa chấm công 26/11/2026: 20 actor/120 request API xác minh tập ID đúng scope; 8 quản lý/giám đốc có menu và route bảng công, nhân viên BUSINESS/thực tập sinh HR/Admin IT bị guard chặn. Có lượt duyệt remote thực tế cho HR/PAYROLL/TECH/BUSINESS, giám đốc chi nhánh và CEO; Chrome duyệt qua nút xác nhận, queue và lịch sử cập nhật đúng. Contract DTO đã sửa lỗi JSON ở remote và giải trình. Backend local đã cập nhật và 8 role appointment được cấp lại, catalog/domain/chức danh giữ nguyên. Người dùng đăng nhập lại để nhận permission mới trong JWT. Face ID và các workflow khác chưa được suy ra là đạt; xem báo cáo attendance-role-domain-flow-2026-11-26.md.

1. Mỗi quyền hành động cần nút/form đúng nghĩa, route guard, điều kiện theo grant và API contract rõ ràng; trang đọc chung không được tính là đủ.
2. Không dùng role code làm bypass quyền; backend quyết định phạm vi dữ liệu và chống tự duyệt.
3. Không tạo nút giả cho quyền chưa có endpoint. Khi Backend bổ sung OpenAPI generated, nối UI rồi chuyển trạng thái từng dòng sang `Có UI` sau xác minh runtime.
## Bổ sung hậu kiểm lịch theo role/domain — 27/11/2026

- Policy materialize quyền quản lý lịch từ role/domain/cấp bổ nhiệm: manager duyệt phòng trực tiếp, giám đốc BUSINESS cấp 1 duyệt chi nhánh được giao, GENERAL cấp 2 duyệt tenant. Duyệt đi kèm quyền phân ca đúng scope; HR manager phân ca tenant và định nghĩa mẫu ca. Admin IT không được bổ sung quyền nghiệp vụ.
- Route/menu hiện có trong roleUiMap đủ dùng: `/manager/leaves`, `/manager/schedules` cho manager/director và `/hr/shifts` cho HR manager có grant. Không tạo route hay layout riêng. Manager được mời vào đơn đổi ca không thấy nút tự duyệt/từ chối quản lý.
- API hậu kiểm 20 actor, đủ 8 quản lý có lượt duyệt đúng scope; ngoài phạm vi bị 403. Chrome 20 actor giữ lịch chính chủ (19 vào được, Admin bị guard chặn). Hậu kiểm quản lý/triển khai cuối ghi ở `docs/testing/employee-schedule-role-domain-flow-2026-11-26.md`.
- IL-096 vẫn cần nghiệm thu workflow lương/TECH chuyên biệt ngoài phạm vi lịch; không suy việc mở menu hoặc HTTP200/rỗng là đủ chứng minh workflow hoàn tất.

## Hậu kiểm đơn từ — 27/11/2026

- Chrome 20 actor trên ba route cá nhân: 15 tài khoản nghiệp vụ vào đơn từ, đơn sau kỳ lương và lương/tạm ứng; 4 intern và Admin IT bị guard chặn. API riêng giữ đúng owner. Lưu ý Admin vẫn có grant tự phục vụ API cũ, không coi UI chặn là backend không có quyền.
- 8 quản lý mở phê duyệt: CEO có nghỉ/OT, đổi ca, giải trình; 7 quản lý còn lại chỉ có đổi ca. Chưa có grant nghỉ/OT/giải trình cho HR/manager/director chi nhánh. Không ai có quyền đọc/duyệt tạm ứng hoặc timesheet:unlock; IL-096 recurrence 4.
- Admin IT vẫn đọc được leave/all với quyền policy TENANT (IL-092 recurrence 1), dù không có route nghiệp vụ. Form nghỉ → CEO từ chối → người gửi thấy lý do đã kiểm UI; tạm ứng gửi UI thành PENDING; đơn muộn UI bị chặn do chưa có kỳ lương PAID.
- Báo cáo đầy đủ: `docs/testing/requests-role-domain-flow-2026-11-27.md`. Không thay code/grant để vượt blocker trong task QA.
