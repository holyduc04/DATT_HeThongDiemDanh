# Đồng bộ repository lên GitHub

## Context

Repo remote: `https://github.com/holyduc04/DATT_HeThongDiemDanh.git`, nhánh làm việc `verify_face`. Bản workspace này ban đầu thiếu `.git`; lịch sử được nối lại từ remote thay vì tạo một initial commit độc lập. User đã yêu cầu commit và push trực tiếp nhánh trên trong task hiện tại.

## Quy tắc

- Giữ lịch sử remote; fetch/đối chiếu trước khi push, không force push để xử lý khác biệt chưa rõ.
- Backup SQL/archive, môi trường `.venv`, JAR giải nén, log/cache và công cụ tải cục bộ không là source. Giữ trên máy và bỏ theo dõi bằng `git rm --cached` nếu đã có trong index.
- `.env`, cấu hình Docker override dành riêng cho external volume và raw evidence chứa dữ liệu nhân viên không được đưa lên GitHub. Báo cáo tổng hợp và driver tái hiện được phép version control sau kiểm tra credential.
- `ai-face-service/models/` chứa model dùng bởi Docker; không đồng nhất model phục vụ ứng dụng với môi trường dependency. SQL migration cũng khác database dump.
- Trước commit kiểm tra ignored file còn tracked, file stage, blob lớn và secret/JWT. Sau push so SHA nhánh remote với commit local để xác nhận.
- Bỏ theo dõi trong một commit không xóa dữ liệu khỏi lịch sử. Làm sạch lịch sử cũ cần phạm vi riêng vì ảnh hưởng các clone và người cộng tác.
- Script kiểm thử dùng `ATTENDANCE_AUDIT_PASSWORD` từ process environment, không tự đọc `.env`. Cần export biến trong shell trước khi chạy; không ghi giá trị vào lệnh được đưa lên tài liệu hoặc kết quả kiểm thử.
- Compose chỉ đọc `SEED_ADMIN_PASSWORD` đã cấu hình, không có mật khẩu đăng nhập mặc định trong source. Xóa giá trị khỏi source không thu hồi credential đã công bố trước đây.

## Impact

Clone mới dùng requirements/pom/Dockerfile để build lại dependency. Override local và bản sao database cần chuẩn bị riêng; không giả định volume trên máy khác tồn tại. Bằng chứng kiểm thử thô được giữ tại máy chạy audit, báo cáo Git chỉ chia sẻ nhận xét và kết quả tổng hợp.
