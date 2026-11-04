# Docker local: database phục hồi và nâng cấp

## Trạng thái thực thi 2026-11-04

- JWT-only rotation đã thực thi sau QA nguồn380/380, giữ nguyên SEED_ADMIN_PASSWORD/AES/NGROK/config khác. Backend exact image `sha256:bf93dcc2d7f9f77be85e2f83c817c91363a627038eaa049271e0550808522314` đã recreate; key fingerprint khớp private mới và khác runtime cũ. Counts sau startup13user/16roles/2branch/7dept/7title/2shift/12profile/Flyway81/haiOPEN đúng.13 login/me/profile qua direct8080 và proxy5173, token cũ còn hạn bị từ chối; không khôi phục oldJWT khi recovery.
- Proxy từng502 sau backend đổi IP; đã được root cấp đúng một lần nginx test/reload, giữ frontend container ID/StartedAt. Reload là đủ cho sự kiện này, không cần restart/recreate frontend hoặc sửa source/config proxy. Container DB/AI/MinIO cũng giữ nguyên.
- User chốt bàn giao dữ liệu local và giữ tunnel dừng. Ngrok STOPPED; event scheduler đã khôi phục originalON qua cleanup-only gate, kiểm all-schema event inventory0/FK1/13/16/12/haiOPEN11pending nguyên. IL-092/IL-093/IL-094 còn Open (quyền đọc đơn Admin/Unicode UI/public CORS403), không tự sửa auth/UI/CORS hoặc `.env` khi chưa có phạm vi mới; không ghi tất cả security/UI/public PASS.
- Rehearsal MySQL `attendance-reset-mysql-20261104` đã dừng riêng sau kiểm UUID7dec.../volume test, giữ container/volume/evidence/backups. Đây không phải dừng sourceDB3308 hoặc bốn service nguồn khác; không mở lại cổng clone13308 khi bàn giao.
- Source V81 đã migrate với QA giữ old80 history, dữ liệu/counters/FK/CHECK, chỉ append enum/new81 row. Fresh81 backup `f22a167...2724a`/4,645,210B được QA full79 exact restore kể cả row81 metadata trước source seed actual1/skip0/error0 (`source-reset-seed-v3.json` SHA828e6207...15dacd). Fresh80+oldimage và fresh81+imageV81/config bundles vẫn được giữ private/ignored cho recovery đúng version; mật khẩu/JWT không đưa vào Git.

## Context

Ở lần phục hồi ban đầu, workspace chưa có `.env`; Compose mặc định tạo database trống, chạy lại lịch sử migration và vướng V7 (IL-076). MySQL Windows và volume Docker cũ khi đó chỉ có schema legacy8 bảng, chưa có `flyway_schema_history`. Trạng thái vận hành hiện hành sau reset ở trên.

## Decision

- Theo lựa chọn của user chạy MySQL trên cổng riêng hoặc nâng cấp database cũ, dùng bản backup `.local-backups/attendance_sys_pre_v28_20261012.sql` làm nguồn phục hồi. Backup này đã có Flyway V27 và 1.227 tài khoản.
- Database đang phục vụ ứng dụng là `attendance_current`, trên volume `attendance-verify-mysql-20261103`, MySQL 8.0.46, host `127.0.0.1:3308`. Backend dùng `db:3306` trong mạng Compose.
- `docker-compose.override.yml` lưu cấu hình local này và được Compose nạp tự động. Volume được khai báo external để lệnh Compose down thông thường không quản lý việc xóa nó.
- Bản phục hồi đã áp 52 migration tới V80; V31 gỡ các bảng/cột multi-tenant. Không sửa V1–V30 hoặc các migration hiện có.

## Rules

- Khi reset demo, tên schema không đủ định danh đích: pin thêm `@@server_uuid`, container, mount volume, port và Flyway/schema. Wrapper dry-run mặc định, opt-in theo SHA kế hoạch và review snapshot cụ thể.
- MySQL rehearsal trên Docker Desktop máy này từng có HostConfig bind cổng nhưng NetworkSettings không publish được khi network `--internal` (IL-090). Workaround đã xác minh là bridge riêng non-internal, chỉ container test gắn vào, bind host loopback; phải kiểm TCP và authenticated JDBC SELECT thực, không suy từ container healthy hoặc HostConfig.
- Full mysqldump `--databases attendance_current` chứa CREATE DATABASE/USE. Restore thử chỉ trên MySQL server riêng khác UUID/container/volume; chọn `-D candidate` trên server nguồn không cô lập được dump này.
- Khi so dữ liệu restore, digest TIMESTAMP dùng giá trị epoch có encoding/precision cố định thay vì chuỗi hiển thị theo session: source máy này là SYSTEM/+07, clone ban đầu SYSTEM/UTC, từng làm 7 catalog raw digest khác dù 10/10 canonical epoch digest khớp. Không tự chuẩn hóa DATETIME như TIMESTAMP; DATETIME của `valid_from/valid_to` cần clock/session convention nhất quán với JVM khi kiểm hiệu lực grant.
- Root đã cho QA đặt `GLOBAL time_zone='+07:00'` riêng cho clone rehearsal để khớp JVM Asia/Saigon và source; SQL/JDBC connection mới đều được kiểm `NOW()-UTC_TIMESTAMP()` là 420 phút và 79 canonical row digest/schema/count không đổi. Cấu hình GLOBAL này không tồn tại qua MySQL restart: phải verify lại timezone trước seed/workflow và tái áp dụng clone-only theo gate nếu cần. Không đổi system clock, ngày nghiệp vụ hoặc timezone source trong phase này.
- AUTO_INCREMENT phục hồi phải đối chiếu chính CREATE TABLE trong dump và metadata mới đo sau restore; inventory cũ có thể có stats cache. Option vắng trên bảng rỗng và next value 1 cần được phân biệt với mất dữ liệu. Fresh recovery gate cần capture canonical schema/content/next-ID sau quiescence; checksum từng bảng không có trong backup cũ không được suy diễn thành đã chứng minh equality business rows.
- Fresh backup lấy sau khi dừng backend, ngrok và mọi writer, kiểm không còn connection/transaction ghi; giữ maintenance xuyên suốt reset/seed/verify. Xác minh restore đúng fresh backup trước DELETE nguồn; bản backup discovery cũ không thay fresh recovery authority.
- Sau reset account/role phải đổi JWT_SECRET local và recreate backend trước kiểm 13 login/old-token-negative. JWT mang claim quyền cũ không tự bị thu hồi chỉ bằng DELETE users; restart cũng xóa store idempotency/cache trong bộ nhớ. Không khôi phục secret JWT cũ khi recovery.
- Không xóa AI model, MinIO/upload blob hay gọi mail/bank khi reset SQL; dump SQL không backup được các blob. Bank config/key cũ phải không đi vào dataset mới.

- Kiểm tra datasource, volume và Flyway history trước khi nâng cấp; tên thư mục/project Compose khác có thể tạo volume mới thay vì dùng dữ liệu cũ.
- Cấu hình override này dành cho máy hiện tại. Máy khác phải chuẩn bị volume/database đúng hoặc dùng cấu hình local của máy đó; không giả định external volume đã tồn tại.
- `docker-compose.override.yml` được giữ cục bộ và loại khỏi Git để clone trên máy khác không tự tham chiếu external volume chỉ tồn tại ở máy này; không tự sao chép override khi đồng bộ source lên GitHub.
- Giữ bản backup SQL, volume gốc `attendance-system-mvp_mysql-data` và MySQL Windows nguyên trạng. Volume từng lỗi V7 `datt_hethongdiemdanh-verify_face_mysql-data` cũng được giữ để đối chiếu, không phải database đang phục vụ.
- Không chạy đồng thời hai MySQL trên cùng volume. Container kiểm chứng đã được dừng và xóa trước khi kết thúc task.
- Giữ cấu hình Hibernate `update` vốn có của dự án. Chế độ `validate` phát hiện lệch VARCHAR/ENUM ở `leave_requests.status` ngay sau Flyway V80; cần xử lý riêng IL-077 trước khi đổi convention sang validate.
- Rehearsal tháng 10 trên full dump V80 phát hiện `payroll_revisions.state` ENUM thiếu HR_CONFIRMED (IL-091); V46 chỉ thêm cột/permission HR confirmation. User đã duyệt V81 forward riêng: append cuối, giữ old6/attrs/no-default, no-op đúng shape và reject drift. Clone migration/no-op +workflow đã qua QA; nguồn chỉ được migrate theo fresh recovery gate. Không sửa V1–V80, không ALTER trong DELETE transaction hoặc SQL fake state.
- Event scheduler của source trước maintenance là ON nhưng không có event ở mọi schema. Guard maintenance yêu cầu OFF nên phải có explicit toggle grant/record ON→OFF; giữ OFF khi lỗi/recovery, chỉ khôi phục recorded ON sau runtime/data acceptance và root grant. Không suy OFF của clone thành source cũng OFF.

## Vận hành

```powershell
docker compose ps
```

- Sau bàn giao này không tự chạy lệnh build/recreate toàn stack; giữ immutable backend image đã kiểm và tunnel dừng. Thay đổi runtime sau đó cần phạm vi được duyệt tương ứng.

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
