# Rà soát lối vào UI theo vai trò và quyền — 2026-10-21

Đối chiếu chi tiết permission → route/nút và phần thiếu contract hiện được cập nhật tại [permission-ui-matrix.md](permission-ui-matrix.md). Từ đợt tiếp theo cùng ngày đã bổ sung bảng công kỳ, quản lý vai trò tùy chỉnh, tab ngày nghỉ/chính sách phép theo grant và sửa quyền duyệt đổi ca. Bảng dưới đây là trạng thái ở lần rà đầu, không phải kết luận hoàn tất.

## Phạm vi và nguồn đối chiếu

Đối chiếu sáu vai trò trong ma trận V11.1, mapping grant mặc định ở V20, các route trong `frontend/src/App.jsx`, menu hai layout và endpoint trong `openapi.yaml`. Đây là rà soát source; chưa đăng nhập thử từng tài khoản trên database vận hành. Quyền hiệu lực vẫn do `permission_grants` backend quyết định.

| Vai trò | Lối vào hiện có theo grant | Thiếu workflow nổi bật |
| --- | --- | --- |
| Employee | Cổng cá nhân: điểm danh, lịch sử công, đơn từ | Hồ sơ cá nhân, đổi ngân hàng, phiếu lương riêng, đề xuất đổi ca, đăng ký Face ID lần đầu |
| Line Manager | Dashboard bộ phận, hồ sơ nhân viên, phân ca, bảng công, duyệt công từ xa, duyệt đơn, audit | Xác nhận công phòng ban, duyệt đổi ca, ủy quyền |
| HR Officer | Dashboard, hồ sơ nhân viên, cơ cấu, ca kíp, bảng công, duyệt công từ xa, đơn từ | Khóa/trả bảng công, xác minh Face ID, hợp đồng lương, chính sách nghỉ phép |
| Payroll Officer | Hồ sơ cơ bản, bảng công, bảng lương, cổng cá nhân | Kiểm tra/trả bảng lương, lệnh chi, đối soát, báo cáo quỹ lương riêng |
| Executive | Dashboard, hồ sơ cơ bản, bảng công, đơn từ, bảng lương, audit | Duyệt cơ cấu/quy chế, duyệt mức lương, duyệt role đặc quyền, ký lệnh chi theo thẩm quyền |
| Admin | Hồ sơ cơ bản, bảng công, cấu hình, giám sát, audit, tạo nhân viên, cổng cá nhân | Cấp role tiêu chuẩn, quản trị thiết bị/địa điểm theo quyền riêng; grant `report:executive` còn sai ma trận theo IL-035 |

## Đã nối trong đợt này

- Đường dẫn mặc định sau đăng nhập, đổi mật khẩu, vào `/` và từ cổng cá nhân cùng lấy trang đầu có route phù hợp permission thực tế.
- Link cổng nghiệp vụ hiển thị cả trên màn hình nhỏ.
- Người chỉ có `user:create` thấy mục “Thêm nhân viên” và mở được `/admin/users/add`.
- Nhóm quyền đọc chấm công có màn hình `/admin/attendance`, dùng API bản ghi ngày trong OpenAPI. Người có `attendance:approve_remote` thấy danh sách yêu cầu từ xa và thao tác duyệt/từ chối.
- Bổ sung `attendance:read_scope`, `leave:read_scope`, `leave:approve_ot` vào lối vào tương ứng.

## Cần triển khai tiếp

- Mỗi quyền hành động ở cột thiếu workflow cần thiết kế form, trạng thái, guard và kiểm tra scope theo API cụ thể. Không dùng một route đọc dữ liệu làm bằng chứng quyền hành động đã có UI.
- `report:branch` và `report:payroll_summary` chưa có màn hình báo cáo chuyên biệt; tài khoản có duy nhất một trong hai quyền vẫn vào cổng cá nhân.
- IL-035: thu hồi grant `report:executive` cấp sai cho Admin bằng migration/backend; chỉ sửa menu sẽ không giải quyết quyền backend.
- Rà runtime bằng tài khoản đại diện của từng vai trò sau khi database vận hành áp migration tương ứng; source và OpenAPI không chứng minh dữ liệu grant thực tế đã đồng bộ.
