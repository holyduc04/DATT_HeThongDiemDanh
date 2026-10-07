# Quyết Định Kỹ Thuật: Cơ Chế Idempotency Key Chống Spam & Trùng Lặp Tạo Lịch

## 1. Bối cảnh (Context)
Khi hệ thống có lưu lượng lớn hoặc người dùng click đúp (double-click), mạng chập chờn gây timeout và retry, các tác vụ tạo lịch (`POST /api/v1/schedules`) và nộp đơn đăng ký đổi ca (`POST /api/v1/shift-requests/submit`) dễ xảy ra:
- Tạo nhiều bản ghi trùng lặp trong cùng một ngày cho một nhân viên.
- Tranh chấp khóa (Race condition / Thread contention) làm quá tải database.
- Bị spam liên tục làm cạn kiệt tài nguyên máy chủ.

## 2. Quyết định (Decision)
Triển khai cơ chế **Idempotency Key (Khóa bất biến & chống trùng lặp)** hai lớp tại Core Backend và Frontend:

### Phía Core Backend:
1. **Dịch vụ `IdempotencyService`**:
   - Sử dụng bộ nhớ đệm `ConcurrentHashMap` luồng an toàn (Thread-safe) với nguyên tử `compute(...)`.
   - Mỗi khóa có trạng thái vòng đời:
     + `IN_PROGRESS`: Đang trong tiến trình xử lý request. Nếu request trùng khóa đến lúc này -> Trả về `409 Conflict` (`IDEMPOTENCY_KEY_IN_PROGRESS`).
     + `COMPLETED`: Đã xử lý thành công -> Lưu cache kết quả (`ApiResponse`). Nếu request trùng khóa đến tiếp theo -> Trả về ngay lập tức kết quả đã lưu mà **không thực thi lại logic DB**.
   - Thời hạn lưu trữ (TTL):
     + Request có header `X-Idempotency-Key`: TTL 15 phút.
     + Request không có header (fallback): Tự động tính SHA-256 Fingerprint payload với cửa sổ chống spam 5 giây.
   - Hỗ trợ giải phóng khóa (`release`) khi gặp ngoại lệ để client có thể sửa dữ liệu và gửi lại.
   - Quét dọn tự động định kỳ (`@Scheduled(fixedRate = 300000)`) giải phóng bộ nhớ.

2. **Endpoints bảo vệ**:
   - `POST /api/v1/schedules` (ScheduleController): Tạo / cập nhật lịch phân ca (đơn lẻ hoặc hàng loạt).
   - `POST /api/v1/shift-requests/submit` (ShiftChangeRequestController): Đăng ký / nộp đơn đổi ca.

### Phía Frontend:
1. `scheduleApi.saveSchedule(scheduleData, idempotencyKey)`: Truyền header `X-Idempotency-Key`.
2. `leaveApi.submitShiftChange(payload, idempotencyKey)`: Truyền header `X-Idempotency-Key`.
3. Sinh UUID duy nhất bằng `crypto.randomUUID()` cho mỗi phiên submit form (`ManageSchedules.jsx`, `EmployeeLeaves.jsx`).
4. Khóa nút bấm (disable button + loading spinner) ngay khi người dùng submit.

## 3. Lý do (Reason & Rationale)
- Đảm bảo tính nhất quán (Consistency) và toàn vẹn dữ liệu ca làm việc.
- Giảm tải 100% các câu lệnh INSERT/UPDATE dư thừa khi mạng lag hoặc người dùng click nhiều lần.
- Đáp ứng chuẩn thiết kế API doanh nghiệp (Stripe / PayPal Idempotency Pattern).
