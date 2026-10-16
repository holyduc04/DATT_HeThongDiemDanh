# API và giao diện theo permission

## 1. Contract hiện tại và giới hạn

Nguồn tham chiếu duy nhất cho endpoint hiện có: [OpenAPI JSON](../core-backend/openapi.json). Danh sách dưới đây là lát cắt phục vụ thiết kế, không khẳng định runtime đã đồng bộ với spec.

| Contract hiện có | Khoảng cách cần xử lý khi triển khai |
| --- | --- |
| `GET /api/v1/permissions`, `GET/POST /api/v1/roles`, `POST /api/v1/users/{id}/roles` | Mô hình grant có nguồn, scope và ticket chưa được thể hiện đầy đủ; không cho thao tác cũ bỏ qua phê duyệt |
| `GET/POST /api/v1/admin/users`, `PUT /api/v1/admin/users/{id}` | Tách hồ sơ hành chính, mức lương, tài khoản ngân hàng và cấp quyền; không dùng một DTO ghi tất cả |
| `GET/POST /api/v1/schedules` | Áp dụng predicate theo quyền xếp/đọc ca; kiểm tra từng nhân viên và phạm vi cả batch |
| `POST /api/v1/leaves/submit`, `GET /api/v1/leaves/my-requests`, `PUT /api/v1/leaves/{id}/status` | Không nhận trạng thái đích tùy ý; backend xác định transition theo hành động và loại đơn |
| `POST /api/v1/shift-requests/submit`, `POST /api/v1/shift-requests/{id}/approve` | Cần bước người nhận đồng ý và đủ xác nhận quản lý trước cập nhật hai lịch |
| `GET /api/v1/reports/payroll`, `POST /api/v1/reports/payroll/lock` | Không coi khóa kỳ lương cũ là đầy đủ chuỗi khóa công → tính → kiểm tra → phê duyệt |
| `POST /api/v1/digital-signature/sign-payroll`, `GET /api/v1/digital-signature/payroll-order` | Bổ sung guard phê duyệt, mandate, hạn mức, snapshot, nghĩa vụ và đối soát |
| `GET/POST /api/v1/system/tenants`, `PUT /api/v1/system/tenants/{id}/status` | Platform chỉ quản lý metadata doanh nghiệp, không được đọc dữ liệu nhân sự tenant |

Không sửa OpenAPI bằng tay. Khi triển khai: sửa backend DTO/handler → chạy quy trình generate OpenAPI của repository → kiểm diff contract → regenerate client nếu dự án có → cập nhật FE và test. Các Interface ở tài liệu 02/06 **không phải endpoint đã tồn tại**.

## 2. Hình dạng contract đích đề xuất

- Actor lấy từ phiên xác thực; token mang accountId + membershipId + tenantId đã ký. Không tin `actorId`, tenant, membership hay danh sách scope do FE gửi; đổi doanh nghiệp phát token mới.
- Query có pagination, sort allowlist và filter nghiệp vụ. Backend thêm predicate authorization trước đếm, phân trang và tính tổng; không lấy toàn bộ rồi lọc ở FE.
- Command mang `expectedVersion`, dữ liệu nghiệp vụ và khóa chống gửi lặp khi có side effect. Backend tải resource, kiểm quyền và guard lại tại thời điểm ghi.
- Tách DTO: hồ sơ cơ bản; thông tin hợp đồng; thông tin ngân hàng; phiếu lương; audit đã lọc trường. Không gửi dữ liệu thô xuống rồi dùng CSS để che.
- Response capability đề xuất: `allowedActions` trên đúng resource, các trường không được đọc bị loại khỏi DTO hoặc trả trạng thái masked theo schema rõ ràng. Capability chỉ hỗ trợ UX, không thay thế backend authorization.
- Phân biệt chưa đăng nhập, thiếu quyền, resource không thấy trong scope, xung đột phiên bản/trạng thái, dữ liệu không hợp lệ. Lỗi không tiết lộ tên nhân viên hoặc sự tồn tại resource ngoài tenant.
- File/export/download, notification và WebSocket áp dụng cùng scope; URL công khai không được dùng làm đường vòng đọc hồ sơ, ảnh mặt hoặc bảng lương.

## 3. Điều hướng và hành động

| Màn hình | Điều kiện |
| --- | --- |
| Phiếu lương cá nhân | `payroll:read_own` với SELF; không làm xuất hiện quản trị lương |
| Quản trị lương | Có ít nhất một quyền calculate, verify, reject, approve, read_all, disbursement:create/sign_approve, reconcile_paid, adjustment_create đúng namespace matrix; mỗi tab/action kiểm riêng |
| Đơn từ | `leave:read_scope`, `leave:approve`, `leave:approve_ot` hoặc `correction:approve`; người chỉ có quyền duyệt được đọc tối thiểu đúng hàng cần xử lý |
| Cấu hình IT | `system:config`; không chuyển IT Admin sang giám sát platform |
| Nhân sự | `user:read_core`; ngân hàng và lương hợp đồng kiểm hai quyền độc lập kèm scope |
| Quản trị nền tảng | Quyền PLATFORM tương ứng, không có ESS hay drill-down nhân sự khách hàng |

Không dùng wildcard `payroll:*` để mở menu. Route bị từ chối hiển thị trang không có quyền hoặc chuyển đến route có capability hợp lệ; tránh vòng redirect và trang trắng. Kiểm tra loading, lỗi API, rỗng và phiên hết hạn riêng.

## 4. Quy tắc hiển thị

- Enum từ BE map một nhãn tiếng Việt qua `frontend/src/utils/displayLabels.js`; enum lạ hiển thị `Chưa xác định`, không fallback mã.
- Tên chức danh chỉ hiển thị tên; không ghép role, cấp, code hoặc tiếng Anh trong ngoặc. Chức danh và quyền không tự đồng nhất.
- Form tiếp nhận có lựa chọn chức danh; bỏ trường phân quyền kỹ thuật khỏi form nhân sự thông thường. Cấp quyền thực hiện ở workflow chuyên trách.
- Định vị chi nhánh dùng tìm địa chỉ, chọn điểm bản đồ và bán kính dễ hiểu; tọa độ kỹ thuật chỉ ở phần cấu hình nâng cao cho người được phép, không bắt người dùng phổ thông hiểu lat/long.
- Trường dài có vùng xem đầy đủ/tooltip; nhãn trạng thái không bị cắt. Tiền, ngày giờ theo locale, timezone doanh nghiệp và schema; không tự chuyển ngày nghiệp vụ bằng UTC gây lệch ngày.
- Nút hành động phản ánh capability và state; sau mutation tải lại resource/capability. Không so sánh literal status/role rải rác: enum dùng chung theo contract.

## 5. Nghiệm thu giao diện dự kiến

Playwright kiểm từng route/tab/form theo persona, cả truy cập URL trực tiếp; kiểm empty/error/loading, bàn phím, label, focus modal, màn hình nhỏ, dữ liệu dài và API lỗi. Kiểm network response không chứa trường bị cấm, không chỉ chụp ảnh giao diện. Đây là kế hoạch kiểm thử, **chưa chạy trong task tài liệu**.
