# Presentation Contract: Bảng Quản trị & Phân trang Dữ liệu Lớn
(Admin Tables & Large Dataset Pagination Presentation Contract)

## 1. Audience và Purpose
- **Đối tượng sử dụng (Audience):**
  - Quản trị viên Doanh nghiệp (`ROLE_ADMIN`), Kế toán trưởng / Người lập bảng lương (`ROLE_PAYROLL_MAKER`), Người duyệt bảng lương (`ROLE_PAYROLL_CHECKER`), Trưởng phòng ban (`ROLE_MANAGER`).
- **Mục đích:**
  - Cung cấp giao diện trực quan, tải dữ liệu siêu nhanh (<50ms), điều hướng mượt mà cho các tập dữ liệu lớn (>1.000 nhân viên) mà không gây treo/lag trình duyệt.
- **Phạm vi màn hình áp dụng:**
  1. Quản lý Nhân sự (`/admin/users`)
  2. Bảng lương Doanh nghiệp (`/admin/payroll`)
  3. Lịch phân ca (`/admin/schedules`)
  4. Phê duyệt đơn từ (`/admin/leaves`)
  5. Nhật ký kiểm toán (`/admin/audit-logs`)

---

## 2. Field Map (Ánh xạ Dữ liệu sang Giao diện Chuẩn)

| Trường dữ liệu (Field) | Quyền hạn (Audience/Permission) | Hiển thị? | Nhãn Tiếng Việt (Label) | Quy tắc chuyển đổi (Transformation) | Xử lý khi Trống / Unknown | Bằng chứng kiểm thử (Evidence) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `employeeCode` | Admin, Manager, Payroll | Có | Mã nhân viên | Chữ in hoa (VD: `NV26001`) | `—` | `AdminControllerPaginationTest` |
| `fullName` | Admin, Manager, Payroll | Có | Họ và tên | Chữ hoa đầu từ, in đậm nhẹ | `Chưa cập nhật` | `AdminControllerPaginationTest` |
| `email` | Admin, Manager, Payroll | Có | Email công vụ | Email chữ thường | `—` | `AdminControllerPaginationTest` |
| `role` | Admin, Manager | Có | Vai trò tài khoản | Qua `getRoleLabel(role)` $\rightarrow$ "Nhân viên", "Quản lý"... | `Chưa xác định` (không fallback về ROLE_*) | `displayLabels.js` & vite build verification |
| `status` | Admin | Có | Trạng thái | Qua `getUserStatusLabel(status)` $\rightarrow$ Tag màu kèm chữ tiếng Việt | `Chưa xác định` | `displayLabels.js` & vite build verification |
| `department` | Admin, Manager, Payroll | Có | Phòng ban | Tên phòng ban (`departmentEntity.name`) | `Chưa phân phòng` | `displayLabels.js` & vite build verification |
| `branch` | Admin, Manager, Payroll | Có | Chi nhánh | Tên chi nhánh (`branch.name`) | `Chưa phân chi nhánh` | `displayLabels.js` & vite build verification |
| `finalSalary` | Admin, Payroll | Có | Thực lĩnh | Định dạng tiền tệ VNĐ: `value.toLocaleString('vi-VN') + ' đ'` | `0 đ` | `Payroll.jsx` |
| `advanceAmount` | Admin, Payroll | Có | Đã tạm ứng | Định dạng tiền tệ VNĐ | `0 đ` | `Payroll.jsx` |
| `disbursementStatus` | Admin, Payroll | Có | Trạng thái lệnh chi | Qua `getDisbursementStatusLabel(status)` $\rightarrow$ "Đã ký số", "Thành công"... | `Chưa xác định` | `displayLabels.js` & vite build verification |

> **Nguyên tắc bất biến:** Không bao giờ render mã kỹ thuật (`ROLE_ADMIN`, `ACTIVE`, `SIGNED`...) ra màn hình. Mọi enum bắt buộc đi qua bộ mapping `displayLabels.js` để có duy nhất một nhãn Tiếng Việt thân thiện.

---

## 3. State & Action Map

| Trạng thái (State) | Ý nghĩa nghiệp vụ | Nhãn hiển thị | Hành động cho phép | Ràng buộc Backend (Backend Guard) | Kiểm tra UI (UI Check) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `DRAFT` (Bảng lương) | Kỳ lương đang nháp, cho phép tính lại | Dự thảo | Tính lương, Xuất Excel, Tạm ứng | `@PreAuthorize("hasAuthority('payroll:calculate')")` | Nút "Tính lương" hiển thị |
| `LOCKED` (Bảng lương) | Kỳ lương đã chốt, dữ liệu đóng băng | Đã khóa sổ | Ký số Lệnh chi, Xuất Excel, Xem phiếu | `@PreAuthorize("hasAuthority('payroll:lock')")` | Nút "Ký số Lệnh chi" kích hoạt |
| `SIGNED` (Lệnh chi) | Lệnh chi ngân hàng đã ký số PKI | Đã ký số | Đối soát, Tải Public Key PEM, Verify chữ ký | `@PreAuthorize("hasAuthority('payroll:lock')")` | Huy hiệu xanh "Đã ký số" |
| `ACTIVE` (Nhân sự) | Tài khoản đang hoạt động bình thường | Hoạt động | Chỉnh sửa, Đổi ca, Khóa tài khoản | `@PreAuthorize("hasAuthority('user:update')")` | Badge màu xanh lá cây |
| `LOCKED` (Nhân sự) | Tài khoản bị tạm khóa | Tạm khóa | Mở khóa tài khoản | `@PreAuthorize("hasAuthority('user:update')")` | Badge màu đỏ |

---

## 4. Bảy Trạng thái Màn hình Bắt buộc (7 Screen States)

1. **Loading State:**
   - Hiển thị spinner Ant Design và thanh trạng thái Skeleton nhẹ nhàng. Nêu rõ hành động: *"Đang tải danh sách nhân sự..."* hoặc *"Đang tính toán bảng lương kỳ..."*. Khóa các nút thao tác để tránh gửi trùng lặp (duplicate submission).
2. **Empty State:**
   - **Trường hợp Chưa có dữ liệu:** *"Chưa có nhân sự nào trong hệ thống. Nhấn '+ Thêm nhân viên' để bắt đầu."*
   - **Trường hợp Bộ lọc rỗng:** *"Không tìm thấy nhân viên nào khớp với từ khóa tìm kiếm hoặc phòng ban đã chọn. Vui lòng xóa bộ lọc để xem lại danh sách."*
   - **Trường hợp Không đủ quyền:** *"Bạn không có quyền truy cập dữ liệu của phòng ban này."*
3. **Error State:**
   - Thông báo rõ ràng: *"Không thể tải danh sách nhân sự do máy chủ bận (Mã lỗi: SRV-503). Vui lòng nhấn nút 'Thử lại'."* kèm nút icon `RefreshCw`.
4. **Partial / Stale State:**
   - Với phân hệ Giám sát Telemetry hoặc Dữ liệu realtime: Nếu có cảnh báo trễ đo đạc, thông báo rõ thời điểm cập nhật gần nhất: *"Dữ liệu cập nhật lúc: 11:25:40. Đang kết nối lại trạm đo..."*.
5. **Permission Denied State:**
   - Hiển thị thông báo lịch sự: *"Bạn không có quyền quản lý phân hệ này."* Tuyệt đối không hiển thị tên dữ liệu nội bộ của doanh nghiệp khác.
6. **Success State:**
   - Chỉ hiển thị thông báo xanh khi Server đã xác nhận thành công qua HTTP 200/201: *"Đã lưu thay đổi nhân sự thành công!"*, *"Ký số lệnh chi lương thành công!"*.
7. **Destructive State:**
   - Với thao tác xóa nhân sự, khóa doanh nghiệp: Bắt buộc dùng `Modal.confirm` hoặc `Popconfirm` nêu rõ:
     - Đối tượng bị tác động: *"Bạn có chắc chắn muốn xóa nhân viên Nguyễn Văn A (Mã: NV26001)?"*
     - Hậu quả: *"Toàn bộ dữ liệu điểm danh, hợp đồng và lịch làm việc của nhân viên này sẽ bị xóa khỏi hệ thống."*
     - Nút xác nhận màu đỏ cảnh báo.

---

## 5. Phân trang & Điều hướng (Pagination Navigation)
- Kích thước trang mặc định: **10** (Nhân sự), **15** (Bảng lương, Phân ca, Audit Logs).
- Tùy chọn cỡ trang: `[10, 15, 20, 50, 100]`.
- Chân trang hiển thị thông số tổng thể:
  `Hiển thị ${(page - 1) * size + 1} - ${Math.min(page * size, total)} trên tổng số ${total} bản ghi`.
- Nút chuyển trang mượt mà, lưu vết trang hiện tại khi chuyển tab.

---

## 6. Review & Verification
- **Tác giả thiết kế:** Antigravity Product UX Team.
- **Người thẩm định độc lập:** `harness_reviewer`.
- **Trạng thái:** `ready_for_review`.
