# CHƯƠNG III. CÔNG NGHỆ SỬ DỤNG TRONG HỆ THỐNG

Từ mô hình phân tích, thiết kế kiến trúc và cơ sở dữ liệu đã xây dựng ở Chương II, Chương III trình bày hệ thống các ngôn ngữ lập trình, hệ quản trị cơ sở dữ liệu cùng các công nghệ chuyên biệt cho hai phân hệ trí tuệ nhân tạo là nhận diện khuôn mặt và trợ lý ảo Chatbot. Mọi công nghệ được lựa chọn theo tiêu chí bảo đảm tính toàn vẹn giao dịch nghiệp vụ, khả năng tách tải bất đồng bộ vào giờ cao điểm chấm công, tối ưu chi phí vận hành trên hạ tầng CPU phổ thông và thuận tiện đóng gói triển khai đồng bộ.

---

## 3.1. Ngôn ngữ lập trình

Hệ thống áp dụng kiến trúc đa dịch vụ (*multi-service*), lựa chọn từng ngôn ngữ lập trình và hệ sinh thái phù hợp nhất với đặc thù xử lý của từng tầng nghiệp vụ.

### 3.1.1. Java (Java 21 LTS và nền tảng Spring Boot 3.2.5)

**Java 21** (phiên bản hỗ trợ dài hạn – LTS) kết hợp **Spring Boot 3.2.5** là ngôn ngữ và nền tảng phát triển máy chủ nghiệp vụ (*Core Backend*), xử lý toàn bộ 8 phân hệ nghiệp vụ gồm xác thực, phân ca, chấm công, nghỉ phép, điều chỉnh, tiền lương, trợ lý ảo và quản trị hệ thống.

- **Xử lý đồng thời hiệu năng cao:** Khai thác trực tiếp **Virtual Threads (Project Loom)** của Java 21 để phục vụ các tác vụ nhập/xuất mạng song song (như tải đồng thời 3 khung hình lên kho lưu trữ đối tượng hoặc gọi song song nhiều công cụ tra cứu dữ liệu của Trợ lý ảo) mà không gây nghẽn bể luồng hệ điều hành.
- **Bảo mật và phân quyền động:** Sử dụng **Spring Security** kết hợp xác thực phi trạng thái bằng **JSON Web Token** (thư viện `jjwt 0.11.5`), thực thi mô hình phân quyền theo vai trò (**RBAC**) kết hợp phạm vi đơn vị hoàn toàn phía máy chủ và kiểm tra cổng bắt buộc đổi mật khẩu mặc định ở lần đăng nhập đầu tiên.
- **Tích hợp nghiệp vụ và giao tiếp:** Sử dụng **Spring Data JPA / Hibernate** cho tầng truy cập dữ liệu kết hợp **Flyway Migration** quản lý phiên bản lược đồ; **Spring AMQP** kết nối hàng đợi bất đồng bộ; **Spring WebSocket STOMP** đẩy kết quả chấm công thời gian thực; **Spring Mail (SMTP)** gửi thông báo công vụ; **Apache POI (`5.2.3`)** và **Apache PDFBox (`3.0.2`)** xuất báo cáo bảng công – bảng lương Excel/PDF; cùng **Springdoc OpenAPI 3.0 (`2.5.0`)** tự động sinh đặc tả hợp đồng giao tiếp API chuẩn hóa.

### 3.1.2. JavaScript / TypeScript (React 19 và hệ sinh thái Frontend)

Ngôn ngữ **JavaScript (chuẩn ES Modules)** kết hợp bộ định kiểu **TypeScript** (`@types/react`, `@types/react-dom`) và công cụ kiểm tra tĩnh `oxlint` được sử dụng để phát triển tầng giao diện người dùng trên nền tảng **React 19 (`19.2.8`)** và **Vite 8 (`8.3.0`)**.

- **Thiết kế giao diện doanh nghiệp thống nhất:** Kết hợp **Ant Design (`6.6.4`)** cho các thành phần quản trị phức tạp (bảng dữ liệu phân trang phía máy chủ, biểu mẫu, hộp thoại, cây tổ chức) với **Tailwind CSS (`4.3.3`)** và bộ biểu tượng `lucide-react` cho bố cục đáp ứng đa màn hình trên khung làm việc thống nhất.
- **Tương tác dữ liệu, bản đồ và thời gian thực:** Tích hợp **React Router (`7.18.3`)** định tuyến theo phân quyền; **Axios (`1.20.0`)** và **Day.js (`1.11.23`)** giao tiếp API và chuẩn hóa múi giờ; **Chart.js (`4.5.1`)** hiển thị biểu đồ điều hành; **Leaflet (`1.9.4`)** vẽ trực quan vùng hàng rào địa lý (*Geofence*) trên bản đồ; cùng **`@stomp/stompjs 7.3.0`** và **`sockjs-client 1.6.1`** nhận thông báo kết quả xác thực khuôn mặt tức thì.
- **Khai thác Web API trình duyệt:** Sử dụng **WebRTC MediaDevices API** kết hợp **HTML5 Canvas** để thu luồng máy ảnh, chạy bộ lọc tiền kiểm chất lượng ảnh ngay tại trình duyệt (độ sáng, ngược sáng, độ sắc nét biên) và chụp chuỗi 3 khung hình độc lập; đồng thời dùng **HTML5 Geolocation API** thu thập tọa độ định vị địa lý phục vụ kiểm tra hợp lệ chi nhánh.

### 3.1.3. Python (Python 3.11 và nền tảng dịch vụ AI)

**Python 3.11** được sử dụng để xây dựng toàn bộ dịch vụ xử lý trí tuệ nhân tạo (nhận diện khuôn mặt, chống giả mạo và nhúng vector văn bản), tận dụng hệ sinh thái tính toán số và suy luận học máy phong phú như **NumPy (`1.26.2`)**, **Pillow (`10.1.0`)**, **ONNX Runtime** và **scikit-learn (`1.9.1`)**.

- **Hai chế độ vận hành tách biệt:** Dịch vụ API đồng bộ sử dụng **Flask (`3.0.0`)** chạy trên máy chủ **Gunicorn** (đa tiến trình kết hợp đa luồng `gthread` giúp giải phóng khóa GIL của Python) phục vụ trích xuất mẫu khuôn mặt gốc và vector văn bản; trong khi tiến trình worker bất đồng bộ sử dụng thư viện **Pika (`1.3.2`)** đọc liên tục các yêu cầu xác thực khuôn mặt từ hàng đợi thông điệp.
- **Đóng gói và triển khai đồng nhất:** Toàn bộ các dịch vụ viết bằng Java, JavaScript và Python được đóng gói thành các ảnh chứa độc lập bằng **Docker** (giao diện build qua Node 20 và phục vụ qua Nginx Alpine) và điều phối đồng bộ thông qua **Docker Compose** (gồm 7 dịch vụ cốt lõi `db`, `minio`, `rabbitmq`, `ai-service`, `ai-verify-worker`, `backend`, `frontend` cùng các dịch vụ phụ trợ mô phỏng đối soát ngân hàng và đường hầm HTTPS).

---

## 3.2. Cơ sở dữ liệu

Tầng lưu trữ của hệ thống kết hợp giữa cơ sở dữ liệu quan hệ truyền thống cho dữ liệu nghiệp vụ chuẩn hóa, kho lưu trữ đối tượng cho dữ liệu nhị phân và hàng đợi thông điệp cho xử lý bất đồng bộ.

### 3.2.1. Hệ quản trị cơ sở dữ liệu quan hệ MySQL 8.0

**MySQL 8.0** (với bộ lưu trữ mặc định **InnoDB**) là nguồn sự thật dữ liệu trung tâm cho toàn bộ 39 bảng chuẩn hóa trong hệ thống.

- **Bảo đảm giao dịch ACID:** Đáp ứng nghiêm ngặt tính nguyên tử, nhất quán, cô lập và bền vững cho các nghiệp vụ nhạy cảm về số liệu như khấu trừ quỹ phép năm, xác nhận và khóa phiên bản bảng công, chốt bảng lương, lập lệnh chi ngân hàng và mô hình *Hộp thư đi/đến giao dịch* (*Transactional Outbox/Inbox*) trong luồng xác thực khuôn mặt.
- **Hỗ trợ dữ liệu bán cấu trúc và quản trị phiên bản:** Khai thác kiểu dữ liệu `JSON` gốc của MySQL 8.0 để lưu trạng thái đồ thị ngữ cảnh hội thoại (`chat_conversations`) và tham số bản nháp tác vụ nền (`chatbot_action_jobs`); kết hợp hệ thống chỉ mục phức hợp phục vụ phân trang phía máy chủ và công cụ **Flyway** để kiểm soát mọi thay đổi lược đồ cơ sở dữ liệu theo từng phiên bản tuần tự.

### 3.2.2. Lưu trữ đối tượng MinIO và Hàng đợi thông điệp RabbitMQ 3.13

- **Kho lưu trữ đối tượng MinIO (chuẩn S3, tùy chọn Cloudinary):** Đảm nhận lưu trữ toàn bộ tệp phi cấu trúc tách biệt khỏi cơ sở dữ liệu quan hệ (tích hợp qua SDK `minio 8.5.10` phía Java và `minio 7.2.7` phía Python). Trong mẫu *Claim-Check* của phân hệ Nhận diện khuôn mặt, MinIO lưu trữ 3 khung hình tạm thời và ảnh bằng chứng tốt nhất, tránh truyền tải dữ liệu ảnh nặng qua hàng đợi; ngoài ra còn lưu ảnh đại diện nhân sự, minh chứng đơn từ và tệp quy chế gốc. Lớp trừu tượng lưu trữ của máy chủ cũng hỗ trợ chuyển đổi linh hoạt sang dịch vụ đám mây **Cloudinary (`1.36.0`)** khi cần.
- **Hàng đợi thông điệp RabbitMQ (`3.13-management-alpine`):** Giao tiếp qua giao thức **AMQP** nhằm đệm và tách tải giữa máy chủ nghiệp vụ với dịch vụ AI qua 3 hàng đợi chuyên biệt (hàng đợi yêu cầu xác thực, hàng đợi kết quả và hàng đợi thông điệp lỗi *Dead-Letter Queue*). Cơ chế này giúp máy chủ tiếp nhận tức thì lượt chấm công vào giờ cao điểm đầu/cuối ca mà không bị sập hoặc nghẽn kết nối, đồng thời hỗ trợ luôn luồng đối soát lệnh chi ngân hàng bất đồng bộ.

---

## 3.3. Công nghệ nhận diện khuôn mặt

Phân hệ Nhận diện khuôn mặt và Chống giả mạo được thiết kế chạy hoàn toàn trên CPU phổ thông với độ trễ thấp nhờ nền tảng **ONNX Runtime** (tinh chỉnh số luồng suy luận nội bộ để tránh tranh chấp tài nguyên khi xử lý song song) kết hợp bộ mô hình thị giác máy tính hiện đại và chuẩn hóa về một không gian vector danh tính duy nhất.

### 3.3.1. Phát hiện khuôn mặt và điểm mốc với SCRFD-500M

Hệ thống sử dụng mô hình **SCRFD-500M** định dạng ONNX (`2,41 MB`) làm bộ phát hiện khuôn mặt mặc định, kết hợp bộ phát hiện **`dlib` HOG** làm nhánh dự phòng độc lập. Ưu điểm nổi bật của `SCRFD-500M` là khả năng phát hiện chính xác khuôn mặt ngay cả khi người dùng đeo khẩu trang hoặc kính mắt, đồng thời trả về tọa độ **5 điểm mốc khuôn mặt** (hai tâm mắt, đầu mũi và hai khóe miệng) để phục vụ bước căn chỉnh hình học kế tiếp. Bộ xử lý phát hiện kết hợp thêm bước kiểm tra tỉ lệ vùng da trên không gian màu `YCbCr` (dùng **NumPy** và **Pillow** chuẩn hóa hướng ảnh EXIF và không gian màu RGB) nhằm phân biệt khung hình trống với khuôn mặt bị che kín.

### 3.3.2. Trích xuất đặc trưng 512 chiều với ArcFace MobileFaceNet

Để đối sánh danh tính 1:1 chính xác và ổn định trên khuôn mặt người Việt cũng như trường hợp đeo phụ kiện che một phần, hệ thống sử dụng mô hình **ArcFace MobileFaceNet** định dạng ONNX (loại bỏ hoàn toàn mô hình 128 chiều thế hệ cũ). Từ 5 điểm mốc hình học, khuôn mặt được biến đổi đồng dạng về khung chuẩn `112 × 112` điểm ảnh, chuẩn hóa độ sáng cục bộ trên vùng mặt, trích xuất vector đặc trưng **512 chiều** đã chuẩn hóa độ dài đơn vị ($L_2$-normalized) và tính **khoảng cách Cosine** với ngưỡng vận hành mặc định `0,70`. Mô hình hỗ trợ suy luận theo lô (*batch inference*) kết hợp chiến lược chạy Top-2 khung hình trước trong đường ống 2 tầng ngắt sớm nhằm tiết kiệm đáng kể chi phí CPU.

### 3.3.3. Công nghệ chống giả mạo thụ động với MiniFASNetV2 và HistGradientBoosting

Để ngăn chặn tấn công bằng ảnh chân dung in giấy hoặc màn hình điện thoại/máy tính phát lại phía máy chủ, hệ thống áp dụng kiến trúc chống giả mạo thụ động (*Passive PAD*) hai lớp:

- **Lớp phân tích hình thái học sâu (`MiniFASNetV2` ONNX):** Cắt vùng ảnh mở rộng theo tỉ lệ `2,7` lần quanh tâm khuôn mặt đưa về kích thước `80 × 80` kênh màu BGR để thu nhận đồng thời cấu trúc khuôn mặt và dấu vết xung quanh như mép giấy, khung viền thiết bị hay nhiễu lưới điểm ảnh màn hình (*moiré*), từ đó xuất ra xác suất ảnh sống ban đầu.
- **Lớp phân loại tổng hợp đặc trưng (`HistGradientBoostingClassifier` – `scikit-learn 1.9.1`):** Tổng hợp xác suất từ `MiniFASNetV2` cùng các đặc trưng vật lý và màu sắc (độ sắc nét Laplacian, điểm che phủ vùng mắt và miệng, lược đồ phân bố màu 16 khoảng trên 3 kênh đỏ–lục–lam, độ sáng, độ tương phản và tỉ lệ diện tích khuôn mặt thành vector **56 đặc trưng**). Mô hình được huấn luyện trên tập dữ liệu *CelebA-Spoof* tách biệt tuyệt đối theo định danh người dùng, xuất ra điểm tin cậy sống cuối cùng so với ngưỡng siết chặt `0,70`.

**Bảng 3.1** tổng hợp các công nghệ và mô hình chuyên trách được sử dụng trong phân hệ Nhận diện khuôn mặt.

**Bảng 3.1: Tổng hợp công nghệ và mô hình của phân hệ Nhận diện khuôn mặt**

| Thành phần / Mô hình | Nhiệm vụ trong đường ống xử lý | Định dạng / Thư viện thực thi | Đặc điểm kỹ thuật nổi bật |
| :--- | :--- | :--- | :--- |
| **`SCRFD-500M`** *(dự phòng `dlib` HOG)* | Phát hiện khuôn mặt & trích xuất 5 điểm mốc | ONNX Runtime (CPU) | Nhẹ (`2,41 MB`), bắt mặt tốt kể cả khi che khẩu trang/kính |
| **`ArcFace MobileFaceNet`** | Căn chỉnh `112×112`, trích xuất vector 512 chiều & tính khoảng cách Cosine | ONNX Runtime (CPU) | Hỗ trợ suy luận theo lô, độ phân tách cao với ngưỡng `0,70` |
| **`MiniFASNetV2`** | Phân tích kết cấu sâu vùng mở rộng `2,7×` phát hiện ảnh in/màn hình | ONNX Runtime (CPU) | Chi phí suy luận thấp (`80×80` BGR), nhạy với nhiễu màn hình và viền in |
| **`HistGradientBoostingClassifier`** | Tổng hợp 56 đặc trưng đưa ra phán quyết sống cuối cùng | `scikit-learn 1.9.1` | Giảm từ chối sai với người đeo kính và kiểm soát chặt giả mạo (`threshold = 0,70`) |
| **NumPy & Pillow** | Chuẩn hóa EXIF/RGB, lọc che phủ Laplacian 3 dải, kiểm tra da `YCbCr` | `numpy 1.26.2`, `Pillow 10.1.0` | Không phụ thuộc thư viện thị giác nặng, giữ đồng nhất tiền xử lý giữa đăng ký & điểm danh |

---

## 3.4. Công nghệ Chatbot hỗ trợ

Phân hệ Trợ lý ảo nhân sự và quy chế kết hợp giữa công nghệ nhúng văn bản nội bộ phục vụ tìm kiếm ngữ nghĩa tiếng Việt với khả năng hiểu ngôn ngữ tự nhiên của các mô hình ngôn ngữ lớn đa nhà cung cấp, đi kèm các thư viện trích xuất văn bản quy chế và lớp kiểm soát quyền dữ liệu phía máy chủ.

### 3.4.1. Công nghệ nhúng văn bản đa ngôn ngữ và tìm kiếm lai nội bộ

Để trích xuất vector ngữ nghĩa cho các đoạn quy chế nội bộ và câu hỏi của nhân viên mà không phụ thuộc hoàn toàn vào dịch vụ đám mây bên ngoài, hệ thống triển khai mô hình **ONNX Text Embedding (`sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2`)** thông qua thư viện **`FastEmbed 0.4.2`** ngay trên dịch vụ AI nội bộ (`ai-service`).

- Mô hình hỗ trợ tốt ngữ nghĩa tiếng Việt, cho phép máy chủ nghiệp vụ lưu sẵn vector của từng lát cắt quy chế và vận hành bộ nhớ đệm vector trong RAM để thực hiện **tìm kiếm lai** (*80% độ tương đồng Cosine + 20% độ trùng khớp từ khóa tiếng Việt đã lọc hư từ và giữ nguyên dấu thanh*) với thời gian truy hồi chỉ tính bằng mili-giây.
- Ngoài phục vụ tìm kiếm quy chế, bộ nhúng văn bản nội bộ còn làm nền tảng cho **bộ phân tích ngữ nghĩa dự phòng ngoại tuyến**, bảo đảm Trợ lý ảo vẫn duy trì được khả năng tra cứu cơ bản khi kết nối tới mô hình ngôn ngữ lớn bên ngoài gặp sự cố.

### 3.4.2. Công nghệ Mô hình ngôn ngữ lớn đa nhà cung cấp (LLM) và trích xuất tài liệu

- **Lớp tích hợp đa nhà cung cấp LLM (`ChatModelClient`):** Máy chủ nghiệp vụ thiết kế một giao diện trừu tượng thống nhất hỗ trợ linh hoạt nhiều nhà cung cấp mô hình ngôn ngữ lớn hàng đầu gồm **Google Gemini** (mặc định `gemini-flash-lite-latest`), **OpenAI** (`gpt-4.1-mini`) và **Anthropic Claude** (`claude-haiku-4-5`), kèm cơ chế chọn tự động theo khóa cấu hình sẵn có và bộ ngắt mạch chịu lỗi (*Circuit Breaker*). Mô hình ngôn ngữ chỉ đảm nhiệm phân tích ý định câu hỏi, sinh kế hoạch truy vấn cấu trúc/lựa chọn công cụ gọi dữ liệu và diễn đạt văn phong tự nhiên từ kết quả đã được máy chủ lọc quyền; mọi kiểm chứng thực thể, quyền dữ liệu và rào chắn nghiệp vụ đều được thực thi bằng mã nguồn tất định trên máy chủ.
- **Công nghệ bóc tách tài liệu quy chế:** Tận dụng **Apache PDFBox (`3.0.2`)** và **Apache POI (`5.2.3`)** ngay tại máy chủ nghiệp vụ để trích xuất sạch văn bản từ các tệp nội quy – quy chế định dạng PDF và Word (`.docx`) trước khi tách lát cắt theo điều khoản và gửi sang dịch vụ AI nhúng vector.

**Bảng 3.2** tổng hợp các công nghệ sử dụng cho phân hệ Chatbot hỗ trợ cùng hạ tầng triển khai đồng bộ toàn hệ thống.

**Bảng 3.2: Tổng hợp công nghệ phân hệ Chatbot hỗ trợ và hạ tầng triển khai**

| Nhóm công nghệ | Công nghệ / Mô hình cụ thể | Mục đích sử dụng trong hệ thống |
| :--- | :--- | :--- |
| **Nhúng văn bản nội bộ** | `FastEmbed 0.4.2` + ONNX `paraphrase-multilingual-MiniLM-L12-v2` | Biểu diễn vector tiếng Việt cho lát cắt quy chế & câu hỏi; phục vụ tìm kiếm lai và dự phòng ngoại tuyến |
| **Mô hình ngôn ngữ lớn (LLM)** | Google Gemini / OpenAI / Anthropic Claude *(qua giao diện thống nhất + Circuit Breaker)* | Phân tích câu hỏi ngôn ngữ tự nhiên, điều phối vòng lặp gọi công cụ và diễn đạt câu trả lời từ dữ liệu đã kiểm quyền |
| **Xử lý văn bản đầu vào** | Apache PDFBox `3.0.2`, Apache POI `5.2.3` | Đọc và trích xuất nội dung văn bản từ tệp quy chế định dạng PDF/Word để nạp vào kho tri thức |
| **Lưu trữ & Bộ nhớ đệm** | MySQL `8.0` (`JSON` + quan hệ) & Bộ nhớ đệm vector trên RAM | Lưu lịch sử hội thoại, trạng thái ngữ cảnh 15 phút, lát cắt quy chế, hàng đợi tác vụ nền và tìm kiếm nhanh |
| **Đóng gói & Triển khai** | Docker, Docker Compose, Node `20`, Nginx Alpine, `bank-sim-worker`, Ngrok | Đóng gói đồng bộ 7 dịch vụ cốt lõi cùng dịch vụ mô phỏng đối soát ngân hàng và đường hầm HTTPS kiểm thử di động |

---

## Kết luận chương III

Trong Chương III, hệ thống đã lựa chọn và kết hợp đồng bộ các ngôn ngữ lập trình, cơ sở dữ liệu và công nghệ AI phù hợp với từng lớp trách nhiệm đã thiết kế ở Chương II: Java 21 / Spring Boot đảm nhiệm xử lý nghiệp vụ và phân quyền chặt chẽ; React 19 / Vite mang lại trải nghiệm tương tác thời gian thực; MySQL 8.0, MinIO và RabbitMQ 3.13 bảo đảm tính toàn vẹn ACID và khả năng tách tải; còn bộ công nghệ ONNX Runtime (`SCRFD-500M`, `ArcFace`, `MiniFASNetV2`), `scikit-learn`, `FastEmbed` và LLM đa nhà cung cấp giúp hiện thực hóa hiệu quả cả phân hệ nhận diện khuôn mặt chống giả mạo lẫn Trợ lý ảo trên hạ tầng phổ thông. Cách tổ chức cài đặt, cấu trúc mã nguồn, giao diện người dùng theo từng vai trò và kết quả kiểm thử thực tế của hệ thống sẽ được trình bày chi tiết trong **Chương IV – Cài đặt và kiểm thử**.
