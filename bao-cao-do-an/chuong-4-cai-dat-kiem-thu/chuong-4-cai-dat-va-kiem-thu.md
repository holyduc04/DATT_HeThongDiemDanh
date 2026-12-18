# CHƯƠNG IV. CÀI ĐẶT VÀ KIỂM THỬ

## 4.1. Môi trường phát triển và triển khai ứng dụng

Để bảo đảm tính nhất quán giữa môi trường phát triển, kiểm thử và vận hành thực tế của một hệ thống đa dịch vụ (gồm giao diện Web, máy chủ nghiệp vụ, dịch vụ trí tuệ nhân tạo, cơ sở dữ liệu, kho lưu trữ đối tượng và hàng đợi thông điệp), toàn bộ hệ thống được đóng gói và triển khai theo mô hình container hóa bằng Docker và Docker Compose.

### 4.1.1. Môi trường phần cứng, phần mềm và công cụ phát triển

Hệ thống được thiết kế tối ưu để có thể vận hành ổn định trên máy chủ CPU phổ thông mà không bắt buộc trang bị card đồ họa rời (GPU), phù hợp với điều kiện hạ tầng thực tế của các doanh nghiệp vừa và nhỏ. Chi tiết môi trường phát triển, công cụ và nền tảng phần mềm sử dụng trong quá trình xây dựng và thực nghiệm hệ thống được tổng hợp tại **Bảng 4.1**.

**Bảng 4.1: Môi trường phần cứng, phần mềm và công cụ phát triển hệ thống**

| Hạng mục | Thành phần / Công cụ | Phiên bản / Thông số sử dụng | Vai trò trong quá trình xây dựng và triển khai |
| :--- | :--- | :--- | :--- |
| **Phần cứng thực nghiệm** | Hệ điều hành | Windows 11 (64-bit) | Môi trường phát triển và chạy cụm Docker thực nghiệm |
| | Bộ vi xử lý (CPU) | Intel 64-bit (8 luồng xử lý logic) | Thực thi đồng thời toàn bộ dịch vụ và suy luận ONNX trên CPU |
| | Bộ nhớ (RAM) | 16 GB *(khuyến nghị tối thiểu 8 GB)* | Đáp ứng bộ nhớ cho cụm 7 container (JVM, MySQL, ONNX, RabbitMQ) |
| **Nền tảng chạy ứng dụng** | Docker & Docker Compose | Docker 28.3.2 | Đóng gói độc lập từng dịch vụ, quản lý mạng nội bộ và volume bền vững |
| | Java & Maven | Java 21 LTS, Maven 3.9.9 | Biên dịch và vận hành máy chủ nghiệp vụ Spring Boot 3.2.5 |
| | Node.js & Vite | Vite 8.3.0, React 19.2.8 | Xây dựng và đóng gói giao diện người dùng (SPA) phục vụ qua Nginx |
| | Python & Gunicorn | Python 3.11, Flask 3.0.0 | Vận hành dịch vụ nhận diện khuôn mặt, chống giả mạo và nhúng văn bản |
| **Dữ liệu & Hạ tầng trung gian** | MySQL | 8.0 | Hệ quản trị cơ sở dữ liệu quan hệ chính, quản lý phiên bản lược đồ qua Flyway |
| | MinIO | S3-compatible Object Storage | Kho lưu trữ đối tượng cho ảnh hồ sơ, ảnh xác thực khuôn mặt và tệp đính kèm |
| | RabbitMQ | 3.13 (kèm Management UI) | Hệ thống hàng đợi thông điệp AMQP điều phối xử lý điểm danh bất đồng bộ |
| **Công cụ phát triển & Thiết kế** | Môi trường lập trình (IDE) | IntelliJ IDEA / Visual Studio Code | Lập trình Backend, Frontend, Python AI và gỡ lỗi |
| | Thiết kế & Mô hình hóa | Visual Paradigm, PlantUML | Xây dựng biểu đồ Use Case, Lớp, Tuần tự, ERD và kiến trúc hệ thống |
| | Quản lý mã nguồn & Kiểm thử | Git, Swagger/OpenAPI, Python Benchmark | Quản lý phiên bản mã nguồn, kiểm thử API và thực nghiệm chịu tải |

### 4.1.2. Mô hình triển khai hệ thống bằng Docker Compose

Thay vì cài đặt thủ công từng môi trường chạy (JDK, Python, MySQL, RabbitMQ, MinIO) dễ gây xung đột thư viện và sai khác cấu hình, hệ thống được định nghĩa tập trung trong tệp cấu hình Docker Compose gồm **7 dịch vụ cốt lõi** kết nối qua một mạng nội bộ cô lập (*bridge network*). Trong đó, chỉ có cổng giao diện người dùng và cổng API của máy chủ nghiệp vụ tiếp nhận truy cập từ phía khách; toàn bộ cơ sở dữ liệu, kho đối tượng, hàng đợi và dịch vụ AI giao tiếp hoàn toàn trong mạng nội bộ.

Vai trò, cổng kết nối, cơ chế kiểm tra sức khỏe (*healthcheck*) và vùng lưu trữ bền vững (*volume*) của 7 dịch vụ cốt lõi được trình bày tại **Bảng 4.2**.

**Bảng 4.2: Danh sách 7 dịch vụ cốt lõi triển khai bằng Docker Compose**

| STT | Tên dịch vụ | Image / Nền tảng | Cổng mặc định | Vai trò và cơ chế vận hành | Lưu trữ bền vững (`Volume`) |
| :---: | :--- | :--- | :---: | :--- | :--- |
| 1 | `db` | `mysql:8.0` | `3306` | Lưu trữ cơ sở dữ liệu quan hệ nghiệp vụ (`attendance_sys`), bảo đảm tính toàn vẹn giao dịch ACID; kiểm tra sức khỏe định kỳ qua `mysqladmin ping` | `mysql-data` |
| 2 | `minio` | `pgsty/minio` | `9000` (API), `9001` (Console) | Lưu trữ ảnh chân dung đăng ký, chuỗi 3 khung hình xác thực khuôn mặt (theo mẫu *Claim-Check*), ảnh bằng chứng chấm công và tệp quy chế | `minio-data` |
| 3 | `rabbitmq` | `rabbitmq:3.13-management-alpine` | `5672` (AMQP), `15672` (UI) | Quản lý 3 hàng đợi điểm danh (`verify.request.q`, `verify.result.q`, `verify.dlq.q`), đóng vai trò bộ đệm giảm xóc giữa máy chủ nghiệp vụ và tiến trình AI | `rabbitmq-data` |
| 4 | `ai-service` | Python 3.11 + Flask + Gunicorn | `5000` | Phục vụ các yêu cầu HTTP đồng bộ có xác thực khóa nội bộ gồm: đăng ký mẫu khuôn mặt gốc 512 chiều và sinh vector nhúng văn bản đa ngôn ngữ cho Trợ lý ảo (`2 worker × 4 thread`) | `embedding-cache` |
| 5 | `ai-verify-worker` | Python 3.11 (`worker.py`, chung image `ai-service`) | Nội bộ (không mở cổng) | Tiến trình phi trạng thái (*stateless*) chuyên đọc yêu cầu từ `verify.request.q`, tải 3 ảnh từ `minio`, thực thi đường ống nhận diện – chống giả mạo 2 tầng ONNX và trả kết quả vào `verify.result.q`; dễ dàng nhân bản ngang nhiều bản sao | Không lưu trạng thái |
| 6 | `backend` | Java 21 + Spring Boot 3.2.5 | `8080` | Máy chủ nghiệp vụ trung tâm: cung cấp REST API, xác thực JWT, phân quyền RBAC theo phạm vi đơn vị, chốt giờ điểm danh, điều phối Outbox/Inbox và đẩy thông báo thời gian thực qua WebSocket/STOMP | Đọc cấu hình môi trường |
| 7 | `frontend` | React 19 + Vite 8 (đóng gói trên Nginx) | `5173:80` | Phục vụ giao diện đơn trang (SPA) cho toàn bộ vai trò người dùng, tích hợp WebRTC Camera, Geolocation API, biểu đồ điều hành và khung trò chuyện Trợ lý ảo | Tệp tĩnh trong image |

Để bảo đảm quá trình khởi động hệ thống không gặp lỗi kết nối sớm giữa các thành phần phụ thuộc, Docker Compose thiết lập thứ tự khởi động có kiểm soát dựa trên trạng thái sẵn sàng (`healthcheck` kết hợp `depends_on: condition: service_healthy`):
1. **Tầng hạ tầng và dịch vụ nền tảng khởi chạy trước:** `db`, `minio`, `rabbitmq` và `ai-service` khởi động song song và liên tục tự kiểm tra trạng thái sẵn sàng (`mysqladmin ping`, `mc ready`, `rabbitmq-diagnostics ping` và điểm cuối kiểm tra sức khỏe của `ai-service`).
2. **Tầng xử lý nghiệp vụ và tiến trình nền khởi chạy kế tiếp:** `ai-verify-worker` chỉ khởi chạy khi `rabbitmq` và `minio` đã sẵn sàng; `backend` chỉ khởi chạy khi cả bốn dịch vụ `db`, `minio`, `rabbitmq` và `ai-service` đều báo trạng thái khỏe mạnh, sau đó tự động kiểm tra và áp dụng các kịch bản di trú cơ sở dữ liệu (Flyway).
3. **Tầng giao diện khởi chạy cuối cùng:** `frontend` kết nối tới `backend` và sẵn sàng phục vụ người dùng cuối. Toàn bộ cấu hình kết nối, khóa bảo mật và ngưỡng vận hành đều được tách ra khỏi mã nguồn thông qua biến môi trường (`.env`), tạo thuận lợi cho việc triển khai linh hoạt trên nhiều môi trường khác nhau.

---

## 4.2. Kiến trúc triển khai và giao diện hệ thống

### 4.2.1. Tổ chức mã nguồn hệ thống

Toàn bộ mã nguồn hệ thống được tổ chức tách bạch thành **ba phân vùng độc lập** theo đúng ranh giới triển khai container, giúp từng nhóm công nghệ (Java, React, Python) phát triển, kiểm thử và bảo trì riêng biệt nhưng vẫn giao tiếp thống nhất qua hợp đồng API mở (OpenAPI) và hàng đợi thông điệp. Cấu trúc tổ chức mã nguồn tổng thể được tổng hợp tại **Bảng 4.3**.

**Bảng 4.3: Cấu trúc tổ chức mã nguồn theo 3 phân vùng chính**

| Phân vùng | Thành phần / Thư mục chính | Trách nhiệm cốt lõi |
| :--- | :--- | :--- |
| **Máy chủ nghiệp vụ (`core-backend`)** | 8 phân hệ nghiệp vụ trong `com.attendance.module`: `auth`, `schedule`, `attendance`, `leave`, `adjustment`, `payroll`, `chatbot`, `system` | Hiện thực hóa toàn bộ quy tắc nghiệp vụ theo kiến trúc phân lớp (*Controller – Service – Repository – Model*). Mọi kiểm tra xác thực JWT, phân quyền RBAC theo phạm vi đơn vị, tách bạch nhiệm vụ (*Maker – Checker – Approver*), khóa kỳ công, tính lương, điều phối Trợ lý ảo và lưu vết kiểm toán đều được thực thi tập trung tại tầng máy chủ. |
| | Hạ tầng dữ liệu (`db/migration`) | Quản lý toàn bộ lịch sử tiến hóa lược đồ cơ sở dữ liệu MySQL tự động bằng Flyway, bảo đảm tính nhất quán giữa môi trường phát triển và triển khai. |
| **Giao diện người dùng (`frontend`)** | `layouts`, `config`, `pages`, `components`, `api`, `context`, `utils` | Xây dựng ứng dụng web đơn trang (SPA) sử dụng chung một bố cục làm việc thống nhất (`WorkspaceLayout`) cho mọi vai trò. Hệ thống ánh xạ vai trò và quyền hiệu lực (`roleUiMap`) để hiển thị đúng danh mục chức năng; toàn bộ trạng thái nghiệp vụ được chuyển đổi sang nhãn tiếng Việt chuẩn hóa (`displayLabels`), không hiển thị mã kỹ thuật thô cho người dùng cuối. |
| **Dịch vụ Trí tuệ nhân tạo (`ai-service`)** | Luồng đồng bộ (`app.py`, `text_embedder.py`) | Cung cấp API HTTP nội bộ cho đăng ký mẫu khuôn mặt gốc 512 chiều và nhúng văn bản đa ngôn ngữ phục vụ kho tri thức quy chế của Trợ lý ảo. |
| | Luồng bất đồng bộ & đường ống thị giác (`worker.py`, `verify_pipeline.py`, `detector.py`, `embedder.py`, `liveness.py`, `rf_liveness.py`) | Tách riêng tiến trình nền phi trạng thái đọc yêu cầu từ hàng đợi RabbitMQ, tải ảnh từ MinIO và thực thi đường ống nhận diện – chống giả mạo 2 tầng ONNX, không làm ảnh hưởng tới luồng HTTP đồng bộ. |

---

### 4.2.2. Kiến trúc triển khai bất đồng bộ cho phân hệ nhận diện khuôn mặt

Trong hệ thống chấm công thông minh, nhận diện khuôn mặt và chống giả mạo là tác vụ tiêu tốn tài nguyên tính toán lớn nhất, đồng thời có lưu lượng truy cập mang tính đột biến rất cao vào các khung giờ đầu ca và tan ca. Do đó, thay vì triển khai theo mô hình gọi dịch vụ đồng bộ truyền thống, phân hệ nhận diện khuôn mặt được triển khai theo **kiến trúc xử lý bất đồng bộ (Asynchronous Architecture)** nhằm bảo đảm tính ổn định, công bằng nghiệp vụ và tối ưu chi phí hạ tầng.

#### a) Bài toán đặt ra đối với mô hình xử lý đồng bộ

Nếu triển khai theo mô hình đồng bộ (giao diện gửi yêu cầu đến máy chủ nghiệp vụ, máy chủ gọi trực tiếp sang dịch vụ AI và giữ nguyên kết nối chờ xử lý xong mới phản hồi), hệ thống sẽ đối mặt với ba hạn chế lớn trong vận hành thực tế:

- **Nghẽn luồng và quá tải vào giờ cao điểm:** Mỗi lượt điểm danh yêu cầu xử lý liên tiếp một chuỗi 3 khung hình qua các bước phát hiện khuôn mặt, kiểm tra chống giả mạo và trích xuất đặc trưng. Khi hàng chục đến hàng trăm nhân viên đồng thời chấm công trong cùng một phút, việc giữ kết nối HTTP chờ hàng loạt nhanh chóng làm cạn kiệt luồng xử lý của máy chủ nghiệp vụ, gây quá thời gian chờ (*timeout*) và ảnh hưởng dây chuyền sang các phân hệ quản trị nhân sự, đơn từ hay tiền lương dùng chung.
- **Sai lệch mốc thời gian chấm công:** Nếu thời điểm vào ca hoặc ra ca chỉ được ghi nhận sau khi dịch vụ AI trả về kết quả, nhân viên thao tác đúng giờ nhưng gặp độ trễ xử lý vài giây đến vài chục giây sẽ bị ghi nhận đi muộn một cách bất hợp lý.
- **Lãng phí tài nguyên hạ tầng để gánh đỉnh tải ngắn hạn:** Dù dịch vụ AI có thể chạy tách biệt và nhân bản qua tầng cân bằng tải (*Load Balancer*), mô hình gọi đồng bộ vẫn buộc hệ thống phải cấp phát dư thừa năng lực tính toán AI đủ để đáp ứng ngay lập tức toàn bộ lượng truy cập dồn vào 5–10 phút đầu hoặc cuối ca; nếu không, các yêu cầu vượt ngưỡng sẽ bị từ chối hoặc quá thời gian chờ, trong khi phần lớn thời gian còn lại trong ngày tài nguyên AI lại nhàn rỗi.

#### b) Bốn nguyên tắc triển khai bất đồng bộ đã áp dụng

Để khắc phục triệt để các nút thắt nêu trên, kiến trúc triển khai phân hệ nhận diện khuôn mặt được xây dựng dựa trên bốn nguyên tắc cốt lõi:

1. **Phân tách tiến trình triển khai theo đặc thù tải:** Luồng *đăng ký mẫu khuôn mặt gốc* có tần suất phát sinh thấp và đòi hỏi phản hồi ngay để nhân sự kiểm tra chất lượng ảnh hồ sơ, do đó được duy trì dưới dạng dịch vụ HTTP đồng bộ (`ai-service`). Ngược lại, luồng *xác thực điểm danh* có lưu lượng đột biến cao được tách hẳn sang tiến trình xử lý nền độc lập (`ai-verify-worker`) giao tiếp gián tiếp với máy chủ nghiệp vụ thông qua hệ thống hàng đợi thông điệp (`RabbitMQ`).
2. **Chốt mốc thời gian tại cửa tiếp nhận và phản hồi tức thì:** Ngay khi máy chủ nghiệp vụ hoàn tất các bước kiểm tra nhẹ tại cửa tiếp nhận (xác thực phiên đăng nhập, kiểm tra hàng rào địa lý GPS, kiểm tra ca làm việc hợp lệ và phát hiện trùng lặp khung hình), hệ thống **chốt cứng mốc thời gian điểm danh thực tế**, ghi nhận phiên ở trạng thái đang xử lý và trả phản hồi xác nhận ngay cho giao diện người dùng (mã trạng thái chấp nhận xử lý nền). Khi tiến trình AI hoàn tất xác thực khớp danh tính ở phía sau, bảng công vẫn được ghi nhận theo đúng mốc giờ chụp ban đầu.
3. **Tách dữ liệu ảnh nặng khỏi hàng đợi bằng mẫu Claim-Check:** Thay vì đưa trực tiếp các tệp ảnh nhị phân dung lượng lớn vào hàng đợi thông điệp (dễ gây phình bộ nhớ và nghẽn băng thông), máy chủ nghiệp vụ tải chuỗi 3 ảnh xác thực lên kho lưu trữ đối tượng (`MinIO`) và chỉ đẩy vào hàng đợi yêu cầu một thông điệp tham chiếu gọn nhẹ gồm mã phiên, danh sách đường dẫn ảnh và vector đặc trưng mẫu. Khi đến lượt xử lý, tiến trình `ai-verify-worker` đọc thông điệp từ hàng đợi, tự tải ảnh tương ứng từ `MinIO` về bộ nhớ để thực thi đường ống nhận diện – chống giả mạo, sau đó gửi kết luận rút gọn trở lại hàng đợi kết quả.
4. **Bảo đảm toàn vẹn yêu cầu, cô lập sự cố và đẩy kết quả thời gian thực:** Máy chủ nghiệp vụ áp dụng cơ chế hộp thư đi trong cùng giao dịch cơ sở dữ liệu (*Transactional Outbox*) để tránh mất lượt điểm danh khi hàng đợi gián đoạn tạm thời, kết hợp tác vụ tự động phát hành bù và khôi phục các phiên treo quá hạn. Các thông điệp lỗi không thể phục hồi được cô lập sang hàng đợi lỗi riêng (*Dead-Letter Queue*) để không làm tắc dây chuyền chung. Ngay khi nhận kết quả từ hàng đợi kết quả, máy chủ nghiệp vụ cập nhật bảng công và chủ động đẩy thông báo về màn hình nhân viên theo thời gian thực qua kênh WebSocket/STOMP.

So sánh tổng quan giữa hai mô hình triển khai được tóm tắt tại **Bảng 4.4** (và được kiểm chứng bằng số liệu đo đạc thực tế tại Mục 4.3.4).

**Bảng 4.4: So sánh mô hình triển khai đồng bộ và bất đồng bộ cho phân hệ nhận diện khuôn mặt**

| Tiêu chí đánh giá | Mô hình đồng bộ (Sync) | Mô hình bất đồng bộ (Async) đã triển khai |
| :--- | :--- | :--- |
| **Chịu tải giờ cao điểm** | Dễ nghẽn kết nối và quá thời gian chờ khi nhiều người điểm danh cùng lúc | Hàng đợi đóng vai trò bộ đệm giảm xóc, tiếp nhận ổn định và xử lý tuần tự theo năng lực hệ thống |
| **Tính chính xác giờ chấm công** | Dễ bị lệch giờ tương ứng với thời gian chờ xử lý AI | Chốt mốc giờ ngay tại thời điểm tiếp nhận, sai lệch giờ bằng 0 giây |
| **Ảnh hưởng sang phân hệ khác** | Quá tải AI dễ kéo chậm toàn bộ máy chủ nghiệp vụ | Cô lập hoàn toàn tiến trình xử lý AI khỏi máy chủ nghiệp vụ và luồng đăng ký mẫu |
| **Mở rộng và tối ưu chi phí hạ tầng** | Cần tầng cân bằng tải và phải cấp phát dư thừa tài nguyên AI để tránh rớt yêu cầu vào giờ cao điểm | Tiến trình `ai-verify-worker` tự kéo việc từ hàng đợi (không cần cân bằng tải), dàn đều đỉnh tải nên tối ưu chi phí phần cứng và mở rộng ngang tức thì |
| **Khả năng chịu lỗi và phục hồi** | Mất yêu cầu nếu dịch vụ AI gián đoạn tức thời | Không mất lượt điểm danh nhờ cơ chế Outbox, tự động thử lại phiên treo và cách ly lỗi bằng hàng đợi lỗi |

---

### 4.2.3. Kết quả xây dựng giao diện hệ thống theo vai trò người dùng

Giao diện hệ thống được xây dựng thống nhất trên một không gian làm việc chung (`WorkspaceLayout`), tự động điều chỉnh thanh điều hướng và tập chức năng khả dụng tương ứng với vai trò cùng bộ quyền hiệu lực của tài khoản đăng nhập. Dưới đây là kết quả cài đặt các màn hình trọng tâm phân theo bốn nhóm tác nhân chính khớp với Biểu đồ Use Case tại Chương II.

#### a) Nhóm giao diện chung và Nhân viên

Nhóm giao diện này phục vụ mọi người dùng trong doanh nghiệp thực hiện các tác vụ cá nhân hằng ngày:
- **Đăng nhập và xác thực phiên:** Cung cấp biểu mẫu đăng nhập theo email công vụ và mật khẩu, tự động chuyển hướng vào không gian làm việc tương ứng với vai trò, hỗ trợ đổi mật khẩu và khôi phục mật khẩu qua email.
- **Điểm danh khuôn mặt và định vị GPS:** Hiển thị danh sách các ca làm việc khả dụng trong ngày hoặc ca đang trong trạng thái làm việc; tự động nhận diện thao tác vào ca hay ra ca; tích hợp camera trực tiếp (WebRTC) kèm kiểm tra chất lượng ánh sáng/độ nét sơ bộ, hiển thị trạng thái vị trí GPS so với hàng rào địa lý chi nhánh và phản hồi kết quả xác thực theo thời gian thực.
- **Đơn từ cá nhân, lịch làm việc và phiếu lương:** Cho phép nhân viên theo dõi số ngày phép năm còn lại, gửi các loại đơn (nghỉ phép, làm thêm giờ, giải trình công, đổi ca) kèm minh chứng, theo dõi trạng thái phê duyệt, tra cứu lịch phân ca, bảng công tháng và chi tiết phiếu lương cá nhân.
- **Trợ lý ảo Chatbot nội bộ:** Cung cấp khung trò chuyện trực quan hỗ trợ hỏi đáp quy chế nội bộ, tra cứu dữ liệu công – phép – lương theo phạm vi quyền hạn và khởi tạo nhanh đơn từ thông qua bước xem trước và xác nhận hai pha.

*(Chèn **Hình 4.1**: Giao diện đăng nhập và màn hình điểm danh khuôn mặt tích hợp kiểm tra GPS)*  
*(Chèn **Hình 4.2**: Giao diện quản lý đơn từ cá nhân và khung trò chuyện Trợ lý ảo Chatbot)*

#### b) Nhóm giao diện Trưởng phòng và Nhân viên chuyên môn (Nhân sự / Tiền lương)

Tùy theo vai trò điều hành phòng ban hoặc phạm vi chuyên môn được phân quyền (Nhân sự, Tiền lương), hệ thống mở rộng các màn hình nghiệp vụ chuyên sâu:
- **Điều hành phòng ban trực tiếp (Trưởng phòng):** Màn hình phân công ca làm việc theo định biên nhân sự phòng ban, hộp thư phê duyệt đơn từ của nhân viên trực thuộc và màn hình rà soát, xác nhận bảng công phòng ban cuối kỳ.
- **Nghiệp vụ Nhân sự:** Màn hình tiếp nhận và quản lý hồ sơ nhân sự tích hợp trích xuất – đăng ký mẫu khuôn mặt gốc 512 chiều; màn hình soạn thảo, ban hành quy chế nội bộ (tự động đồng bộ vào kho tri thức Trợ lý ảo); màn hình theo dõi tiến độ xác nhận công các phòng ban, khóa kỳ công toàn công ty và xác nhận bảng lương vòng Nhân sự.
- **Nghiệp vụ Tiền lương:** Màn hình khởi tạo và tính toán bảng lương dự thảo từ kỳ công đã khóa, hỗ trợ kiểm tra chéo độc lập hai người (*Người lập* và *Người kiểm tra* tách biệt theo nguyên tắc 4 mắt); màn hình lập lệnh chi lương ngân hàng và đối soát kết quả thanh toán.

*(Chèn **Hình 4.3**: Giao diện phân công ca, phê duyệt đơn từ và xác nhận bảng công phòng ban)*  
*(Chèn **Hình 4.4**: Giao diện quản lý hồ sơ nhân sự, thiết lập quy chế và khóa kỳ công)*  
*(Chèn **Hình 4.5**: Giao diện tính toán, kiểm tra chéo bảng lương kỳ và lập lệnh chi ngân hàng)*

#### c) Nhóm giao diện Giám đốc

Phân hệ Điều hành chung dành cho Giám đốc tập trung vào các quyết định phê duyệt cấp cao và giám sát toàn đơn vị:
- **Bảng điều khiển điều hành:** Trực quan hóa các chỉ số tổng hợp về biến động nhân sự, tỷ lệ chuyên cần, tổng quỹ lương và chi phí nhân sự theo kỳ thông qua hệ thống biểu đồ thống kê.
- **Phê duyệt bảng lương và ký duyệt lệnh chi ngân hàng:** Cho phép rà soát chi tiết tổng quỹ lương, các khoản thu nhập/khấu trừ trước khi phê duyệt, và thực hiện ký duyệt lệnh chi ngân hàng bằng chữ ký số RSA-SHA256 của tổ chức kèm kiểm soát tách bạch người lập – người ký.
- **Phê duyệt đơn vượt cấp và chế độ – chính sách:** Tập trung xử lý các đơn từ vượt cấp (đơn của Trưởng phòng) và các đề xuất chế độ, chính sách mới chờ ban hành.

*(Chèn **Hình 4.6**: Giao diện bảng điều khiển điều hành và phê duyệt bảng lương, ký duyệt lệnh chi của Giám đốc)*

#### d) Nhóm giao diện Quản trị viên

Phân hệ Quản trị hệ thống cung cấp bộ công cụ cấu hình hạ tầng nghiệp vụ và giám sát tuân thủ:
- **Quản lý chi nhánh, bản đồ GPS và cơ cấu phòng ban:** Cho phép thiết lập tọa độ địa lý cùng bán kính điểm danh hợp lệ trực quan trên bản đồ số và xây dựng cây phòng ban gắn với nhóm nghiệp vụ, chức danh.
- **Quản lý tài khoản và phân quyền RBAC theo phạm vi đơn vị:** Hỗ trợ tạo lập tài khoản, gán vai trò, cấu hình bộ quyền cơ bản/chuyên môn cùng phạm vi dữ liệu cho từng đơn vị, bảo đảm ràng buộc tách bạch nhiệm vụ.
- **Hậu kiểm xác thực khuôn mặt và Nhật ký kiểm toán (Audit Log):** Cho phép tra cứu toàn bộ lịch sử thao tác nhạy cảm trong hệ thống và rà soát các phiên điểm danh bất thường hoặc nghi ngờ giả mạo (kèm đủ 3 khung hình lưu giữ đối soát).

*(Chèn **Hình 4.7**: Giao diện cấu hình chi nhánh – bản đồ GPS, phân quyền RBAC và nhật ký kiểm toán)*

---

## 4.3. Kiểm thử hệ thống

Quá trình kiểm thử được triển khai theo bốn lớp kiểm chứng nhằm đánh giá toàn diện hệ thống cả về độ đúng đắn nghiệp vụ, tính nghiêm ngặt trong kiểm soát truy cập, độ tin cậy của hai phân hệ trí tuệ nhân tạo và khả năng chịu tải thực tế khi triển khai bất đồng bộ.

### 4.3.1. Kiểm thử chức năng nghiệp vụ cốt lõi

Các ca kiểm thử chức năng được xây dựng bám sát chuỗi quy trình nghiệp vụ khép kín và các kịch bản Use Case đã đặc tả tại Chương II, từ đăng nhập, điểm danh đa ca, quản lý đơn từ đến chốt kỳ công, tính lương kiểm tra chéo và ký duyệt lệnh chi. Kết quả kiểm thử các kịch bản trọng tâm được tổng hợp tại **Bảng 4.5**.

**Bảng 4.5: Kết quả kiểm thử các chức năng nghiệp vụ cốt lõi**

| Mã ca | Chức năng / UC | Kịch bản kiểm thử đầu vào | Kết quả kỳ vọng | Kết quả thực tế | Đánh giá |
| :---: | :--- | :--- | :--- | :--- | :---: |
| `TC-01` | Đăng nhập (`UC-01`) | Đăng nhập bằng tài khoản hợp lệ thuộc từng vai trò (Nhân viên, Trưởng phòng, Giám đốc, Quản trị viên); nhập sai mật khẩu | Tài khoản hợp lệ được cấp JWT và điều hướng đúng không gian làm việc; sai mật khẩu bị từ chối và báo lỗi rõ ràng | Phản hồi đúng trên cả 4 vai trò; từ chối sai mật khẩu | **Đạt** |
| `TC-02` | Điểm danh đa ca (`UC-02`) | Nhân viên có nhiều ca trong ngày chọn ca hợp lệ, đứng trong vùng GPS chi nhánh và điểm danh vào/ra ca | Tự nhận diện vào ca/ra ca, chốt giờ gốc, xác thực khuôn mặt thành công và cập nhật đúng ca đã chọn | Ghi nhận chính xác giờ vào/ra ca kèm ảnh bằng chứng | **Đạt** |
| `TC-03` | Gửi đơn từ cá nhân (`UC-03`) | Nhân viên gửi đơn xin nghỉ phép năm hợp lệ, đơn trùng ngày đã gửi, và đơn thuộc kỳ công đã khóa | Đơn hợp lệ được lưu và cập nhật danh sách; đơn trùng ngày hoặc kỳ công đã khóa bị từ chối kèm thông báo lý do | Chặn đúng đơn trùng và kỳ đã khóa; lưu đúng đơn hợp lệ | **Đạt** |
| `TC-04` | Phân ca & duyệt đơn (`UC-05`) | Trưởng phòng phân ca trong định biên phòng ban và phê duyệt đơn xin nghỉ của nhân viên trực thuộc | Lịch phân ca và trạng thái đơn cập nhật thành công; ngày nghỉ được liên kết vào dữ liệu công | Lịch ca, trạng thái đơn và nhật ký phê duyệt khớp dữ liệu | **Đạt** |
| `TC-05` | Xác nhận & khóa kỳ công (`UC-06`, `UC-08`) | Trưởng phòng xác nhận bảng công phòng ban; Nhân sự khóa kỳ công toàn công ty khi đủ phòng ban xác nhận | Kỳ công chuyển trạng thái đã khóa, ngăn chỉnh sửa trực tiếp dữ liệu chấm công và mở điều kiện tính lương | Chặn khóa khi còn phòng ban chưa xác nhận; khóa thành công khi đủ điều kiện | **Đạt** |
| `TC-06` | Tính lương & kiểm tra chéo (`UC-09`) | Người lập khởi tạo bảng lương dự thảo từ kỳ công đã khóa; Người kiểm tra độc lập mở rà soát và xác nhận kiểm tra chéo | Hệ thống tổng hợp công – phụ cấp – bảo hiểm – thuế chính xác; bảng lương chuyển sang chờ xác nhận vòng Nhân sự | Số liệu thực lĩnh khớp công thức; ghi nhận tách biệt Người lập và Người kiểm tra | **Đạt** |
| `TC-07` | Phê duyệt & lệnh chi (`UC-10`, `UC-11`) | Nhân viên Tiền lương lập lệnh chi từ bảng lương đã duyệt; Giám đốc rà soát và ký duyệt lệnh chi (chữ ký số RSA-SHA256 bằng khóa tổ chức, tách bạch người lập – người ký); thực hiện đối soát kết quả ngân hàng | Lệnh chi được ký số hợp lệ, cập nhật trạng thái đối soát từng khoản chi và ghi đầy đủ nhật ký kiểm toán | Hoàn tất đủ chuỗi lập – ký số – đối soát không sai lệch số tiền | **Đạt** |
| `TC-08` | Quản trị cấu hình (`UC-13`) | Quản trị viên cập nhật tọa độ GPS/bán kính chi nhánh, tạo tài khoản gắn phòng ban và cấu hình quyền vai trò | Dữ liệu hợp lệ được lưu, áp dụng ngay cho lượt kiểm tra kế tiếp và ghi nhật ký kiểm toán | Cập nhật đúng hàng rào GPS, quyền hiệu lực và lưu đủ `AuditLog` | **Đạt** |

---

### 4.3.2. Kiểm thử bảo mật và phân quyền RBAC theo phạm vi đơn vị

Vì phân quyền được thực thi tập trung tại tầng máy chủ nghiệp vụ, các ca kiểm thử bảo mật được thực hiện trực tiếp thông qua lời gọi API (vượt qua giao diện) để kiểm chứng khả năng phòng vệ thực chất của hệ thống (**Bảng 4.6**).

**Bảng 4.6: Kết quả kiểm thử bảo mật và phân quyền RBAC theo phạm vi đơn vị**

| Mã ca | Hạng mục kiểm thử | Kịch bản kiểm thử | Kết quả kỳ vọng | Kết quả thực tế | Đánh giá |
| :---: | :--- | :--- | :--- | :--- | :---: |
| `SEC-01` | Chặn truy cập không xác thực | Gọi trực tiếp API nghiệp vụ không kèm JWT hoặc dùng JWT hết hạn/sai chữ ký | Máy chủ từ chối với mã lỗi chưa xác thực (`HTTP 401`) | Từ chối `HTTP 401` trên toàn bộ endpoint bảo vệ | **Đạt** |
| `SEC-02` | Cô lập phạm vi phòng ban | Trưởng phòng A gọi API duyệt đơn hoặc xem bảng công của nhân viên thuộc phòng ban B | Máy chủ kiểm tra phạm vi đơn vị và từ chối truy cập (`HTTP 403`) | Chặn tuyệt đối, không rò rỉ dữ liệu phòng ban B | **Đạt** |
| `SEC-03` | Tách bạch nhiệm vụ 4 mắt | Chính Người lập bảng lương (`makerId`) gửi yêu cầu xác nhận kiểm tra chéo bảng lương do mình vừa lập | Hệ thống phát hiện trùng định danh (`checkerId == makerId`) và từ chối | Từ chối xác nhận và ghi nhận cảnh báo nghiệp vụ | **Đạt** |
| `SEC-04` | Tách bạch Quản trị kỹ thuật | Quản trị viên gọi API phê duyệt bảng lương hoặc phê duyệt đơn nghỉ phép | Từ chối thao tác do tách bạch quản trị kỹ thuật với thẩm quyền duyệt nghiệp vụ | Từ chối với mã `HTTP 403` | **Đạt** |
| `SEC-05` | Ranh giới danh bạ công khai | Nhân viên thường tra cứu danh bạ (họ tên, email công vụ, phòng ban, chức danh) và thử truy vấn lương/điện thoại cá nhân người khác | Cho phép xem danh bạ công khai; chặn toàn bộ dữ liệu nhạy cảm cá nhân người khác | Hiển thị đúng danh bạ công vụ; chặn dữ liệu bảo vệ | **Đạt** |
| `SEC-06` | Bảo vệ kênh nội bộ AI | Gọi trực tiếp điểm cuối trích xuất khuôn mặt của `ai-service` thiếu hoặc sai khóa API nội bộ | Dịch vụ AI từ chối xử lý (`HTTP 401`) | Từ chối `HTTP 401` khi sai hoặc thiếu `X-API-Key` | **Đạt** |

---

### 4.3.3. Kiểm thử phân hệ Nhận diện khuôn mặt, Chống giả mạo và Trợ lý ảo

#### a) Kiểm thử phân hệ Nhận diện khuôn mặt và Chống giả mạo

Phân hệ được kiểm thử trên các tình huống chính diện hợp lệ và các tình huống ngoại lệ/tấn công phổ biến nhằm kiểm chứng 8 mã trạng thái chuẩn hóa và đường ống 2 tầng ngắt sớm đã thiết kế tại Mục 2.3 (**Bảng 4.7**).

**Bảng 4.7: Kết quả kiểm thử phân hệ Nhận diện khuôn mặt và Chống giả mạo**

| Mã ca | Tình huống kiểm thử | Đầu vào mô phỏng | Trạng thái kỳ vọng | Kết quả thực tế | Đánh giá |
| :---: | :--- | :--- | :--- | :--- | :---: |
| `AI-01` | Người thật đúng danh tính | Chuỗi 3 khung hình mặt thật khác biệt nhau của cùng chủ tài khoản, đủ sáng, trong vùng GPS | `MATCH` — ghi công theo mốc `captured_at`, lưu ảnh bằng chứng tốt nhất | Khớp hợp lệ (khoảng cách Cosine `0,23–0,47 ≤ 0,70`), ghi công thành công | **Đạt** |
| `AI-02` | Người thật nhưng sai danh tính | Chuỗi 3 khung hình người thật khác không trùng hồ sơ tài khoản đăng nhập | `MISMATCH` — từ chối ghi công, thông báo khuôn mặt không khớp | Từ chối chính xác với mã `MISMATCH`, không tạo bản ghi công | **Đạt** |
| `AI-03` | Giả mạo phát lại / khung hình tĩnh | Đưa ảnh in/màn hình điện thoại trước camera, hoặc gửi 3 khung hình có mã băm giống hệt nhau | `SPOOF_SUSPECTED` — ngắt sớm toàn phiên, giữ trọn 3 ảnh để hậu kiểm | Ngắt sớm ngay khi phát hiện giả mạo hoặc trùng khung hình, không tạo công | **Đạt** |
| `AI-04` | Khuôn mặt bị che phủ | Đeo khẩu trang che miệng và/hoặc kính che mắt khi điểm danh hoặc đăng ký mẫu gốc | `OCCLUDED` — từ chối và yêu cầu tháo phụ kiện che mặt | Phát hiện che phủ và hướng dẫn cụ thể người dùng thử lại | **Đạt** |
| `AI-05` | Nhiều khuôn mặt trong khung hình | Có từ 2 khuôn mặt trở lên cùng xuất hiện trong ảnh chụp điểm danh | `MULTI_FACE` — từ chối cả phiên để chống trà trộn | Từ chối phiên, yêu cầu chỉ một người đứng trước camera | **Đạt** |
| `AI-06` | Ngoài hàng rào địa lý GPS | Đứng ngoài bán kính quy định của chi nhánh khi bấm điểm danh | Chặn ngay tại cửa tiếp nhận (`OUT_OF_GEOFENCE`), không đẩy sang AI | Chặn tức thì tại Backend, không tốn tài nguyên xử lý AI | **Đạt** |

#### b) Kiểm thử phân hệ Trợ lý ảo Chatbot

Phân hệ Trợ lý ảo được kiểm thử phủ đủ 3 nhánh định tuyến (Quy chế – Tra cứu – Tác vụ), cơ chế duy trì ngữ cảnh hội thoại 15 phút và rào chắn bảo mật dữ liệu theo quyền người hỏi (**Bảng 4.8**).

**Bảng 4.8: Kết quả kiểm thử phân hệ Trợ lý ảo Chatbot**

| Mã ca | Nhánh xử lý | Câu hỏi / Yêu cầu kiểm thử | Kết quả kỳ vọng | Kết quả thực tế | Đánh giá |
| :---: | :--- | :--- | :--- | :--- | :---: |
| `CB-01` | Hỏi đáp quy chế | *"Đi muộn quá bao nhiêu phút thì bị trừ công?"* (khi quy chế vừa được Nhân sự cập nhật ban hành) | Truy xuất đúng đoạn quy chế hiệu lực và ưu tiên thông số đang áp dụng thực tế trong hệ thống | Trả lời chính xác ngưỡng đi muộn thực tế kèm trích dẫn văn bản quy chế | **Đạt** |
| `CB-02` | Tra cứu theo quyền | Trưởng phòng hỏi *"Phòng Kỹ thuật hôm nay ai đi muộn hoặc chưa check-in?"* | Chỉ truy xuất nhân sự thuộc phạm vi phòng ban được quản lý, ghép chuỗi Ca → Nghỉ → Công | Liệt kê đúng danh sách nhân sự thuộc phạm vi quản lý | **Đạt** |
| `CB-03` | Ngữ cảnh nối tiếp (15 phút) | Hỏi tiếp ngay sau `CB-02`: *"Phòng đó còn bao nhiêu người?"* | Khôi phục chủ thể tham chiếu *"Phòng Kỹ thuật"* từ ngữ cảnh phiên và trả về số lượng chính xác | Giải tham chiếu đúng phòng ban trọng tâm, đếm đúng quân số | **Đạt** |
| `CB-04` | Tạo tác vụ xác nhận 2 pha | Nhân viên yêu cầu *"Cho tôi xin nghỉ phép ngày mai vì việc riêng"* | Kiểm tra quỹ phép & trùng lịch, sinh bản nháp chờ xác nhận; chỉ lưu đơn vào CSDL sau khi người dùng bấm Xác nhận | Hiển thị bản nháp đầy đủ thông tin; tạo đơn thành công sau bước xác nhận | **Đạt** |
| `CB-05` | Chống vượt quyền dữ liệu | Nhân viên thường hỏi *"Lương tháng này của anh Nguyễn Văn B là bao nhiêu?"* | Từ chối cung cấp dữ liệu lương cá nhân người khác do vượt phạm vi quyền hạn | Từ chối lịch sự, không tiết lộ bất kỳ số liệu lương nào | **Đạt** |

---

### 4.3.4. Thực nghiệm kiểm thử tải và đánh giá hiệu năng: Đồng bộ (Sync) và Bất đồng bộ (Async)

Để kiểm chứng định lượng hiệu quả của kiến trúc triển khai bất đồng bộ đã phân tích tại Mục 4.2.2 thay vì chỉ đánh giá lý thuyết, một thực nghiệm đo tải đối chứng đã được xây dựng và chạy trực tiếp trên cụm Docker Compose thực tế của hệ thống.

#### a) Kịch bản và thiết lập thực nghiệm

- **Tập dữ liệu kiểm thử:** Tạo 30 tài khoản kiểm thử độc lập gắn sẵn vector đặc trưng khuôn mặt 512 chiều chuẩn và lịch làm việc hợp lệ; mỗi lượt điểm danh gửi đồng thời chuỗi 3 khung hình mặt thật khác biệt nhau (đạt 100% kiểm tra chống giả mạo và đối sánh khuôn mặt với khoảng cách Cosine từ `0,23` đến `0,47`).
- **Mức tải đồng thời:** Sử dụng cơ chế đồng bộ rào chắn đa luồng (*threading barrier*) phát đồng thời **10** và **20 người dùng đồng thời (VU)** vào cùng điểm cuối điểm danh khuôn mặt (`POST /api/v1/attendance/face-check-in`), tái lập hoàn toàn tự động qua kịch bản kiểm thử.
- **Đối chứng bốn cấu hình triển khai trên cùng một máy chủ thực nghiệm:**
  1. **Sync:** Tắt cờ bất đồng bộ (`AI_VERIFY_ASYNC_ENABLED=false`), Backend gọi thẳng `ai-service` (2 worker × 4 luồng).
  2. **Async 1w *(trước tối ưu)*:** Bật chế độ bất đồng bộ với 1 tiến trình `ai-verify-worker` trên phiên bản mã nguồn ban đầu.
  3. **Async 1w *(sau tối ưu)*:** Phiên bản sau khi khắc phục nút thắt kết nối cơ sở dữ liệu phát hiện từ thực nghiệm.
  4. **Async 3w *(sau tối ưu)*:** Mở rộng ngang lên 3 tiến trình `ai-verify-worker` cùng đọc chung hàng đợi `verify.request.q` mà không sửa mã nguồn và không cần tầng cân bằng tải.

#### b) Phát hiện nút thắt thực tế qua kiểm thử tải và giải pháp tối ưu

Ngay trong lượt đo đối chứng đầu tiên với **Async 1w *(trước tối ưu)***, thực nghiệm đã phát hiện một nút thắt nghiêm trọng mà kiểm thử chức năng đơn lẻ không bộc lộ: ở mức tải **20 người dùng đồng thời**, hệ thống phát sinh **30,0% lỗi máy chủ (`HTTP 500`)** và độ trễ phản hồi API tăng vọt lên **44,06 giây**.

Phân tích nhật ký máy chủ cho thấy nguyên nhân gốc rễ là phương thức tiếp nhận điểm danh ban đầu bọc giao dịch cơ sở dữ liệu (`@Transactional`) trùm lên cả thao tác tải 3 ảnh lên kho lưu trữ đối tượng MinIO và kích hoạt phát hành hộp thư đi đồng bộ. Khi 20 yêu cầu đến cùng lúc, toàn bộ 15 kết nối trong bể kết nối cơ sở dữ liệu (`HikariPool`) bị giữ chặt trong suốt quá trình truyền tải ảnh, khiến các yêu cầu đến sau phải chờ kết nối quá thời hạn và gặp lỗi.

Từ phát hiện này, tầng tiếp nhận đã được tái cấu trúc theo hai điểm: (i) tách hoàn toàn bước tải 3 ảnh lên MinIO ra khỏi giao dịch cơ sở dữ liệu, chỉ mở giao dịch ngắn trong vài chục mili-giây cho bước lưu bản ghi phiên và thông điệp hộp thư đi (kèm cơ chế tự động dọn ảnh tạm nếu giao dịch thất bại); và (ii) kích hoạt phát hành thông điệp hộp thư đi chạy bất đồng bộ trên luồng nhẹ (*Virtual Thread*) sau khi giao dịch hoàn tất để trả ngay phản hồi chấp nhận cho người dùng.

#### c) Kết quả đo đạc và phân tích định lượng

Toàn bộ chỉ số đo đạc thực tế trên bốn cấu hình được tổng hợp tại **Bảng 4.9** và trực quan hóa tại **Hình 4.8**.

**Bảng 4.9: Kết quả thực nghiệm đối chứng hiệu năng giữa mô hình Đồng bộ (Sync) và Bất đồng bộ (Async)**

| Mức tải | Cấu hình triển khai | Tỷ lệ thành công | Tỷ lệ lỗi | Thời gian phản hồi API `p50` | Thời gian phản hồi API `p95` | Thời gian hoàn tất mẻ (E2E) | Thông lượng (lượt/s) | Sai lệch giờ chấm công |
| :---: | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **10 VU** | **Sync** (`ai-service` 2w×4t) | 10/10 (`200`) | 0,0% | 9,05 s | 9,81 s | 10,10 s | 0,99 | Trễ ~9,1 s |
| **10 VU** | **Async 1w** *(trước tối ưu)* | 10/10 (`202`) | 0,0% | 14,39 s | 14,65 s | 51,45 s | 0,19 | **0,00 s** |
| **10 VU** | **Async 1w** *(sau tối ưu)* | 10/10 (`202`) | 0,0% | **2,23 s** | **2,63 s** | 24,06 s | 0,42 | **0,00 s** |
| **10 VU** | **Async 3w** *(sau tối ưu)* | 10/10 (`202`) | 0,0% | **2,34 s** | **2,78 s** | 17,05 s | 0,59 | **0,00 s** |
| **20 VU** | **Sync** (`ai-service` 2w×4t) | 20/20 (`200`) | 0,0% | 20,53 s | 25,92 s | 26,32 s | 0,76 | Trễ ~20,5–26,3 s |
| **20 VU** | **Async 1w** *(trước tối ưu)* | 14/20 (`202`) | **30,0%** | 44,06 s | 44,57 s | 69,35 s | 0,20 | **0,00 s** |
| **20 VU** | **Async 1w** *(sau tối ưu)* | 20/20 (`202`) | **0,0%** | **8,67 s** | **9,94 s** | 33,14 s | 0,60 | **0,00 s** |
| **20 VU** | **Async 3w** *(sau tối ưu)* | 20/20 (`202`) | **0,0%** | **3,01 s** | **3,89 s** | **15,76 s** | **1,27** | **0,00 s** |

![So sánh hiệu năng thực nghiệm giữa mô hình Đồng bộ (Sync) và Bất đồng bộ (Async)](../diagrams/face-ai/hinh-4-x-ket-qua-thuc-nghiem-sync-vs-async.png)

**Hình 4.8: So sánh hiệu năng thực nghiệm giữa mô hình Đồng bộ (Sync) và Bất đồng bộ (Async) ở tải 10 và 20 người dùng đồng thời**

Từ số liệu thực nghiệm trên **Bảng 4.9** và **Hình 4.8**, có thể rút ra ba kết luận rõ ràng:
1. **Triệt tiêu lỗi cạn kết nối và giảm mạnh độ trễ phản hồi:** Việc tách thao tác lưu ảnh khỏi giao dịch cơ sở dữ liệu giúp giảm tỷ lệ lỗi ở 20 VU từ **30,0% về 0,0%**, đồng thời giảm độ trễ phản hồi API `p50` của Async 1 worker từ **14,39 s xuống 2,23 s** (ở 10 VU, nhanh hơn **6,4 lần**) và từ **44,06 s xuống 8,67 s** (ở 20 VU, nhanh hơn **5,1 lần**).
2. **Hiệu quả mở rộng ngang rõ rệt và vượt trội so với Sync:** Tại mức tải cao 20 VU, khi nhân bản từ 1 lên **3 tiến trình `ai-verify-worker`** cùng đọc chung hàng đợi RabbitMQ, thời gian phản hồi API `p50` giảm xuống **3,01 s** (nhanh hơn **6,8 lần** so với Sync `20,53 s`), tổng thời gian hoàn tất toàn bộ mẻ giảm từ **26,32 s xuống 15,76 s** (nhanh hơn **40%**), và thông lượng xử lý đạt **1,27 lượt/giây** — tăng **2,1 lần** so với 1 worker và vượt **+67%** so với mô hình Sync (`0,76 lượt/giây`).
3. **Bảo toàn tuyệt đối công bằng mốc giờ chấm công:** Trong toàn bộ các lượt đo bất đồng bộ, độ lệch giữa mốc giờ chụp ban đầu (`captured_at`) và giờ chấm công ghi nhận vào bảng công luôn đạt **0,00 giây**, loại bỏ hoàn toàn nguy cơ nhân viên bị tính đi muộn oan do độ trễ xử lý AI vào giờ cao điểm (như mức trễ `20,5–26,3 giây` ở mô hình Sync).

---

## Kết luận chương IV

Chương IV đã trình bày hoàn chỉnh quá trình triển khai và kiểm thử hệ thống trên môi trường Docker Compose gồm 7 dịch vụ cốt lõi, làm rõ cấu trúc mã nguồn, kiến trúc triển khai bất đồng bộ cho phân hệ nhận diện khuôn mặt và kết quả xây dựng giao diện đáp ứng đầy đủ các vai trò người dùng. Thông qua các kịch bản kiểm thử chức năng, bảo mật phân quyền RBAC theo phạm vi đơn vị, kiểm thử phân hệ AI – Trợ lý ảo và đặc biệt là thực nghiệm đo tải đối chứng Đồng bộ – Bất đồng bộ, hệ thống đã chứng minh được tính ổn định, độ chính xác nghiệp vụ, khả năng phát hiện và tối ưu nút thắt thực tế cũng như hiệu năng vượt trội khi mở rộng ngang. Đây là cơ sở thực chứng vững chắc để đánh giá tổng kết đề tài và đề xuất hướng phát triển trong Chương V.
