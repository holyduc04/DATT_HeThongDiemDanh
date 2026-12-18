# DÀN Ý BÁO CÁO ĐỒ ÁN TỐT NGHIỆP

> **Tên đề tài gợi ý:** *XÂY DỰNG HỆ THỐNG CHẤM CÔNG THÔNG MINH TÍCH HỢP NHẬN DIỆN KHUÔN MẶT AI, QUẢN TRỊ NHÂN SỰ – TIỀN LƯƠNG VÀ TRỢ LÝ CHATBOT NỘI BỘ*
> *(Điều chỉnh lại đúng theo tên đề tài đăng ký chính thức với Khoa/GVHD).*

Dàn ý được xây dựng theo cấu trúc chuẩn của mẫu báo cáo PTIT – Khoa CNTT 1 (`mẫu bc.pdf`) và đối chiếu trực tiếp với kiến trúc, cơ sở dữ liệu, mã nguồn hiện hành của dự án.

---

## CÁC PHẦN MỞ ĐẦU (THEO MẪU)

- **Trang bìa** (Học viện, Khoa, Tên đề tài, Giảng viên hướng dẫn, Sinh viên thực hiện, MSSV, Khóa, Hệ, Hà Nội – Năm)
- **Nhận xét của Giảng viên hướng dẫn**
- **Nhận xét của Giảng viên phản biện**
- **Lời cảm ơn**
- **Mục lục**
- **Danh mục hình ảnh**
- **Danh mục bảng biểu**
- **Danh mục từ viết tắt** *(AI, API, ASGI/WSGI, GPS, JWT, LLM, MDO-RBAC, ONNX, PAD, RBAC, REST, SoD, UI/UX...)*
- **Phần mở đầu**
  - Bối cảnh chuyển đổi số trong quản trị nhân sự và chấm công tại doanh nghiệp.
  - Thực trạng gian lận chấm công, xử lý đơn từ rời rạc và sai sót khi tổng hợp bảng công – tính lương.
  - Lý do chọn đề tài, mục tiêu và phạm vi nghiên cứu (một doanh nghiệp nhiều chi nhánh/phòng ban).
  - Giới thiệu kết cấu báo cáo gồm 5 chương.

---

## CHƯƠNG I. TỔNG QUAN VỀ HỆ THỐNG CHẤM CÔNG THÔNG MINH VÀ ĐỀ TÀI

- **1.1 Giới thiệu tổng quan về hệ thống chấm công và quản trị nhân sự hiện đại**
  - Tổng quan về các phương thức chấm công (thẻ từ, vân tay, GPS, nhận diện khuôn mặt AI) và so sánh ưu/nhược điểm.
  - Xu hướng kết hợp sinh trắc học chống giả mạo (Anti-Spoofing / PAD), hàng rào địa lý (GPS Geofencing), quy trình công – lương khép kín và trợ lý ảo Chatbot nội bộ.
- **1.2 Tổng quan về hệ thống và quy trình quản lý hệ thống**
  - **1.2.1 Mô tả đề tài**
    - Bài toán giải quyết, mục tiêu hệ thống và 8 phân hệ nghiệp vụ chính (`auth`, `schedule`, `attendance`, `leave`, `adjustment`, `payroll`, `chatbot`, `system`).
  - **1.2.2 Quy trình quản lý hệ thống**
    - Quy trình vận hành khép kín trong một doanh nghiệp đa chi nhánh/phòng ban:
      *Khởi tạo cơ cấu tổ chức & nhân sự → Cấu hình ca & phân ca định biên → Điểm danh sinh trắc học + GPS → Gửi & phê duyệt đơn từ/giải trình → Xác nhận & khóa bảng công kỳ → Tính lương, điều chỉnh, tạm ứng & lệnh chi (Maker/Checker/Approver) → Tra cứu qua Chatbot & Kiểm toán hệ thống*.
- **Kết luận chương**

---

## CHƯƠNG II. PHÂN TÍCH THIẾT KẾ HỆ THỐNG

- **2.1 Phân tích hệ thống**
  - **2.1.1 Yêu cầu hệ thống**
    - Yêu cầu chức năng theo 5 miền nghiệp vụ trên giao diện: Cá nhân, Nhân sự & Tổ chức, Ca kíp & Chấm công, Tiền lương & Chế độ, Hệ thống.
    - Yêu cầu phi chức năng: bảo mật JWT, phân quyền động theo Permission Grant & phạm vi đơn vị (`SELF`, `DEPT_DIRECT`, `UNIT_TREE`, toàn doanh nghiệp), chống giả mạo khuôn mặt phía server, tách bạch nhiệm vụ (SoD), hiệu năng, giao diện responsive, lưu vết kiểm toán (Audit Log).
  - **2.1.2 Xác định tác nhân**
    - **5 tác nhân thật theo phân cấp kế thừa:**
      1. **Người dùng** *(cha trừu tượng)*
      2. **Nhân viên** *(kế thừa Người dùng; chức năng cá nhân và nhận quyền chuyên môn động theo miền phòng ban Nhân sự / Tiền lương)*
      3. **Trưởng phòng** *(kế thừa Nhân viên; điều hành trực tiếp phòng ban thuộc mọi miền)*
      4. **Giám đốc** *(kế thừa Nhân viên; phê duyệt điều hành cấp chi nhánh / toàn công ty)*
      5. **Quản trị viên** *(kế thừa Người dùng; quản trị kỹ thuật tách bạch nhiệm vụ)*
    - **Cơ chế phân quyền MDO-RBAC:** Vai trò cơ bản kết hợp **5 miền nhiệm vụ phòng ban** (`GENERAL`, `HR`, `PAYROLL`, `TECH`, `BUSINESS`) qua `departments.domain` và `domain_permissions` để cấp phát `permission_grants` theo phạm vi đơn vị.
  - **2.1.3 Biểu đồ Use Case tổng quát** (`Hình 2.1` — 5 tác nhân × 7 gói phân hệ theo miền × 14 Use Case chính)
  - **2.1.4 Biểu đồ Use Case chi tiết & Kịch bản** *(Gồm 7 biểu đồ chi tiết `Hình 2.2 – 2.8` kèm 14 bảng đặc tả UC chuẩn PTIT tại [chuong-2-phan-tich-thiet-ke/muc-2-1-phan-tich-usecase.md](chuong-2-phan-tich-thiet-ke/muc-2-1-phan-tich-usecase.md))*
    - `Hình 2.2`: Gói 0 — Xác thực tài khoản (`UC-01` — *Người dùng*)
    - `Hình 2.3`: Gói 1 — Nghiệp vụ cá nhân (`UC-02`, `UC-03`, `UC-04` — *Nhân viên*)
    - `Hình 2.4`: Gói 2 — Điều hành phòng ban trực tiếp (`UC-05`, `UC-06` — *Trưởng phòng*)
    - `Hình 2.5`: Gói 3 — Nghiệp vụ miền Nhân sự (`UC-07`, `UC-08` — *Nhân viên được phân quyền miền Nhân sự*)
    - `Hình 2.6`: Gói 4 — Nghiệp vụ miền Tiền lương và Phúc lợi (`UC-09`, `UC-10` — *Nhân viên được phân quyền miền Tiền lương*)
    - `Hình 2.7`: Gói 5 — Nghiệp vụ miền Điều hành chung (`UC-11`, `UC-12` — *Giám đốc*)
    - `Hình 2.8`: Gói 6 — Nghiệp vụ miền Kỹ thuật và Công nghệ (`UC-13`, `UC-14` — *Quản trị viên*)

- **2.2 Thiết kế hệ thống** *(Đã hoàn thiện tổng hợp 7 cụm co gọn từ 85 bảng thực tế về **39 thực thể/bảng lõi** tại [muc-2-2-thiet-ke-he-thong.md](chuong-2-phan-tich-thiet-ke/muc-2-2-thiet-ke-he-thong.md) và [dan-y-muc-2-2.md](chuong-2-phan-tich-thiet-ke/muc-2-2-thiet-ke-he-thong/dan-y-muc-2-2.md))*
  - **2.2.1 Xây dựng biểu đồ lớp** *(Biểu đồ tổng thể `Hình 2.9`, kèm phụ lục `theo-cum/`)*
    - **a) Trích rút danh từ và lựa chọn danh từ làm thực thể** (sàng lọc 5 nhóm chuẩn PTIT, bẻ gãy quan hệ `n-n`, co gọn theo 7 cụm: Tổ chức – Nhân sự – Phân quyền MDO-RBAC; Lịch làm việc – Ca kíp – Ngày lễ; Chấm công & Bảng công kỳ; Đơn từ – Phê duyệt – Quỹ phép; Tiền lương – Bảo hiểm – Tạm ứng – Lệnh chi; Quy chế – Trợ lý ảo; Cấu hình – Kiểm toán).
    - **b) Xác định thuộc tính và phương thức cho các lớp**
    - **c) Xác định mối quan hệ giữa các lớp**
    - **d) Biểu đồ lớp** *(Hoàn thành `Hình 2.9: Biểu đồ lớp hệ thống` — 39 lớp, 65 quan hệ)*
  - **2.2.2 Xây dựng cơ sở dữ liệu** *(Lược đồ tổng thể `Hình 2.10` trên MySQL 8, kèm phụ lục `theo-cum/`)*
    - Lược đồ cơ sở dữ liệu (ERD) chuẩn hóa **39 bảng cốt lõi** cho mô hình một doanh nghiệp đa chi nhánh/phòng ban *(Hoàn thành `Hình 2.10: Lược đồ cơ sở dữ liệu hệ thống` — 39 bảng, 84 khóa ngoại)*.
    - Đặc tả các bảng cốt lõi (`Bảng 2.15 – Bảng 2.53`), khóa chính/ngoại, ràng buộc toàn vẹn, tách `annual_leave_periods` cho phép năm, quản lý phiên bản bảng công/bảng lương và đối chiếu tầng cài đặt **Flyway Migration**.
  - **2.2.3 Ma trận truy vết chéo (`UC ↔ Lớp thực thể ↔ Bảng CSDL`)**

- **2.3 Thiết kế phân hệ Nhận diện khuôn mặt & Chống giả mạo** *(Hoàn thành tại [muc-2-3-thiet-ke-nhan-dien-khuon-mat.md](chuong-2-phan-tich-thiet-ke/muc-2-3-thiet-ke-nhan-dien-khuon-mat.md) kèm `Hình 2.11 – 2.12`)*
  - **2.3.1 Kiến trúc tổng thể và phân công nhiệm vụ các thành phần** (Tầng Giao diện `Tiếp nhận`/`Phản hồi`, Máy chủ nghiệp vụ `Khối tiếp nhận`/`Khối điều phối`/`Khối ghi nhận kết quả`, Kho lưu trữ ảnh & Hệ thống hàng đợi, Dịch vụ Xử lý AI, Cơ sở dữ liệu).
  - **2.3.2 Thiết kế các luồng nghiệp vụ đầu cuối** (Luồng đăng ký mẫu khuôn mặt gốc 512 chiều; luồng điểm danh 1:1 bất đồng bộ 12 bước khớp Hình 2.11; bảng chuẩn hóa 8 mã trạng thái phản hồi).
  - **2.3.3 Thiết kế cơ chế xử lý che phủ, chống giả mạo và đường ống 2 tầng ngắt sớm** (Chính sách che phủ 3 nhánh, chống giả mạo thụ động phía máy chủ với vùng mở rộng 2,7× và 56 đặc trưng, đường ống 2 tầng ngắt sớm với bỏ phiếu đa số 3 khung hình, ranh giới an toàn và phòng vệ đa lớp).
  - **2.3.4 Thiết kế tiêu chí đánh giá và kịch bản kiểm thử phân hệ** (Chỉ tiêu `FAR/FRR/HTER/ROC-AUC` & hiệu năng, bộ kịch bản kiểm thử thiết kế, ma trận truy vết chéo).

- **2.4 Thiết kế phân hệ Trợ lý ảo nhân sự & quy chế** *(Hoàn thành tại [muc-2-4-thiet-ke-tro-ly-ao-chatbot.md](chuong-2-phan-tich-thiet-ke/muc-2-4-thiet-ke-tro-ly-ao-chatbot.md) kèm `Hình 2.13 – 2.14`, `Bảng 2.58 – 2.63`)*
  - **2.4.1 Kiến trúc tổng thể và nguồn nội dung của Trợ lý ảo** (4 nhóm khối phối hợp, phân loại 3 nguồn dữ liệu và quy tắc nguồn sự thật duy nhất).
  - **2.4.2 Thiết kế cơ sở dữ liệu và cơ chế lưu trữ dữ liệu đoạn chat** (5 bảng chuyên trách `policies`, `policy_knowledge_chunks`, `chat_conversations`, `chat_turns`, `chatbot_action_jobs`; cơ chế lưu 2 tầng bộ nhớ bền vững và ngữ cảnh 15 phút).
  - **2.4.3 Thiết kế cơ chế phân tích câu hỏi, tìm kiếm và liên kết nội dung** (Phân tích 5 bước & kế hoạch 5 thành phần; tìm kiếm lai 80% Cosine + 20% từ khóa; liên kết 3 tầng quy chế – liên miền – hội thoại; 4 luồng xử lý đầu cuối).
  - **2.4.4 Thiết kế cơ chế kiểm soát ranh giới dữ liệu và an toàn phản hồi** (Danh bạ công khai vs. dữ liệu bảo vệ theo quyền hiệu lực, lượng từ phiếm chỉ theo thẩm quyền, chống suy diễn, chuẩn hóa chiều thời gian & quỹ phép năm).
  - **2.4.5 Thiết kế tiêu chí đánh giá, kịch bản kiểm thử và ma trận truy vết chéo** (`Bảng 2.61 – 2.63`).

- **Kết luận chương**

---

## CHƯƠNG III. CÔNG NGHỆ SỬ DỤNG TRONG HỆ THỐNG *(Hoàn thành tại [chuong-3-cong-nghe-su-dung.md](chuong-3-cong-nghe/chuong-3-cong-nghe-su-dung.md), `Bảng 3.1 – 3.2`)*

- **3.1 Ngôn ngữ lập trình**
  - **3.1.1 Java (`21` LTS & Spring Boot `3.2.5`)** *(Virtual Threads, Spring Security + JWT `jjwt 0.11.5`, RBAC kết hợp phạm vi đơn vị, JPA/Hibernate, Flyway, Spring AMQP, STOMP, Mail, Apache POI `5.2.3`, PDFBox `3.0.2`, Springdoc OpenAPI `3.0`)*
  - **3.1.2 JavaScript / TypeScript (`React 19.2.8` & `Vite 8.3.0`)** *(Ant Design `6.6.4`, Tailwind CSS `4.3.3`, React Router `7.18.3`, Axios, Chart.js, Leaflet Geofence, STOMP/SockJS, WebRTC Camera, HTML5 Canvas & Geolocation API)*
  - **3.1.3 Python (`3.11`)** *(Flask `3.0.0`, Gunicorn, Pika `1.3.2`, NumPy, Pillow và đóng gói triển khai qua Docker & Docker Compose)*
- **3.2 Cơ sở dữ liệu**
  - **3.2.1 Hệ quản trị cơ sở dữ liệu quan hệ MySQL 8.0** *(InnoDB ACID, JSON ngữ cảnh/tác vụ, Flyway Migration)*
  - **3.2.2 Lưu trữ đối tượng MinIO (tùy chọn Cloudinary) và Hàng đợi thông điệp RabbitMQ 3.13** *(mẫu Claim-Check, tách tải hàng đợi AMQP)*
- **3.3 Công nghệ nhận diện khuôn mặt** (`Bảng 3.1`)
  - **3.3.1 Phát hiện khuôn mặt và điểm mốc với `SCRFD-500M` (ONNX, dự phòng `dlib` HOG)**
  - **3.3.2 Trích xuất đặc trưng 512 chiều với `ArcFace MobileFaceNet` (ONNX)**
  - **3.3.3 Công nghệ chống giả mạo thụ động (`MiniFASNetV2` ONNX + `HistGradientBoostingClassifier` `scikit-learn 1.9.1`)**
- **3.4 Công nghệ Chatbot hỗ trợ** (`Bảng 3.2`)
  - **3.4.1 Công nghệ nhúng văn bản đa ngôn ngữ (`FastEmbed 0.4.2` + ONNX `paraphrase-multilingual-MiniLM-L12-v2`) & tìm kiếm lai**
  - **3.4.2 Công nghệ Mô hình ngôn ngữ lớn đa nhà cung cấp (Gemini / OpenAI / Anthropic) & bóc tách tài liệu quy chế (PDFBox, POI)**
- **Kết luận chương**

---

## CHƯƠNG IV. CÀI ĐẶT VÀ KIỂM THỬ

- **4.1 Môi trường phát triển và triển khai ứng dụng**
  - **4.1.1 Môi trường phần cứng, phần mềm và công cụ phát triển** *(Cấu hình máy chủ/môi trường phát triển, JDK 21, Node.js/Vite, Python 3.11, Docker Desktop, MySQL 8, công cụ thiết kế UML & kiểm thử)*
  - **4.1.2 Mô hình triển khai hệ thống bằng Docker Compose** *(7 dịch vụ cốt lõi: `db`, `minio`, `rabbitmq`, `ai-service`, `ai-verify-worker`, `backend`, `frontend`; vai trò, cổng kết nối và cơ chế kiểm tra sức khỏe `healthcheck`)*
- **4.2 Kiến trúc triển khai và giao diện hệ thống**
  - **4.2.1 Tổ chức mã nguồn hệ thống** *(`core-backend` 8 phân hệ nghiệp vụ: `auth`, `schedule`, `attendance`, `leave`, `adjustment`, `payroll`, `chatbot`, `system`; `frontend` theo `WorkspaceLayout`; `ai-service` tách `app.py` đồng bộ và `worker.py` bất đồng bộ)*
  - **4.2.2 Kiến trúc triển khai bất đồng bộ cho phân hệ nhận diện khuôn mặt** *(Bài toán mô hình đồng bộ → 4 nguyên tắc triển khai bất đồng bộ: tách luồng theo tải, chốt giờ tức thì, mẫu Claim-Check qua MinIO + RabbitMQ, Outbox/DLQ/WebSocket → Bảng so sánh Sync vs. Async)*
  - **4.2.3 Kết quả xây dựng giao diện hệ thống theo vai trò người dùng**
    - **a) Giao diện chung và Nhân viên:** Đăng nhập, Điểm danh khuôn mặt & GPS (chọn ca), Đơn từ cá nhân, Lịch làm việc & Bảng công, Phiếu lương, Trợ lý ảo Chatbot.
    - **b) Giao diện Trưởng phòng và Nhân viên chuyên môn (Nhân sự / Tiền lương):** Phân công ca & Phê duyệt đơn phòng ban, Xác nhận bảng công phòng ban, Quản lý hồ sơ & Thiết lập quy chế, Khóa kỳ công, Tính toán & Kiểm tra chéo bảng lương (4 mắt), Lập lệnh chi & Đối soát ngân hàng.
    - **c) Giao diện Giám đốc:** Bảng điều khiển điều hành, Phê duyệt bảng lương & Ký duyệt lệnh chi ngân hàng (Chữ ký số RSA-SHA256), Phê duyệt đơn vượt cấp & Chế độ chính sách.
    - **d) Giao diện Quản trị viên:** Quản lý chi nhánh & Bản đồ hàng rào địa lý GPS, Cơ cấu phòng ban, Tài khoản & Phân quyền RBAC theo phạm vi đơn vị, Nhật ký kiểm toán (Audit Log).
- **4.3 Kiểm thử hệ thống**
  - **4.3.1 Kiểm thử chức năng nghiệp vụ cốt lõi** *(Đăng nhập, Điểm danh khuôn mặt + GPS đa ca, Đơn từ, Khóa kỳ công → Tính lương kiểm tra chéo → Phê duyệt & Lập lệnh chi)*
  - **4.3.2 Kiểm thử bảo mật và phân quyền RBAC theo phạm vi đơn vị** *(Chặn truy cập chéo đơn vị qua API, tách bạch nhiệm vụ `Maker ≠ Checker`, ranh giới danh bạ công khai với dữ liệu riêng tư)*
  - **4.3.3 Kiểm thử phân hệ Nhận diện khuôn mặt, Chống giả mạo và Trợ lý ảo** *(Mặt thật, sai người, giả mạo PAD, che phủ, nhiều mặt, ngoài vùng GPS; 3 nhánh Chatbot quy chế – tra cứu nối tiếp – tạo đơn nháp 2 pha)*
  - **4.3.4 Thực nghiệm kiểm thử tải và đánh giá hiệu năng: Đồng bộ (Sync) và Bất đồng bộ (Async)** *(Thực nghiệm 10 & 20 VU trên Docker Compose, phát hiện & tối ưu nút thắt HikariCP, bảng & biểu đồ đối chứng 4 cấu hình `hinh-4-x-ket-qua-thuc-nghiem-sync-vs-async.png`)*
- **Kết luận chương**

---

## CHƯƠNG V. ĐÁNH GIÁ KẾT QUẢ VÀ HƯỚNG PHÁT TRIỂN *(Hoàn thành tại [chuong-5-danh-gia-ket-qua-va-huong-phat-trien.md](chuong-5-danh-gia-ket-luan/chuong-5-danh-gia-ket-qua-va-huong-phat-trien.md))*

- **5.1 Đánh giá kết quả đạt được**
- **5.2 Ưu điểm của hệ thống**
- **5.3 Hạn chế của hệ thống** *(giới hạn chống tấn công deepfake tinh vi trên webcam RGB phổ thông, cần tập dữ liệu vận hành thực tế lớn hơn để hiệu chuẩn ngưỡng FAR/FRR, chưa kiểm thử tải ở quy mô rất lớn, và nợ kỹ thuật phân mảnh schema CSDL thực tế 85 bảng theo `IL-096` / `IL-121`...)*
- **5.4 Hướng phát triển trong tương lai** *(thực thi hợp nhất schema thực tế theo `IL-096` / `IL-121` về 39 bảng lõi, tích hợp camera chuyên dụng/3D liveness, ứng dụng di động native, kết nối cổng ngân hàng tự động cho lệnh chi lương, CI/CD & triển khai Cloud, mở rộng phân tích dữ liệu nhân sự...)*
- **Kết luận chương**

---

## CÁC PHẦN KẾT THÚC

- **KẾT LUẬN** *(Hoàn thành tại [ket-luan.md](ket-luan.md))*
- **TÀI LIỆU THAM KHẢO** *(Hoàn thành chuẩn IEEE, ưu tiên giáo trình PTIT tại [tai-lieu-tham-khao.md](tai-lieu-tham-khao.md))*
