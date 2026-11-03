# Runtime phân quyền bằng permission grant

## Decision

- Quyền hiệu lực chỉ lấy từ `permission_grants` đang hoạt động và còn hiệu lực.
- Role chỉ là bundle cấp phát. Khi gán role, backend materialize grant qua `role_permission_scope_types` và `authority_sources`.
- Job Title là dữ liệu nhân sự, không được dùng để authorize.
- Route guard chỉ kiểm permission, không dùng `ROLE_*` làm bypass.
- Điều hướng frontend phải chọn trang đầu có route và permission khớp grant hiệu lực; đăng nhập, đổi mật khẩu, root và liên kết giữa các cổng dùng cùng một quy tắc. Quyền hành động chưa có workflow không được coi là đã có lối vào chỉ vì menu dẫn tới trang đọc dữ liệu.
- `frontend/src/config/roleUiMap.tsx` là nguồn cấu hình role → UI, route → permission cho menu, trang đầu và route guard. `docs/reviews/permission-ui-matrix.md` là tài liệu rà soát duy nhất theo cả hai chiều role → route và permission → UI; khi đổi role bundle hoặc route phải cập nhật ma trận này. Map role là baseline trình bày, còn quyền runtime luôn theo grant hiệu lực.
- Mọi role dùng cùng `WorkspaceLayout.jsx`; `UI_ROUTES` còn đăng ký component của từng màn hình. `App.jsx` dựng route từ catalogue này; menu cùng đọc catalogue và lọc theo grant. Không duy trì hai khung giao diện hoặc hai danh sách route riêng cho cổng cá nhân và nghiệp vụ.
- Sidebar chung nhóm các route theo cặp `UI_ROUTES.portal` và `UI_ROUTES.section`, chỉ hiển thị entry có grant hiệu lực. Nhóm phải tương ứng với miền permission: Chấm công, Lịch làm việc, Đơn từ và Cá nhân; không gộp mọi quyền của người dùng vào một nhóm Cá nhân hoặc thêm “của tôi” vào tên nhóm tự phục vụ. Nhóm có thể mở/thu, nhóm chứa trang đang xem tự mở; với role có route nghiệp vụ, các nhóm tự phục vụ ở sau các nhóm nghiệp vụ. Danh tính, Đổi mật khẩu và Đăng xuất giữ ở chân sidebar.
- `ROLE_ADMIN` được cấp `user:create` trong phạm vi `SCOPE_TENANT` để quản trị viên có thể tạo tài khoản nhân sự. Đây là quyền cụ thể, không mở rộng Admin thành toàn quyền nhân sự hoặc bảng lương.
- Miền `GENERAL` biểu diễn bộ quyền phê duyệt cấp công ty của Ban Giám đốc. Bộ quyền gồm đọc hồ sơ chấm công/đơn trong phạm vi, duyệt nghỉ/OT và giải trình, duyệt lương và lệnh chi, duyệt chính sách và cơ cấu tổ chức. V78 đồng bộ bộ quyền này vào `ROLE_EXECUTIVE` với `SCOPE_TENANT`; người thuộc phòng Ban Giám đốc không tự nhận quyền điều hành chỉ từ domain. Các role khác có thể còn grant cùng mã quyền được cấp độc lập trước đó; migration GENERAL không tự thu hồi các grant đó.
- Admin mặc định có `shift:write` để định nghĩa tên và khung giờ ca; không có `schedule:assign`. Nhân sự và quản lý trực tiếp dùng `schedule:assign` theo scope hiệu lực để phân ca và đặt định biên theo phòng ban × mẫu ca. Mẫu ca không chứa giới hạn nhân sự toàn doanh nghiệp; giới hạn 0 nghĩa là không giới hạn. Phân ca và kiểm định biên phải ghi đồng bộ trong cùng giao dịch DB, khóa hàng phòng ban trước khi đếm; đơn đổi ca đang chờ không giữ suất.
- Tạo user chỉ khởi tạo `ROLE_EMPLOYEE` và materialize permission grant của role này. `users.role` hoặc `job_titles.default_role` không được tự nâng quyền cho tài khoản mới; cấp role cao hơn qua luồng phân quyền riêng.
- `contract:salary_read` chỉ cho UI xem lương; form sửa hồ sơ không được dùng `user:update` để sửa trực tiếp số liệu lương khi chưa có contract đề xuất/duyệt thay đổi lương.
- `user:lock` không đồng nghĩa `user:delete`; UI xóa tài khoản chỉ nhận `user:delete`.
- Hồ sơ tự phục vụ được đọc qua GET `/api/v1/profile` với `user:read_own`, chỉ lấy người đang đăng nhập. PUT `/api/v1/profile/bank-account` chỉ đổi ngân hàng của chính người dùng và yêu cầu `user:update_bank_own`; response luôn che số tài khoản và không lộ trường lương. Trang `/employee/profile` dùng chung cho mọi role có grant, không dùng API quản trị theo ID để sửa hồ sơ của chính mình.
- GET kỳ, xác nhận và dòng bảng công phải kiểm grant đọc cùng scope phòng ban trước khi trả dữ liệu; GET kỳ chỉ đọc, không tạo bản ghi. Việc tạo kỳ là command riêng cho người có `timesheet:lock_company` bao phủ toàn công ty. Số liệu nháp phòng ban chỉ để đối chiếu vận hành; snapshot sau khi khóa mới là nguồn tính lương.
- Trên form ngân hàng tự phục vụ, người dùng chọn ngân hàng từ danh mục VietQR thay vì nhập tên tự do. Danh mục lấy từ `https://api.vietqr.io/v2/banks`, cache theo ngày và có snapshot trong `frontend/src/data/banks.json` khi nguồn ngoài không sẵn sàng. Lựa chọn xác định đồng thời `bankName` và `bankBin`; UI chỉ hiển thị tên ngân hàng, không hiển thị BIN cạnh tên.
- Các trường họ tên, email, cơ cấu và chức danh trên trang tự phục vụ chỉ đọc. `user:update_contact_own` và yêu cầu sửa thông tin cần contract/dữ liệu riêng trước khi mở form chỉnh sửa.

## Rules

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
Role assignments materialize permission grants from `role_permission_scope_types`. A custom role with permissions but no mapping cannot be provisioned safely.

## Decision
The role management API accepts one explicit `permissionScopeTypes` value for every selected permission. Supported values are the persisted `AuthorizationScopeType` values. Creating or changing a permission set with a missing, extra, unknown, or invalid scope mapping fails closed.

## Reason
The mapping table key allows one default scope per role and permission. Silently defaulting to company-wide scope would broaden access; leaving stale mappings could also grant scope to removed permissions.

## Impact
Role management UI must collect one scope per selected permission. API DTO changes require regenerating OpenAPI; runtime authorization still depends on grant provisioning and endpoint resource checks.
