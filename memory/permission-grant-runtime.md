# Runtime phân quyền bằng permission grant

## Decision

- Lương dùng `payrollGrants` độc lập chức danh: manager cấp 1 xác nhận công phòng trực tiếp; director BUSINESS1 tại chi nhánh, GENERAL2 tại tenant. HR manager khóa công/xác nhận lương; HR manager và staff đề xuất lương; Payroll staff lập bảng/lệnh chi/xuất UNC/tạo điều chỉnh, Payroll manager kiểm tra và đối soát. CEO phê duyệt/ký và quản lý chính sách tạm ứng. HR/PAYROLL staff và manager có quyền đọc lương/công đã khóa trong tenant. Không cấp các quyền này cho Admin IT/intern; không nâng director chi nhánh thành người duyệt bảng lương toàn công ty.
- Tạo/khóa/mở kỳ toàn công ty phải kiểm scope đủ mọi phòng, ngoài authority. Chặn đơn chờ, chưa hết kỳ, thiếu xác nhận phòng và sai thứ tự maker/checker/HR/approver vẫn thuộc service; bổ sung grant không thay các điều kiện này.
- Cấp lại grant lương cho cohort V83 bằng `refresh_payroll_role_grants_20261128.mjs`: backup và kiểm định danh/catalog trước/sau; JWT phải đăng nhập mới. Đây là mở rộng trách nhiệm chi/đối soát sau bản sửa đơn từ, không thay quyết định chỉ giám đốc duyệt tạm ứng.
- Đơn từ dùng `requestGrants`: manager cấp 1 HR/PAYROLL/TECH/BUSINESS duyệt nghỉ, OT và giải trình tại phòng trực tiếp; director BUSINESS cấp 1 tại chi nhánh được giao, GENERAL cấp 2 tại tenant. HR manager đọc đơn, xác định chế độ nghỉ và tiếp nhận đơn sau kỳ lương trong tenant; quyền duyệt nghỉ/OT/giải trình của HR vẫn chỉ ở phòng trực tiếp.
- Quyết định user 27/11/2026 về tạm ứng: HR/Payroll xử lý hồ sơ, giám đốc duyệt. Manager cấp 1 và staff cấp 0 thuộc HR/PAYROLL được đọc/lập hồ sơ hộ trong tenant, không được duyệt. Director BUSINESS cấp 1 duyệt trong chi nhánh; GENERAL cấp 2 duyệt toàn công ty. Không cấp thêm quyền lập lệnh chi hoặc đối soát ngân hàng trong thay đổi này. Giữ chặn tự duyệt ở service.
- `leave:policy_manage` không phải quyền đọc danh sách đơn hay duyệt đơn. GET danh sách và UI chỉ mở bằng quyền đọc/phê duyệt tương ứng; quyền duyệt OT riêng chỉ cho đọc OT trong scope. Admin IT giữ quyền cấu hình chính sách nhưng không nhận quyền đọc đơn nghiệp vụ từ đó.
- Cấp bổ nhiệm (`user_role_levels`) của staff là 0; không dùng cấp chức danh để kiểm policy. Cấp lại grant cho cohort hiện hành bằng script `refresh_request_role_grants_20261127.mjs`, gồm 8 quản lý và 2 staff HR/PAYROLL; giữ nguyên role/domain/title/catalog, backup trước và đăng nhập mới sau provisioning.

- Quyền hiệu lực chỉ lấy từ `permission_grants` đang hoạt động và còn hiệu lực.
- `system role + domain` là lõi cấp quyền. Khi gán một role, backend materialize grant nền từ `role_permissions` (`scope_type`, gộp từ `V96`), grant nghiệp vụ từ `domain_permissions` theo `RoleDomainPermissionPolicy`, rồi lưu thẳng vào bảng phẳng `permission_grants` (`V97`) với scope cụ thể.
- Job Title là dữ liệu nhân sự, không dùng `job_title_permissions` (`V94` đã xóa bảng và endpoint quyền chức danh). `ROLE_STAFF` + HR có `user:onboard`/`face:manage`/`attendance:export`; `ROLE_STAFF` + PAYROLL có `payroll:calculate`/`payroll:export`. `job_titles.default_role` là cột legacy không còn trong API chức danh, không quyết định role, cấp bậc bổ nhiệm hoặc quyền hiệu lực.
- Danh mục demo hiện hành có đúng sáu chức danh CEO/DIRECTOR/DEPT_HEAD/OFFICIAL_STAFF/SYS_ADMIN/INTERN; `employment_assignment_versions.domain` là snapshot miền của bổ nhiệm; `job_title_allowance_rules.domain` giới hạn phụ cấp theo miền với `ALL` là quy tắc chung (`V106`). Khi tính lương, ưu tiên quy tắc cùng miền trước `ALL`, vẫn yêu cầu đúng một quy tắc hiệu lực. API và màn chính sách phụ cấp phải hiển thị domain, khi ban hành chỉ kết thúc quy tắc cùng title và cùng domain; lịch sử phụ cấp tự phục vụ chỉ trả quy tắc trùng miền bổ nhiệm hoặc `ALL`.
- Bộ role nghiệp vụ có `ROLE_INTERN`, `ROLE_STAFF`, `ROLE_MANAGER`, `ROLE_DIRECTOR`; `ROLE_ADMIN` là ngoại lệ IT. Một tài khoản nhận đúng một role đang sử dụng. Cột `user_roles.level` (`V105`, thay cho bảng tách `user_role_levels`) lưu cấp bậc bổ nhiệm độc lập với `job_titles.level`: intern/staff/admin=0, manager=1, director chi nhánh BUSINESS=1, CEO GENERAL=2.
- Sáu role legacy vẫn còn trong catalog lịch sử nhưng API phân vai trò chỉ nhận năm role đang sử dụng. Runtime không dùng `OrganizationPermissionMappingEngine` legacy; class này đã bỏ đăng ký Spring service.
- Route guard chỉ kiểm permission, không dùng `ROLE_*` làm bypass.
- Điều hướng frontend phải chọn trang đầu có route và permission khớp grant hiệu lực; đăng nhập, đổi mật khẩu, root và liên kết giữa các cổng dùng cùng một quy tắc. Quyền hành động chưa có workflow không được coi là đã có lối vào chỉ vì menu dẫn tới trang đọc dữ liệu.
- `frontend/src/config/roleUiMap.tsx` là nguồn cấu hình role → UI, route → permission cho menu, trang đầu và route guard. Map role là baseline trình bày, còn quyền runtime luôn theo grant hiệu lực.
- Mọi role dùng cùng `WorkspaceLayout.jsx`; `UI_ROUTES` còn đăng ký component của từng màn hình. `App.jsx` dựng route từ catalogue này; menu cùng đọc catalogue và lọc theo grant. Không duy trì hai khung giao diện hoặc hai danh sách route riêng cho cổng cá nhân và nghiệp vụ.
- Sidebar chung nhóm các route theo cặp `UI_ROUTES.portal` và `UI_ROUTES.section`, chỉ hiển thị entry có grant hiệu lực. Nhóm phải tương ứng với miền permission: Chấm công, Lịch làm việc, Đơn từ và Cá nhân; không gộp mọi quyền của người dùng vào một nhóm Cá nhân hoặc thêm “của tôi” vào tên nhóm tự phục vụ. Nhóm có thể mở/thu, nhóm chứa trang đang xem tự mở; với role có route nghiệp vụ, các nhóm tự phục vụ ở sau các nhóm nghiệp vụ. Danh tính, Đổi mật khẩu và Đăng xuất giữ ở chân sidebar.
- `ROLE_ADMIN` được cấp `user:create` trong phạm vi `SCOPE_TENANT` để quản trị viên có thể tạo tài khoản nhân sự. Đây là quyền cụ thể, không mở rộng Admin thành toàn quyền nhân sự hoặc bảng lương.
- Miền `GENERAL` biểu diễn bộ quyền phê duyệt cấp công ty của Ban Giám đốc. Bộ quyền gồm đọc hồ sơ chấm công/đơn trong phạm vi, duyệt nghỉ/OT và giải trình, duyệt lương và lệnh chi, duyệt chính sách và cơ cấu tổ chức. V78 đồng bộ bộ quyền này vào `ROLE_EXECUTIVE` với `SCOPE_TENANT`; người thuộc phòng Ban Giám đốc không tự nhận quyền điều hành chỉ từ domain. Các role khác có thể còn grant cùng mã quyền được cấp độc lập trước đó; migration GENERAL không tự thu hồi các grant đó.
- Policy hiện hành cấp `shift:write` cho HR manager cấp 1 ở tenant; Admin IT không nhận thêm quyền lịch nghiệp vụ (thay thế quy ước Admin định nghĩa ca trước chuẩn hóa role/domain). Mẫu ca không chứa giới hạn nhân sự toàn doanh nghiệp; giới hạn 0 nghĩa là không giới hạn. Phân ca và kiểm định biên phải ghi đồng bộ trong cùng giao dịch DB, khóa hàng phòng ban trước khi đếm; đơn đổi ca đang chờ không giữ suất.
- Danh mục ca GET `/api/v1/shifts/all` nhận `shift:read` hoặc `shift:write` ở HTTP và method guard. Response chỉ gồm `id`, `shiftName`, `startTime`, `endTime`.
- Danh mục tổ chức GET `/api/v1/organization/catalog` dành cho `org:read`, chỉ trả ID, tên, trạng thái, quan hệ cha/chi nhánh và `domain` phòng ban.
- Tạo user chỉ khởi tạo `ROLE_STAFF` và materialize permission grant của role này. Phải có phòng ban với domain; `users.role` hoặc `job_titles.default_role` không được tự nâng quyền. Cấp role cao hơn qua API phân vai trò với `roleLevel` rõ ràng.
- `user:onboard` mở luồng tạo và danh sách hồ sơ nhân sự cơ bản trong đúng scope của grant để người làm HR thấy hồ sơ sau khi lưu. Grant này không tương đương `user:read`: response danh sách và thao tác đọc cho người chỉ có `user:onboard`/`user:read_core` không chứa email cá nhân, điện thoại, CCCD, ngày sinh hoặc thông tin ngân hàng. Màn thành viên phòng ban chỉ mở khi grant tổ chức/nhân sự bao phủ phòng đích và luôn trả DTO tối thiểu. Form tạo nhân sự lấy domain từ phòng ban được chọn; preview chỉ mô tả quyền nền `ROLE_STAFF` theo domain, không suy quyền quản lý từ chức danh.
- `contract:salary_read` chỉ cho UI xem lương; form sửa hồ sơ không được dùng `user:update` để sửa trực tiếp số liệu lương khi chưa có contract đề xuất/duyệt thay đổi lương.
- `user:lock` không đồng nghĩa `user:delete`; UI xóa tài khoản chỉ nhận `user:delete`.
- Hồ sơ tự phục vụ được đọc qua GET `/api/v1/profile` với `user:read_own`, chỉ lấy người đang đăng nhập. PUT `/api/v1/profile/bank-account` chỉ đổi ngân hàng của chính người dùng và yêu cầu `user:update_bank_own`; response luôn che số tài khoản và không lộ trường lương. Trang `/employee/profile` dùng chung cho mọi role có grant, không dùng API quản trị theo ID để sửa hồ sơ của chính mình.
- GET kỳ, xác nhận và dòng bảng công phải kiểm grant đọc cùng scope phòng ban trước khi trả dữ liệu; GET kỳ chỉ đọc, không tạo bản ghi. Việc tạo kỳ là command riêng cho người có `timesheet:lock_company` bao phủ toàn công ty. Số liệu nháp phòng ban chỉ để đối chiếu vận hành; snapshot sau khi khóa mới là nguồn tính lương.
- Trên form ngân hàng tự phục vụ, người dùng chọn ngân hàng từ danh mục VietQR thay vì nhập tên tự do. Danh mục lấy từ `https://api.vietqr.io/v2/banks`, cache theo ngày và có snapshot trong `frontend/src/data/banks.json` khi nguồn ngoài không sẵn sàng. Lựa chọn xác định đồng thời `bankName` và `bankBin`; UI chỉ hiển thị tên ngân hàng, không hiển thị BIN cạnh tên.
- Các trường họ tên, email công vụ, cơ cấu và chức danh trên trang tự phục vụ chỉ đọc. `user:update_contact_own` chỉ cho đổi `phoneNumber` và `personalEmail` của tài khoản đang đăng nhập qua PUT `/api/v1/profile/contact`; response PUT chỉ gồm hai trường liên hệ, không phụ thuộc `user:read_own` và không gửi dữ liệu hồ sơ rộng. User save và audit save cùng một transaction; lỗi audit phải rollback cập nhật liên hệ. Không nhận ID từ client và audit chỉ ghi cờ trường thay đổi, không ghi giá trị cũ/mới. Admin IT được mở duy nhất route tự phục vụ `/employee/profile` khi có `user:read_own`; các route nhân viên khác không thuộc baseline Admin. Yêu cầu sửa thông tin nhân sự vẫn cần workflow riêng.

## Rules

- Quyền quản lý lịch không bao hàm duyệt nghỉ, OT, giải trình, tạm ứng hoặc mở lại kỳ. Phải kiểm grant và người quyết định cho từng workflow; thiếu grant của baseline cũ đã được xử lý bởi requestGrants và payrollGrants, không suy từ tên role hay tab đã mở.
- IL-092 đã được sửa: leave:policy_manage của Admin IT không mở API đọc đơn. Guard UI không chứng minh an toàn dữ liệu; luôn kiểm actor policy-only với tập đơn khác rỗng sau mỗi thay đổi grant.

- Quản lý lịch dùng `scheduleGrants` trong RoleDomainPermissionPolicy: manager cấp 1 HR/PAYROLL/TECH/BUSINESS duyệt đổi ca tại phòng trực tiếp được giao, đồng thời được phân ca cùng scope; riêng HR phân ca tenant. Director BUSINESS cấp 1 nhận cả hai quyền ở chi nhánh được giao; GENERAL cấp 2 ở tenant. Không có bổ nhiệm phòng/chi nhánh thì không fallback. Chức danh không điều khiển các grant này, không thay danh mục permission/domain. `refresh_schedule_role_grants_20261127.mjs` provision lại chính role/cấp hiện tại của cohort V83, có backup và kiểm định danh/catalog.
- Đổi ca: cả người gửi và người được mời phải nằm trong scope phê duyệt; cả hai đều không được tự duyệt/từ chối bằng vai trò quản lý. Xác nhận/từ chối lời mời của đồng nghiệp là bước riêng. Duyệt còn đòi quyền phân ca của cả hai lịch, cập nhật trạng thái/ca/định biên trong một giao dịch.
- Một lịch (user, ngày, ca gốc) chỉ tham gia một đơn PENDING, dù ở phía người gửi hay người được mời. Kiểm tra database sau khi giữ khóa tháng của TimesheetRequestGateService; khóa này đã được mọi quyết định đổi ca dùng và giữ tới commit. Không thay kiểm tra này bằng cache idempotency; ngày có nhiều ca vẫn được đổi từng ca độc lập. Đơn trùng lịch sử không bị tự xóa.
- Tham số truy vấn ngày ở GET và DELETE lịch là ISO DATE (YYYY-MM-DD). Thiếu tham số bắt buộc trả 400 VAL_001 với lỗi theo trường; không trả tên kiểu Java hoặc stack trace. OpenAPI phải được sinh lại từ test generator khi đổi binding.

- Quản lý chấm công là trách nhiệm theo system role + domain + cấp bổ nhiệm, được materialize thành grant `ROLE_APPOINTMENT`; không suy từ chức danh hoặc kiểm enum role để bypass runtime grant. `ROLE_MANAGER` cấp 1 trong HR/PAYROLL/TECH/BUSINESS nhận `attendance:approve_remote` trên các phòng trực tiếp được giao quản lý; quyền `attendance:read_scope` cùng scope, riêng HR có phạm vi tenant để tổng hợp công. `ROLE_DIRECTOR` BUSINESS cấp 1 đọc/duyệt trên chi nhánh được giao; GENERAL cấp 2 đọc/duyệt tenant. Nhân viên, thực tập sinh và Admin IT không nhận thêm các grant quản lý này. Không có phòng/chi nhánh được giao thì không fallback tenant.
- Danh mục permission và `domain_permissions` được giữ nguyên khi áp dụng trách nhiệm quản lý chấm công; policy chỉ sử dụng các mã quyền đã tồn tại. Thay policy không tự cập nhật grant của tài khoản cũ: phải cấp lại chính role/cấp hiện tại qua service provisioning, sao lưu trước và kiểm role, domain, chức danh không đổi. Script `scripts/testing/refresh_attendance_role_grants_20261126.mjs` dành riêng cohort V83/20 tài khoản đã xác minh.
- JWT hiện chứa snapshot permission lúc đăng nhập; sau khi provision thêm grant, phải đăng nhập lại để gate authority nhận quyền mới. `auth/me` đọc grant mới không có nghĩa token cũ đã được làm mới. Không bỏ qua cổng đổi mật khẩu bắt buộc khi hậu kiểm nguồn.
- Cấp lại chính role/cấp qua RbacService tái tạo hàng user_role_levels, nên ID/created_at có thể đổi. Kiểm bảo toàn bằng (user_id, role_id, level) và danh tính user; không nhầm hash metadata thay đổi với thay đổi quyền nghiệp vụ. Snapshot credential/lịch/đơn/catalog vẫn phải giữ nguyên khi chỉ refresh grant.
- Bảng chấm công ngày hợp nhất tập người được xem của các grant đọc `attendance:read`, `attendance:read_all`, `attendance:read_dept`, `attendance:read_scope`; filter userId chỉ thu hẹp tập này. Remote submit/pending/approve và correction submit/pending/my-requests trả DTO hữu hạn, không serialize graph JPA của User/Department.

- Mỗi lịch phân ca lưu `department_id` tại thời điểm phân công. Định biên phòng ban × ca × ngày đếm theo snapshot này; đổi phòng ban không tự chuyển các lịch đã xếp. Khi điều chuyển nhân viên còn lịch tương lai, hủy và xếp lại lịch dưới phòng ban mới trước khi sửa hồ sơ.
- Nhiều ca khác nhau trong cùng ngày được phép. Check-in và đơn đổi ca phải chỉ rõ ca khi có nhiều lựa chọn; xóa lịch phải chỉ rõ `shiftId`. `users.shift` là dữ liệu legacy, không tạo lịch hoặc quyền chấm công.
- V32 đã xóa ý nghĩa định biên toàn cục. Không có phép chia chính xác một giới hạn toàn công ty thành nhiều định biên phòng ban; cấu hình mới để trống và mặc định chưa giới hạn, người có `schedule:assign` phải đặt giới hạn tại từng phòng ban. V34 backfill phòng ban của lịch cũ từ hồ sơ hiện tại, không khôi phục được phòng ban tại thời điểm lịch sử.

- Không thêm fallback quyền từ enum role, `users.role` hoặc Job Title.
- Mỗi grant phải có scope concrete; scope không hợp lệ bị từ chối.
- `DEPT_DIRECT` chỉ khớp phòng trực tiếp; `UNIT_TREE` duyệt cây đơn vị.

## Policy catalog visibility

- Policy documents live in a dedicated `policies` catalog, not `system_metadata`; metadata remains key/value runtime configuration.
- `PUBLIC` means visible to authenticated users with `policy:read`, not anonymous internet access.
- `PRIVATE` requires a configured permission that exists in RBAC. Backend filters the document by effective authority and optionally by the reader's department; frontend visibility is not authorization.
- Policy management requires `policy:manage` or `system:config`; content is audit-logged by metadata, not copied into audit values.

## Impact

V28 đã backfill role assignment thành permission grant. Các controller legacy còn cần rà soát resource-level authorization theo action.
# Custom role permission scope configuration

## Context
Role assignments materialize permission grants from `role_permissions` (`scope_type`) directly into `permission_grants`. A custom role with permissions but no mapping cannot be provisioned safely.

## Decision
The role management API accepts one explicit `permissionScopeTypes` value for every selected permission. Supported values are the persisted `AuthorizationScopeType` values. Creating or changing a permission set with a missing, extra, unknown, or invalid scope mapping fails closed.

## Reason
The mapping table key allows one default scope per role and permission. Silently defaulting to company-wide scope would broaden access; leaving stale mappings could also grant scope to removed permissions.

## Impact
Role management UI must collect one scope per selected permission. API DTO changes require regenerating OpenAPI; runtime authorization still depends on grant provisioning and endpoint resource checks.
## Quyết định hậu kiểm 03/12/2026

- HR manager (`ROLE_MANAGER`, domain `HR`, level 1) nhận `user:update` và `user:delete` với phạm vi nghiệp vụ tenant; mỗi thao tác phải kiểm scope đúng permission ghi, không mượn `user:read`. Chuyển phòng cần kiểm cả đích chuyển.
- User đã chốt DELETE hồ sơ là chuyển `INACTIVE`, giữ lịch sử công/đơn/lương và tệp bằng chứng; không xóa vật lý dữ liệu nhân viên.
- JWT phải đối chiếu trạng thái hiện tại trong database để khóa tài khoản có hiệu lực cả với token đã phát trước đó.
- CEO (`ROLE_DIRECTOR`, domain `GENERAL`, level 2) nhận `bank:config` để khởi tạo khóa doanh nghiệp. Không cấp cho ADMIN kỹ thuật, giám đốc chi nhánh hoặc Payroll. Khởi tạo không ghi đè khóa đã có.
- Báo cáo/export lấy scope từ các grant thực sự cho phép thao tác đó; filter chỉ thu hẹp. Không lấy tập người từ một quyền khác khiến file trắng.

