# Docker local: database phục hồi và nâng cấp

## Context

Workspace trên máy này không có `.env`. Compose mặc định đã tạo database trống, chạy lại lịch sử migration và vướng V7 (IL-076). MySQL Windows và volume Docker cũ chỉ có schema legacy 8 bảng, chưa có `flyway_schema_history`.

## Decision

- Theo lựa chọn của user chạy MySQL trên cổng riêng hoặc nâng cấp database cũ, dùng bản backup `.local-backups/attendance_sys_pre_v28_20261012.sql` làm nguồn phục hồi. Backup này đã có Flyway V27 và 1.227 tài khoản.
- Database đang phục vụ ứng dụng là `attendance_current`, trên volume `attendance-verify-mysql-20261103`, MySQL 8.0.46, host `127.0.0.1:3308`. Backend dùng `db:3306` trong mạng Compose.
- `docker-compose.override.yml` lưu cấu hình local này và được Compose nạp tự động. Volume được khai báo external để lệnh Compose down thông thường không quản lý việc xóa nó.
- Bản phục hồi đã áp 52 migration tới V80; V31 gỡ các bảng/cột multi-tenant. Không sửa V1–V30 hoặc các migration hiện có.

## Rules

- Kiểm tra datasource, volume và Flyway history trước khi nâng cấp; tên thư mục/project Compose khác có thể tạo volume mới thay vì dùng dữ liệu cũ.
- Cấu hình override này dành cho máy hiện tại. Máy khác phải chuẩn bị volume/database đúng hoặc dùng cấu hình local của máy đó; không giả định external volume đã tồn tại.
- `docker-compose.override.yml` được giữ cục bộ và loại khỏi Git để clone trên máy khác không tự tham chiếu external volume chỉ tồn tại ở máy này; không tự sao chép override khi đồng bộ source lên GitHub.
- Giữ bản backup SQL, volume gốc `attendance-system-mvp_mysql-data` và MySQL Windows nguyên trạng. Volume từng lỗi V7 `datt_hethongdiemdanh-verify_face_mysql-data` cũng được giữ để đối chiếu, không phải database đang phục vụ.
- Không chạy đồng thời hai MySQL trên cùng volume. Container kiểm chứng đã được dừng và xóa trước khi kết thúc task.
- Giữ cấu hình Hibernate `update` vốn có của dự án. Chế độ `validate` phát hiện lệch VARCHAR/ENUM ở `leave_requests.status` ngay sau Flyway V80; cần xử lý riêng IL-077 trước khi đổi convention sang validate.

## Vận hành

```powershell
docker compose up -d --build
docker compose ps
```

- Frontend: `http://localhost:5173`.
- Backend: `http://localhost:8080`; kiểm tra khởi động qua `/v3/api-docs` và log `Started AttendanceApplication`, không chỉ dựa vào trạng thái container.
- MySQL: `127.0.0.1:3308`, database `attendance_current`; thông tin đăng nhập theo cấu hình Compose hiệu lực, không lưu secret trong tài liệu.
- Ngrok nằm trong profile `public-tunnel`; chỉ bật khi đã cấu hình `NGROK_AUTH_TOKEN`. Cảnh báo biến chưa đặt vẫn có thể xuất hiện lúc Compose nội suy cấu hình dù profile chưa bật.
- Domain trong `ngrok-config.yml` phải thuộc tài khoản của Authtoken. ERR_NGROK_320 là lỗi quyền sở hữu domain (IL-079), khác với lỗi định dạng token ERR_NGROK_105 (IL-078).
- Xác minh tunnel bằng log/trạng thái agent và upstream; HTTP 200 trên domain công khai có thể đến từ endpoint khác, không đủ chứng minh instance local đang được phục vụ.
- User đã chọn domain miễn phí của tài khoản Authtoken hiện tại. `ngrok-config.yml` không pin domain; URL được agent xác nhận là `https://tricky-unsorted-diaphragm.ngrok-free.dev`, chuyển tới `attendance-frontend:80`. Khi đổi tài khoản hoặc chạy lại, đọc URL từ agent thay vì giả định domain vẫn giữ nguyên.
- Khởi động/ngưng tunnel riêng bằng `docker compose --profile public-tunnel up -d ngrok` / `docker compose --profile public-tunnel stop ngrok`. Nếu đổi Authtoken trong `.env`, thêm `--force-recreate` khi up để nạp giá trị mới.
- Smoke check public đã đạt: HTML khớp localhost (HTTP 200), JavaScript HTTP 200, API khi chưa xác thực HTTP 403. Chưa nghiệm thu đăng nhập/camera/WebSocket trên URL công khai.

## Impact

Ứng dụng chạy trên bản sao của backup ngày 2026-10-12 đã được nâng cấp, không phải dữ liệu mới nhất của máy khác. Bản gốc không bị migrate. Smoke check xác nhận frontend/backend HTTP 200, proxy API trả 403 khi chưa xác thực, DB/AI/MinIO healthy và backend không restart; chưa thay thế nghiệm thu nghiệp vụ hoặc camera thật.
