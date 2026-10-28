# Chi lương thành công một phần

## Context
Một lệnh chi có thể có người nhận đã được ngân hàng chuyển tiền thành công và người nhận thất bại. Thử lại cả lệnh sẽ gây nguy cơ chi trùng; bỏ qua khoản thất bại khiến bảng lương không thể hoàn tất.

## Decision
- Giữ một order cho một payroll revision. Khi retry, lưu snapshot lần chi cũ trước khi tạo lần chi mới.
- Chỉ dòng `FAILED` có nghĩa vụ `RESERVED` đi vào lần chi mới. Dòng `SUCCESS` giữ `PAID`, chứng từ ngân hàng và trạng thái lịch sử, đồng thời có `activeAttempt=false` để không vào payload ký/xuất mới.
- Tổng tiền và số người nhận trên order hiện hành chỉ phản ánh phần còn nợ. Tổng và chữ ký của lần cũ nằm trong lịch sử attempt.
- Chỉ chuyển revision sang `PAID` khi mọi nghĩa vụ của tất cả các lần chi đều `PAID`.
- Tại export, retry và nhận kết quả ngân hàng, xác minh cả hash và chữ ký RSA của payload lệnh; không chỉ so hash lưu trong database.

## Impact
Mọi UI đọc danh sách dòng chi cần phân biệt `activeAttempt` với trạng thái thanh toán. Khóa công khai ngân hàng thật và mã provider phải được cấu hình trong container; không dùng khóa doanh nghiệp hay dữ liệu giả để xác nhận đã trả.
