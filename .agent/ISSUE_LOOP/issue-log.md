# Issue Log

> Đây là sổ issue dùng chung của project. Agent bắt buộc đọc file này trước mỗi task có thay đổi repository. Không ghi secret, token, PII hoặc dữ liệu khuôn mặt thật.

## IL-010 — Form nhân sự lộ vai trò phân quyền (System Role) và chức danh (Job Title) cho người dùng

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `personnel-form`, `role-leak`, `job-title`, `ux`, `rbac`, `openapi-contract`
- First seen: 2026-10-03
- Last seen: 2026-10-03
- Recurrence: 0
- Owner/agent: Orca worker (task_e40e2d2514e6)

### Symptom

- `/admin/users/add` có section `Chức danh chuyên môn (Job Title)` và `Vai trò phân quyền hệ thống (System Role)`, trong đó field System Role bị `disabled` chỉ để hiển thị (dead UI).
- Option của dropdown Job Title render Tag vai trò (`getRoleLabel(j.defaultRole)`) và Tag `Cấp {j.level}` — dữ liệu kỹ thuật RBAC lọt vào màn hình nhân sự.
- `/admin/users`: cột `Vai trò` render `getRoleLabel(u.role)`; badge tím cạnh tên nhân viên render `u.jobTitle`; modal sửa có lặp lại cặp Job Title + System Role.
- `/admin/departments` modal danh sách nhân sự có cột `Vai trò` render `getRoleLabel(m.role)`.
- `AdminLayout` hiển thị `getRoleLabel(role)` dưới tên tài khoản đang đăng nhập; chip header rẽ nhánh theo role.

### Reproduction

- Đăng nhập tài khoản `ROLE_ADMIN` → mở `/admin/users/add`, xem khối grid 2 cột giữa form.
- Mở `/admin/users`, xem header cột và badge cạnh tên nhân viên; bấm sửa 1 nhân viên để xem modal.
- Mở `/admin/departments` → chi tiết phòng ban → bảng Nhân sự.

### Root cause

- Verified root cause: form nhân sự bê nguyên mô hình RBAC của backend (`role`, `jobTitle`, `jobTitleId`, `level`) ra UI để người dùng cuối chọn, dù các field này là dữ liệu kỹ thuật hệ thống; backend convention là tự suy ra `role` từ `defaultRole` của chức danh nên UI render thành nội dung chết.
- Verified (theo OpenAPI `User` là request body của `POST /api/v1/admin/users` và `PUT /api/v1/admin/users/{id}`): schema **không có mảng `required`**, tức `role`, `jobTitle`, `jobTitleEntity`, `jobTitleId`, `level` đều optional theo contract.
- Đây là biến thể lặp lại của cùng một pattern đã ghi ở IL-005: sửa form nhưng bỏ sót các bề mặt hiển thị cùng dữ liệu ở list/badge/table/sidebar.

### Resolution / workaround

- Quyết định API contract: vì `User` không có field required, **loại bỏ hoàn toàn** `role` / `jobTitle` / `jobTitleEntity` / `jobTitleId` khỏi payload của cả create và update; không gửi default kỹ thuật nào. Không sửa backend và không sửa OpenAPI generated.
- `AddUser.jsx`: xóa 2 `Form.Item`, xóa state `jobTitles`, xóa lời gọi `metadataApi.getAllJobTitles()`, xóa `handleJobTitleChange`; grid còn lại chuyển từ `grid-cols-1 md:grid-cols-2` sang `grid-cols-1 sm:grid-cols-2` cho 2 trường Ca lương.
- `ManageUsers.jsx`: xóa cột `Vai trò`, badge `u.jobTitle`, `colSpan` 8→7, bỏ `getAllJobTitles` khỏi `loadData`, xóa cặp Form.Item Job Title + System Role trong modal sửa và `handleEditJobTitleChange`; bỏ import không dùng (`Briefcase`, `Shield`, `HelpCircle`, `Tag`, `getRoleLabel`, `ROLE_OPTIONS`, `metadataApi`).
- `ManageDepartments.jsx`: bỏ cột `Vai trò` trong bảng nhân sự phòng ban.
- `AdminLayout.jsx`: bỏ nhãn vai trò dưới tên tài khoản (thay bằng mã nhân viên `employeeCode`), chip header rẽ nhánh theo role → nhãn tĩnh `Cổng quản trị hệ thống`.
- Giữ nguyên tab `Danh mục Chức danh Doanh nghiệp` trong `/admin/metadata` cùng toàn bộ `metadataApi.getAllJobTitles/createJobTitle/...`: đây là màn hình quản trị danh mục (`titleCode`, `level`, `defaultRole`) nên `level`/`defaultRole` là thuộc tính cấu hình bắt buộc nhập tay, không phải dữ liệu hiển thị cho người dùng phổ thông.

### Prevention

- Trước khi kết thúc task ẩn field, grep toàn bộ `frontend/src` cho `getRoleLabel`, `ROLE_OPTIONS`, `jobTitle`, `u.role`, `Cấp`, `Vai trò`, `System Role` và xử lý **mọi** bề mặt hiển thị (form, list, badge, table, sidebar, tooltip, placeholder) — mở rộng checklist IL-005 Prevention cho role/jobTitle.
- Phân biệt bắt buộc: `role` dùng cho route guard/authorization nội bộ (`ProtectedRoute`, `App.jsx`, `AuthContext`, nav menu, `isAdmin`) được giữ nguyên; chỉ cấm **render** trong màn hình user-facing nhân sự.
- Mọi màn hình quản trị danh mục (metadata catalog) được phép hiển thị `level`/`defaultRole` vì đó là thuộc tính cấu hình bắt buộc nhập theo AGENTS §9.
- Trước khi sửa payload API phải đọc `required` trong OpenAPI schema; không suy đoán contract từ backend source (AGENTS §4/§7).

### Verification

- `npm.cmd run lint` exit 0 (không error, chỉ warning pre-existing); `npm.cmd run build` pass, `dist` rebuild 2026-10-03.
- Grep `frontend/src` không còn `getRoleLabel`/`ROLE_OPTIONS`/`jobTitle`/`Vai trò`/`Chức danh`/`Cấp` trong `AddUser.jsx`, `ManageUsers.jsx`, `ManageDepartments.jsx`; chỉ còn 2 comment giải thích trong `AddUser.jsx`/`ManageUsers.jsx` và `ShieldAlert` của menu Nhật ký kiểm toán trong `AdminLayout.jsx`.
- `metadataApi.js` không bị sửa; OpenAPI không bị sửa; backend không bị sửa.

### History

- 2026-10-03: ghi nhận và sửa trong task dứt điểm UX/API flow form nhân sự theo phản hồi user.

## IL-004 — Form chi nhánh bắt người dùng nhập Vĩ độ/Kinh độ (WGS-84) khó hiểu

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `branch-form`, `ux`, `geofence`, `latitude-longitude`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_363d495a24cd)

### Symptom

- Form tạo/sửa chi nhánh (`ManageBranches.jsx`) hiển thị hai ô bắt buộc `Vĩ độ (Latitude - WGS-84)` / `Kinh độ (Longitude - WGS-84)` dạng nhập số tay; người dùng phổ thông không hiểu WGS-84 và dễ nhập sai.
- Trường `accuracyToleranceMeters` có trong payload nhưng không có input tương ứng nên bị kẹt ở giá trị mặc định 50 mà UI không cho biết.
- Các nhãn `Bán kính hàng rào Geofence`, `Ngưỡng sai số GPS tối đa`, `Phương thức xác thực địa điểm`, `Dải IP`, `Wi-Fi SSID` thiếu help text, người dùng không biết chọn giá trị nào.

### Reproduction

- Mở `/admin/branches` → Thêm đơn vị / Chỉnh sửa → xem Section 2 và 3 của modal.

### Root cause

- Verified root cause: UI phơi bày trực tiếp field kỹ thuật backend (latitude/longitude WGS-84, Geofence, GPS accuracy, verificationMode) thay vì luồng chọn vị trí thân thiện (địa chỉ + bản đồ + GPS).

### Resolution / workaround

- Ẩn ô nhập tay latitude/longitude; giữ chúng ở form state (hidden Form.Item) để payload API không đổi. Thêm thẻ `Vị trí đã chọn` hiển thị địa chỉ + hướng dẫn chọn bằng tìm kiếm/GPS/bản đồ; không lộ tọa độ kỹ thuật mặc định.
- Đổi nhãn thân thiện: `Bán kính cho phép chấm công`, `Sai số định vị tối đa cho phép`, `Cách xác nhận nhân viên có mặt`, `Dải địa chỉ IP công ty`, `Tên Wi-Fi công ty`, kèm tooltip/extra ví dụ.
- Đưa `accuracyToleranceMeters` vào mục `Cài đặt nâng cao` có thể thu gọn để không mất dữ liệu API mà không làm rối người dùng phổ thông.

### Prevention

- Khi thêm field kỹ thuật (tọa độ, ngưỡng, enum backend), luôn bọc bằng label/help text tiếng Việt và ưu tiên chọn qua bản đồ/danh sách; không bắt nhập số/toạ độ tay.
- Giữ field kỹ thuật ở form state/request ngay cả khi ẩn khỏi UI để không phá vỡ API contract.

### Verification

- `npm run lint` pass, `npm run build` pass (dist rebuild 2026-10-02).
- Enum hiển thị vẫn qua `displayLabels.js`; không sửa OpenAPI thủ công; payload `handleSubmit` giữ nguyên các field.

### History

- 2026-10-02: ghi nhận và sửa trong task review UX form chi nhánh.
- 2026-10-02: loại bỏ dòng tọa độ kỹ thuật còn sót khỏi thẻ vị trí sau review UX theo người dùng phổ thông.
- 2026-10-02: audit toàn diện phát hiện tọa độ thô còn sót ở bảng danh sách và FaceCamera; đã sửa trong IL-005 (task_16482ec83433).

## IL-001 — API đơn từ trả HTTP 500 khi audit Frontend

- Status: Open
- Severity: High
- Module: `core-backend`, `frontend`
- Tags: `leave-api`, `http-500`, `playwright`, `runtime`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: TBD

### Symptom

- `/admin/leaves` và `/employee/leaves` nhận HTTP 500 từ API đơn từ trong Playwright audit.
- UI vẫn render layout và trạng thái rỗng nhưng không tải được dữ liệu.

### Reproduction

- Khởi chạy backend, đăng nhập bằng tài khoản test và mở hai route trên bằng Frontend Vite.
- Kiểm tra Network/console, một hoặc nhiều request trong nhóm tải leave data trả 500.

### Root cause

- Verified root cause: chưa xác định; cần kiểm tra log backend và contract OpenAPI.
- Hypothesis: lỗi runtime hoặc dữ liệu backend, không kết luận từ riêng UI.

### Resolution / workaround

- Frontend hiển thị trạng thái không có dữ liệu và thông báo lỗi thay vì làm hỏng toàn bộ page.

### Prevention

- Backend bổ sung test cho endpoint đơn từ và kiểm tra log trước khi kết luận UI lỗi.
- E2E dùng fixture dữ liệu ổn định cho leave/shift-change/correction.

### Verification

- Playwright xác nhận route không rỗng, không redirect và không tràn ngang; lỗi 500 vẫn tái hiện.

### History

- 2026-10-02: ghi nhận trong Playwright audit; chờ backend điều tra.

## IL-002 — Camera không được hỗ trợ trong Playwright headless

- Status: Workaround
- Severity: Medium
- Module: `frontend`, `ai-face-service`
- Tags: `camera`, `playwright`, `headless`, `face-verification`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: TBD

### Symptom

- `/employee/dashboard` ghi `NotSupportedError` khi component camera khởi tạo trong Chromium headless.

### Root cause

- Verified root cause: môi trường headless không cung cấp thiết bị camera thật cho luồng kiểm thử hiện tại.

### Resolution / workaround

- Không đánh dấu nhận diện thất bại chỉ dựa trên lỗi camera trong headless audit.
- Dùng mock camera hoặc browser/device có camera khi cần xác minh luồng thật.

### Prevention

- Tách UI smoke test khỏi camera integration test.
- Chuẩn bị fixture/mock media stream cho E2E camera.

### Verification

- Playwright xác nhận page vẫn render; chỉ camera capability bị giới hạn.

### History

- 2026-10-02: ghi nhận trong Playwright audit.

## IL-003 — Ant Design deprecated props gây console warning

- Status: Resolved
- Severity: Low
- Module: `frontend`
- Tags: `antd`, `deprecated`, `console-warning`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Console warning với `destroyOnClose`, `bodyStyle` và static message context.

### Root cause

- Frontend dùng API cũ của Ant Design và static message thay vì context message.

### Resolution

- Đổi sang `destroyOnHidden`, `styles.body` và `App.useApp()` tại trang quản lý đơn từ.

### Prevention

- Khi nâng version Ant Design, chạy lint/build và Playwright console audit.
- Không thêm lại prop API đã deprecated.

### Verification

- Không còn `destroyOnClose` hoặc `bodyStyle` trong `frontend/src`.
- Playwright không còn warning deprecated tương ứng.

### History

- 2026-10-02: đã sửa và xác minh.
- 2026-10-02: audit UI/UX toàn diện (task_16482ec83433) phát hiện static `message` antd vẫn còn ở 6 file (EmployeeLeaves, EmployeeDashboard, ManageSchedules, Payroll, ManageMetadata, AddUser) + `RefreshCw` chưa import gây crash khi danh sách metadata rỗng + import thừa; đã chuyển sang `App.useApp()`, bổ sung import, xóa import thừa. Xem IL-007.

## IL-005 — Tọa độ kỹ thuật còn sót ở bảng chi nhánh và trạng thái GPS FaceCamera

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `branch-table`, `face-camera`, `ux`, `geofence`, `latitude-longitude`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- Bảng `/admin/branches` (ManageBranches.jsx) hiển thị `latitude.toFixed(4), longitude.toFixed(4)` dạng font-mono dưới mỗi địa chỉ, dù form đã ẩn nhập tay theo IL-004.
- FaceCamera hiển thị `GPS: lat, lng` trong badge trạng thái cho nhân viên phổ thông.

### Reproduction

- Mở `/admin/branches` → tab Danh sách → cột địa chỉ. Chấm công ở `/employee/dashboard` khi GPS đã bật.

### Root cause

- Verified root cause: IL-004 chỉ xử lý form nhập liệu, bỏ sót các bề mặt hiển thị tọa độ thô khác (table cell, GPS status badge).

### Resolution / workaround

- Bảng chi nhánh: thay cặp số bằng nhãn `Đã ghim vị trí` + link `Xem bản đồ` (mở Google Maps); giữ link, bỏ số.
- FaceCamera: badge GPS báo `Đã xác định vị trí GPS` thay vì in tọa độ; tọa độ vẫn gửi trong payload API.

### Prevention

- Khi ẩn field kỹ thuật khỏi form, rà soát toàn bộ bề mặt hiển thị cùng dữ liệu (table, badge, tooltip, export) trong cùng task.
- Áp dụng checklist IL-004 Prevention cho mọi field tọa độ/ngưỡng/enum backend.

### Verification

- `npm run lint` pass (exit 0), `npm run build` pass (dist rebuild 2026-10-02).
- Không còn `toFixed(4)` hiển thị tọa độ cho người dùng trong `frontend/src` (chỉ còn xử lý nội bộ khi lưu/chọn vị trí).

### History

- 2026-10-02: ghi nhận và sửa trong audit UI/UX toàn diện.

## IL-006 — Tài khoản ROLE_EXECUTIVE bị điều hướng sai sau đăng nhập/đổi mật khẩu

- Status: Resolved
- Severity: High
- Module: `frontend`
- Tags: `role-redirect`, `executive`, `login`, `navigation`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- Đăng nhập bằng tài khoản Ban lãnh đạo bị đưa về `/employee/dashboard` thay vì `/admin/dashboard` (Login.jsx chỉ rẽ ADMIN/MANAGER).
- Đổi mật khẩu xong cũng rẽ sai tương tự (ChangePassword.jsx); nút `Trang Quản trị` trong EmployeeLayout ẩn với EXECUTIVE.

### Reproduction

- Đăng nhập role ROLE_EXECUTIVE → quan sát route sau login; đổi mật khẩu → quan sát redirect; mở cổng nhân viên bằng tài khoản lãnh đạo.

### Root cause

- Verified root cause: ba điểm rẽ nhánh role liệt kê thiếu `ROLE_EXECUTIVE` dù App.jsx/ProtectedRoute đã cho phép role này vào `/admin`.

### Resolution / workaround

- Bổ sung `ROLE_EXECUTIVE` vào điều kiện redirect ở Login.jsx, ChangePassword.jsx; EmployeeLayout hiển thị nút Trang Quản trị cho cả 3 role quản trị.
- Xóa khối hiển thị mật khẩu demo (`admin123`) khỏi trang Login, thay bằng link quên mật khẩu.

### Prevention

- Khi thêm role mới, grep toàn bộ `ROLE_` trong `frontend/src` và cập nhật mọi điểm rẽ nhánh, không chỉ route guard.
- Không hiển thị credential mặc định trên UI đăng nhập.

### Verification

- `npm run lint` pass, `npm run build` pass (2026-10-02). Kiểm tra tĩnh 3 file đã bao gồm ROLE_EXECUTIVE.

### History

- 2026-10-02: ghi nhận và sửa trong audit UI/UX toàn diện.

## IL-007 — Static antd message, import thiếu/thừa và crash khi metadata rỗng

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `antd`, `deprecated`, `import`, `runtime-crash`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 1
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- 6 file dùng static `message` từ antd (gây console warning theo IL-003): EmployeeLeaves, EmployeeDashboard, ManageSchedules, Payroll, ManageMetadata, AddUser.
- ManageMetadata render `<RefreshCw />` khi danh sách rỗng nhưng chưa import → crash runtime khi filter không khớp.
- Import thừa: Search/UserCheck (ManageSchedules), Send/XCircle (EmployeeDashboard), Bar (AdminDashboard), CheckCircle/XCircle/Shield/CornerDownRight (ManageBranches), Tooltip (ManageMetadata), Search (AuditLogs).

### Reproduction

- Mở `/admin/metadata` khi bộ lọc không khớp bản ghi nào → crash. Mở console ở các trang còn lại thấy warning static message.

### Root cause

- Verified root cause: IL-003 chỉ sửa trang quản lý đơn từ, các page khác vẫn dùng API message cũ; import RefreshCw bị sót khi thêm empty-state.

### Resolution / workaround

- Chuyển toàn bộ sang `App.useApp()` (đã xác minh `main.jsx` bọc `<AntdApp>` toàn app).
- Bổ sung import RefreshCw; xóa import không dùng.
- ManageMetadata `getStatusTag` so sánh theo mã `status === 'ACTIVE'` thay vì so chuỗi nhãn tiếng Việt; hệ số lương lễ tính động từ `payMultiplier` thay vì cứng `300%`.
- AddUser dùng `getRoleLabel()` cho 4 Tag vai trò thay vì nhãn cứng.

### Prevention

- Mở rộng checklist IL-003 cho mọi file mới/sửa: cấm `import { message } from 'antd'`, bắt buộc `App.useApp()`.
- Empty-state nào dùng icon phải kiểm tra import trước khi kết thúc task.

### Verification

- `npm run lint` exit 0, không còn lỗi `jsx-no-undef`; `npm run build` pass (2026-10-02).

### History

- 2026-10-02: tái diễn pattern IL-003 trên diện rộng; ghi nhận Recurrence 1 và sửa trong audit UI/UX toàn diện.

## IL-008 — Thiếu trạng thái loading/error/retry và lỗi UX nhỏ trên 5 page

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `loading-state`, `error-state`, `retry`, `colspan`, `form-ux`, `a11y`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- ManageLeaves, EmployeeLeaves, ManageSchedules, Payroll, EmployeeDashboard: khi API lỗi (ví dụ HTTP 500 đơn từ như IL-001) chỉ hiện dòng trống, không có banner lỗi/nút thử lại; bảng hiện text rỗng ngay cả khi đang tải.
- Form giải trình bắt nhập tay `attendanceId` số trong khi không nơi nào hiển thị ID.
- Form nghỉ phép gửi `type=OT` thay vì mã chuẩn `TANG_CA` trong displayLabels.
- colSpan lệch số cột: ManageSchedules 6/5, ManageLeaves corrections 6/5, EmployeeLeaves corrections 5/4, Payroll 10/9.
- Tiêu đề `Phân Công Ca Làm Việc (Schedules)` ghép tiếng Anh trong ngoặc; cột tổng giờ hiện `Xp` khó hiểu; select tháng/năm và tab chế độ camera thiếu aria-label.

### Reproduction

- Ngắt API hoặc mở khi backend 500 → các page trên không báo lỗi. Mở modal giải trình → không biết điền ID nào.

### Root cause

- Verified root cause: các page chỉ xử lý empty mà không phân biệt loading/error; form dùng field kỹ thuật thay vì chọn từ dữ liệu sẵn có.

### Resolution / workaround

- Thêm `loadError` + banner `role="alert"` + nút Thử lại và hàng loading cho cả 5 page; empty-text phân biệt 3 trạng thái.
- Form giải trình: Select buổi công từ `reportApi.getPersonalHistory()` (`Ngày — Vào/Ra`), giữ `attendanceId` làm value gửi API.
- Loại đơn dùng `LEAVE_REQUEST_TYPE_OPTIONS` (chuẩn `TANG_CA`); sửa colSpan đúng số cột; bỏ `(Schedules)`; `Xp` → `phút`; bổ sung aria-label/select và `role=tablist/tab`.

### Prevention

- Mọi table/list mới phải có đủ 3 trạng thái loading/error/empty + retry; colSpan phải bằng số cột header (kiểm tra khi review).
- Form không bắt nhập ID kỹ thuật nếu UI không hiển thị ID đó; ưu tiên Select từ dữ liệu đã tải.

### Verification

- `npm run lint` exit 0, `npm run build` pass (dist rebuild 2026-10-02).

### History

- 2026-10-02: ghi nhận và sửa trong audit UI/UX toàn diện.

## IL-009 — Ghi shell trực tiếp làm rỗng 5 file frontend, phải khôi phục bằng viết lại

- Status: Resolved
- Severity: Critical
- Module: `frontend`, `docs`
- Tags: `process`, `data-loss`, `shell-write`, `recovery`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- Lệnh PowerShell dùng `WriteAllText` với biểu thức `-replace` lỗi đã ghi đè 5 file (`ManageLeaves`, `EmployeeLeaves`, `ManageSchedules`, `Payroll`, `EmployeeDashboard`) thành 0 byte.

### Reproduction

- Chạy script thay thế `catch (err)` bằng shell thay vì công cụ edit chuyên dụng; toán tử `-replace` nhận sai số tham số, biến kết quả thành mảng rỗng và vẫn ghi file.

### Root cause

- Verified root cause: vi phạm nguyên tắc dùng công cụ file chuyên dụng; script không kiểm tra nội dung trước khi ghi và không có backup.

### Resolution / workaround

- Viết lại toàn bộ 5 file bằng công cụ `write` từ nội dung đã đọc trong phiên audit kèm mọi fix đã áp dụng; xác minh kích thước, lint và build lại.

### Prevention

- Tuyệt đối không dùng shell (`Set-Content`, `WriteAllText`, redirect `>`) để sửa file; chỉ dùng công cụ edit/write.
- Mọi script batch chạm vào file phải dry-run/in nội dung trước khi ghi; dừng ngay khi có lỗi toán tử.

### Verification

- 5 file khôi phục đúng dung lượng; `npm run lint` exit 0; `npm run build` pass (2026-10-02).

### History

- 2026-10-02: ghi nhận và khắc phục trong cùng task audit.
## IL-012 - Row-level scope ban dau dung department string va role, co nguy co lo tenant

- Status: Mitigated / In progress
- Severity: Critical
- Module: core-backend, database
- Tags: multi-tenant, authorization, data-scope, IDOR
- First seen: 2026-10-03
- Last seen: 2026-10-03
- Recurrence: 0

### Symptom

- Mot so endpoint tung dung findAll va so sanh ten phong ban, khong dam bao truong phong chi thay phong truc tiep.

### Resolution / Prevention

- Them tenant schema V7-V10 va DataScopeService.
- Truong phong chi lay department co manager_id la chinh minh; lanh dao chi nhanh moi di xuong cay chi nhanh.
- Khong dung department string cho authorization; moi endpoint moi phai co tenant va scope backend.

### Verification

- Truong phong HN: user 6. Lanh dao chi nhanh HN: user 6,9. Nhan vien IT: user 5.
- Maven compile, Docker startup va Flyway v10 pass.

### Pending

- Scoped query cho schedule, remote check-in, business trip, payroll va audit search.

## IL-013 - Them nhieu @PrePersist gay loi startup

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: jpa, lifecycle, startup
- First seen: 2026-10-03
- Recurrence: 0

### Root cause / Resolution

- Them callback tenant trung voi callback hien co cua LeaveRequest lam Hibernate fail khi khoi tao EntityManager. Da gop vao callback hien co.

### Prevention / Verification

- Kiem tra callback lifecycle truoc khi them moi; backend compile va container start sau V10 da pass.
## IL-014 - Bundle frontend cu va API client sai endpoint lam UI loi

- Status: Resolved
- Severity: High
- Module: frontend, core-backend
- Tags: ui-bundle, api-contract, stale-image, endpoint
- First seen: 2026-10-03
- Last seen: 2026-10-03
- Recurrence: 1 (lien quan pattern IL-010: sua UI nhung bo sot bundle/deploy)

### Symptom

- Man hinh them nhan vien van hien Job Title/System Role/Cấp do container frontend dang phuc vu bundle cu.
- Trang phe duyet don goi `/corrections/all` va `/shift-requests/all`, backend khong co route va tra 500.

### Verified root cause

- Frontend source da bo field ky thuat nhung image dang chay chua duoc rebuild.
- API client khong dong bo voi contract route `/pending` va POST approve/reject cua backend.

### Resolution

- Rebuild frontend image sau khi sua source.
- Doi client sang `/pending`, POST `/{id}/approve` va POST `/{id}/reject`.
- Them kiem tra DataScopeService cho pending/approve/reject doi ca.

### Prevention

- Sau moi thay doi UI phai build image va xac nhan hash asset/container dang phuc vu.
- Moi API client phai doi chieu OpenAPI/controller mapping; khong dat route `/all` hoac `/status` theo suy doan.

### Verification

- `npm run lint` pass (chi con warning hien huu), `npm run build` pass.
- Docker frontend/backend build va startup pass.
- `/api/v1/corrections/pending` va `/api/v1/shift-requests/pending` tra HTTP 200 qua frontend proxy.

## IL-016 - Role hard-code bằng chuỗi trong authorization

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: authorization, enum, role, maintainability
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Resolution / Prevention

- Thêm `UserRole` làm canonical enum, có `value()` cho DB/JWT và `fromValue()` cho dữ liệu cũ.
- Thay authorization/runtime comparison bằng enum; role từ request được normalize trước khi lưu.

### Verification

- Backend compile pass sau khi chuẩn hóa.

### Pending

- Có thể chuyển column `users.role` sang `@Enumerated(EnumType.STRING)` ở migration riêng sau khi kiểm tra API compatibility.

## IL-017 - Màn hình quản lý đơn trắng khi một API phụ trả lỗi

- Status: Resolved
- Severity: High
- Module: frontend, core-backend
- Tags: ui, partial-failure, api, leaves
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Root cause / Resolution

- Bundle cũ gọi `/shift-requests/all` và `/corrections/all`; backend trả 500, `Promise.all` làm toàn bộ loader reject.
- Đồng bộ API client về `/pending`, đổi màn hình sang `Promise.allSettled` để lỗi một tab không làm trắng toàn trang.

### Verification

- Frontend lint pass; Docker frontend rebuild/restart.
- Log mới ghi nhận `/shift-requests/pending`, `/corrections/pending`, `/leaves/all` đều HTTP 200.

### Pending

- Bổ sung E2E test với từng API trả 401/403/500.

## IL-019 - Cột nhân viên trống trên màn hình phê duyệt đơn

- Status: Resolved
- Severity: Medium
- Module: frontend
- Tags: api-mapping, ui, leaves, dto
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Root cause / Resolution

- Backend DTO dùng `userName`; frontend đọc `employeeName`. Correction trả entity có `user.fullName` và timestamp `requestedCheckInTime`.
- Thêm normalize adapter tại `ManageLeaves.jsx` cho leave, shift request và correction.

### Prevention / Verification

- Đối chiếu response schema trước khi bind UI; không tự đặt tên field khác contract.
- Frontend lint/build pass.

## IL-018 - Status nghiệp vụ bị hard-code bằng chuỗi

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: enum, status, authorization, maintainability
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Resolution / Prevention

- Thêm `AccountStatus`, `ApprovalStatus` và `LeaveRequestType`; tiếp tục dùng `AttendanceStatus` cho trạng thái chấm công.
- Thay so sánh/ghi status trong auth, admin, leave, correction, shift request, remote check-in, catalog services, scheduler, report và email bằng enum.
- Status từ request/API được normalize qua enum trước khi lưu; literal chỉ còn ở định nghĩa enum hoặc boundary tương thích persistence/query.

### Verification

- `mvn -q -DskipTests compile` pass sau khi chuẩn hóa enum.

### Pending

- Có thể đổi các field JPA `String status` sang enum trực tiếp ở migration/API compatibility phase riêng.

## IL-015 - Mot so luong van hanh con query ngoai tenant/scope

- Status: Resolved (phase 2)
- Severity: Critical
- Module: core-backend
- Tags: multi-tenant, data-scope, IDOR, schedule, attendance, payroll
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Symptom

- Schedule, remote check-in, manual checkout, shift va report/payroll con dung query khong co tenant/scope o boundary.

### Root cause / Resolution / Prevention

- Phase foundation chua bao phu cac endpoint van hanh phu.
- Bo sung repository method theo tenant, user, khoang ngay va trang thai; dung `DataScopeService.canAccessUser` truoc moi target ID.
- Payroll/export query truc tiep theo tenant va `visibleUserIds`, khong loc tre sau khi tinh toan.

### Verification

- `mvn -q -DskipTests compile` pass.
- Da ghi sequence diagram phase 2 va ho so milestone 2.

### Pending

- Business trip, payroll snapshot va audit search can phase API rieng; chay smoke matrix sau deploy.
