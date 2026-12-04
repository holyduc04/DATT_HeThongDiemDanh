# Kiểm thử luồng nhân sự theo system role và domain — 25/11/2026

> Các bảng và kết luận đầu tài liệu ghi trạng thái trước khi sửa. Kết quả sau sửa ngày 26/11/2026 nằm ở mục **Hậu kiểm sau sửa lỗi** cuối tài liệu.

## Môi trường và phạm vi

- Nguồn dữ liệu: `attendance_current` Flyway V83, 20 tài khoản, 5 domain, 5 role đang dùng và 6 chức danh. Chỉ đọc nguồn; tạo clone `attendance_hr_qa_20261125` với cùng 20 tài khoản, backend riêng tại `127.0.0.1:18080` và frontend riêng tại `127.0.0.1:15173`.
- Thao tác đổi mật khẩu bắt buộc, tạo hồ sơ và phân ca chỉ thực hiện trên clone. Sau kiểm thử, clone có 26 tài khoản; nguồn vẫn 20. Mật khẩu/token và bằng chứng chi tiết giữ trong `.local-backups/hr-flow-qa-20261125/`, không đưa vào tài liệu này.
- Contract API đối chiếu từ `openapi.json`: `POST /api/v1/auth/login`, `GET /api/v1/auth/me`, `POST /api/v1/auth/change-password`, `GET/POST /api/v1/admin/users`, `GET /api/v1/branches`, `GET /api/v1/departments`, `GET /api/v1/job-titles`, `GET /api/v1/profile`, `GET /api/v1/departments/{id}/members`, `GET/POST /api/v1/schedules`. Kiểm tra route/menu theo `frontend/src/config/roleUiMap.tsx`.
- Tài khoản dùng: `nhung.dh@demo.local` (HR, `ROLE_MANAGER`), `hr.staff@demo.local` (HR, `ROLE_STAFF`), `intern.hr@demo.local` (HR, `ROLE_INTERN`), `employee.hn@demo.local` (BUSINESS, `ROLE_STAFF`), `cb.specialist@demo.local` (PAYROLL, `ROLE_STAFF`) và `admin@congty.com` (TECH, `ROLE_ADMIN`).

## Kết quả API

| Tình huống | HR manager | HR staff | HR intern | BUSINESS staff | PAYROLL staff | TECH admin |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Đăng nhập và `auth/me` sau xử lý đổi mật khẩu trên clone | Đạt | Đạt | Đạt | Đạt | Đạt | Đạt |
| `GET /api/v1/admin/users` | 403 | 403 | 403 | 403 | 403 | 200, 20 hồ sơ trước khi ghi |
| Đọc chi nhánh/phòng ban/chức danh | 200/200/200 | 200/200/200 | 200/200/200 | 200/200/200 | 200/200/200 | 200/200/200 |
| `GET /api/v1/profile` | 200 | 200 | 200 | 200 | 200 | 200 |
| `POST /api/v1/admin/users` với hồ sơ HR hợp lệ | 200, tạo `ROLE_STAFF` | 200, tạo `ROLE_STAFF` | 403 | 403 | 403 | Không thử ghi |

- Hai hồ sơ HR tạo qua API được lưu tại phòng HR (`departmentId=16`), chức danh `OFFICIAL_STAFF` (`jobTitleId=83`), role `ROLE_STAFF`; admin đọc lại được hai bản ghi. HR manager và HR staff cùng có grant `user:onboard`, nhưng không có `user:read_core`/`user:read`.
- HR manager tạo được nhân sự ở phòng BUSINESS (`departmentId=18`) và hệ thống gán `ROLE_STAFF`. Đây là phạm vi onboarding liên phòng của quyền HR hiện hành; cần xác nhận chính sách phạm vi đích nếu nghiệp vụ muốn giới hạn theo chi nhánh/phòng.
- Payload cố gửi `role=ROLE_ADMIN` khi HR manager tạo người: HTTP 200 nhưng tài khoản được tạo vẫn là `ROLE_STAFF`, đạt kiểm tra chống tự nâng role qua request.
- Chức danh `CEO` với phòng HR được chấp nhận nhưng role tài khoản mới vẫn là `ROLE_STAFF`. Gửi `CEO` mà bỏ phòng ban bị 400. Điều này xác nhận chức danh không tự nâng system role.
- Tài khoản HR staff và HR intern trong seed có `mustChangePassword=true`; nếu chưa đổi mật khẩu, các API nghiệp vụ trả 403 do cổng đổi mật khẩu. Đã đổi trên clone trước khi đánh giá quyền, không nhầm 403 này với RBAC.

## Kết quả giao diện

| Tài khoản | Sau đăng nhập | Menu nhân sự | Mở trực tiếp `/hr/users` | Mở `/hr/users/add` |
| --- | --- | --- | --- | --- |
| HR manager | `/hr/users/add` | Chỉ có “Thêm nhân viên” | Chuyển về `/hr/users/add` | Form hiển thị |
| HR staff | `/employee/dashboard` | Có “Thêm nhân viên” | Chuyển về `/employee/dashboard` | Form hiển thị |
| HR intern | `/employee/dashboard` | Không có | Chuyển về `/employee/dashboard` | Bị chặn |
| BUSINESS staff | `/employee/dashboard` | Không có | Chuyển về `/employee/dashboard` | Bị chặn |

**Luồng chưa đạt:** HR manager/staff có thể tạo hồ sơ nhưng không có trang để xem hồ sơ vừa tạo. `AddUser.jsx` đang điều hướng về `/hr/users` sau khi tạo; route này lại yêu cầu `user:read_core`/`user:read`, nên sẽ bị guard chuyển đi. Cần thống nhất quyền đọc phù hợp và phạm vi dữ liệu HR trước khi sửa UI/API; không nên cấp đọc toàn công ty chỉ để khắc phục điều hướng.

**Lượt UI trọn vẹn sau khi Docker hoạt động lại:** HR manager điền form và bấm “Hoàn tất & Tạo tài khoản”; clone tạo bản ghi `id=1327`, role `ROLE_STAFF`, domain HR, chức danh `OFFICIAL_STAFF`. Form sau đó trống tại `/hr/users/add`, không hiển thị hồ sơ vừa tạo. Nguồn vẫn 20 tài khoản, clone tăng từ 25 lên 26.

**Xem trước quyền sai:** Form mặc định chọn chức danh `CEO` vì sắp xếp `level` giảm dần. `buildPermissionPreview` suy quyền quản lý từ mã chức danh; trong khi API tạo người với chính chức danh đó vẫn gán `ROLE_STAFF`. Khối xem trước vì vậy gợi quyền giám đốc không phản ánh quyền hiệu lực. Xem IL-102.

## Kiểm tra phân ca và phạm vi dữ liệu

- HR manager `GET /api/v1/schedules/assignable-users` trả 26 người và `assignable-departments` trả 7 phòng; `POST /api/v1/schedules` xếp ca ngày 01/12/2026 cho hồ sơ QA `id=1327` trả 200. Trên `/hr/schedules`, bảng hiển thị đúng 1 lịch và thông tin ca. HR staff, HR intern và BUSINESS staff gửi cùng request phân ca đều bị 403. Dùng tham số `YYYY-MM-DD`, HR manager đọc lại được lịch; các actor còn lại nhận danh sách rỗng theo phạm vi của mình.
- OpenAPI generated khai báo `startDate`/`endDate` của `GET /api/v1/schedules` là `string(date-time)`, nhưng runtime nhận `YYYY-MM-DD`; gửi ngày giờ ISO đúng contract trả 500 `SYS_001` vì chuyển sang `java.sql.Date` thất bại. Frontend hiện gửi ngày nên màn lịch hoạt động. Đây là sai lệch API contract, xem IL-104.
- BUSINESS staff không có `user:read`/`user:read_core`, `GET /api/v1/admin/users` trả 403, nhưng `GET /api/v1/departments/16/members` của HR trả 200. Response dùng `UserResponseDTO` chứa trường PII; trên clone, 5/8 hồ sơ có email cá nhân, điện thoại, CCCD và ngày sinh khác null. Kiểm chỉ đọc trên nguồn cũng trả 200 với 3 thành viên HR nhưng các PII này đang null. Không xuất giá trị PII. Xem IL-103.

## Giới hạn và bước cần kiểm tiếp

- Daemon Chrome DevTools CLI của phiên đầu lỗi named pipe `EADDRINUSE`; dùng `sessionId` riêng đã hoàn tất lượt gửi form và kiểm màn lịch. Chưa đối chiếu trực tiếp grant của hồ sơ có title `CEO`; API chỉ xác nhận role `ROLE_STAFF`.
- Chưa thử đăng ký khuôn mặt vì không có ảnh kiểm thử hợp lệ trong phiên này; chưa thử gửi email kích hoạt vì SMTP thật chưa cấu hình. Chưa kiểm workflow sửa/xóa hồ sơ do HR manager/staff hiện không có grant tương ứng.
- Kết quả này kiểm luồng onboarding và phân ca đại diện của HR; các workflow HR khác và toàn bộ role còn lại vẫn theo IL-096.

## Kết luận

- **Đạt:** đăng nhập sau đổi mật khẩu, đọc metadata/profile, HR manager/staff tạo hồ sơ, UI gửi form thành công, người không có `user:onboard` bị chặn, request tự gán `ROLE_ADMIN` không nâng quyền; HR manager phân ca thành công, actor không có quyền phân ca bị chặn.
- **Chưa đạt:** danh sách/chi tiết hồ sơ cho người tạo và điều hướng sau lưu; preview quyền dựa trên chức danh; API thành viên phòng ban trả PII chéo domain; OpenAPI lịch ca sai kiểu ngày runtime.
- **Chưa kiểm xong:** face enrollment, gửi email kích hoạt và các chức năng HR còn lại.

## Hậu kiểm sau sửa lỗi — 26/11/2026

- Backend và frontend được build lại, backend QA chạy riêng trên clone `attendance_hr_qa_20261125`. Nguồn `attendance_current` không nhận request ghi trong lượt hậu kiểm này; kiểm lại qua API nguồn vẫn có 20 tài khoản. OpenAPI generated chỉ khai báo PUT/DELETE cho `/api/v1/admin/users/{id}`; phương thức GET ngoài contract nay trả 405 `SYS_004` thay vì 500 (IL-105).
- HR manager và HR staff: `GET /api/v1/admin/users?page=0&size=100` và `/api/v1/admin/users/all` đều trả 200, thấy 27 hồ sơ của clone sau lượt tạo mới; tổng số giá trị khác null trong các trường email cá nhân, điện thoại, CCCD, ngày sinh và ngân hàng là 0 ở cả hai response. HR intern, BUSINESS staff và PAYROLL staff đều nhận 403. Admin IT có `user:read` vẫn xem được dữ liệu theo grant của mình.
- `GET /api/v1/departments/16/members`: HR manager/staff trả 200 với 9 thành viên sau lượt tạo mới và không có key PII; BUSINESS staff, PAYROLL staff và HR intern đều nhận 403. DTO thành viên chỉ có mã nội bộ, họ tên, email công việc, ca và trạng thái.
- HR manager `GET /api/v1/schedules` với `YYYY-MM-DD` trả 200; gửi `date-time` trả 400. `OpenApiGeneratorTest` sinh lại contract với `format: date` cho cả hai tham số.
- Form tạo nhân sự đã bỏ chọn sẵn chức danh CEO; người tạo phải chọn phòng ban để xác định domain. Khối preview nhận `ROLE_STAFF` và domain, không suy quyền quản lý từ chức danh. Test utility Node và frontend Docker build đạt.
- Chrome QA: HR manager/staff đăng nhập về `/hr/users`, có menu Hồ sơ nhân sự và mở được danh sách/form; BUSINESS staff bị guard chuyển về `/employee/dashboard`. HR manager gửi form với dữ liệu giả lập trên clone, tạo hồ sơ `id=1328`, role `ROLE_STAFF`, phòng HR `id=16`, chức danh Nhân viên `id=83`; giao diện chuyển về `/hr/users` và có bản ghi mới. Không đăng ký khuôn mặt hoặc gửi email thật trong lượt này.
- Đã cập nhật container backend/frontend local bằng các image vừa build. Hậu kiểm chỉ đọc trên nguồn: 20 tài khoản; HR manager GET danh sách 200, BUSINESS staff GET danh sách và thành viên HR 403; lịch ngày trả 200, ngày giờ trả 400; frontend `:5173/hr/users` và OpenAPI backend `:8080/v3/api-docs` đều phản hồi 200.
