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

- **2.4 Thiết kế phân hệ Trợ lý ảo nhân sự & quy chế** *(Hoàn thành tại [muc-2-4-thiet-ke-tro-ly-ao-chatbot.md](chuong-2-phan-tich-thiet-ke/muc-2-4-thiet-ke-tro-ly-ao-chatbot.md) kèm `Hình 2.13 – 2.14`)*
  - **2.4.1 Kiến trúc tổng thể và phân công nhiệm vụ các thành phần** (Tầng Giao diện `Khung trò chuyện`/`Phản hồi & Xác nhận`, 4 khối Máy chủ nghiệp vụ, 3 nhánh xử lý lõi, CSDL nghiệp vụ & Hội thoại, Dịch vụ Ngôn ngữ & Nhúng văn bản).
  - **2.4.2 Thiết kế các luồng xử lý đầu cuối** (Nạp tri thức quy chế; Hỏi đáp quy chế Nhánh 1; Tra cứu dữ liệu có cấu trúc 4 giai đoạn Nhánh 2; Khởi tạo và thực thi tác vụ nhanh 2 nhịp có xác nhận Nhánh 3).
  - **2.4.3 Thiết kế cơ chế kiểm soát ranh giới dữ liệu, ngữ cảnh hội thoại và an toàn phản hồi** (Danh bạ công khai vs. dữ liệu bảo vệ theo quyền hiệu lực, bộ nhớ ngữ cảnh 15 phút, chống suy diễn, nhánh dự phòng ngoại tuyến, chuỗi phụ thuộc liên miền).
  - **2.4.4 Thiết kế tiêu chí đánh giá, kịch bản kiểm thử và ma trận truy vết chéo** (`Bảng 2.58 – 2.60`).

- **Kết luận chương**

---

## CHƯƠNG III. CÔNG NGHỆ SỬ DỤNG TRONG HỆ THỐNG

- **3.1 Công nghệ phát triển giao diện người dùng (Frontend)**
  - **3.1.1 React 19 & TypeScript**
  - **3.1.2 Vite 8**
  - **3.1.3 Ant Design 6 & Tailwind CSS 4**
  - **3.1.4 Các thư viện và Web API hỗ trợ** (React Router, Axios, Chart.js, Leaflet bản đồ Geofence, STOMP/SockJS WebSocket, WebRTC Camera API & HTML5 Geolocation API)
- **3.2 Công nghệ phát triển máy chủ nghiệp vụ (Core Backend)**
  - **3.2.1 Java 21 & Spring Boot 3.2.5**
  - **3.2.2 Spring Security, JWT & Mô hình phân quyền MDO-RBAC**
  - **3.2.3 Spring Data JPA / Hibernate & Flyway Migration**
  - **3.2.4 Các công nghệ tích hợp khác** (Spring WebSocket STOMP, Spring Mail SMTP, Apache POI & PDFBox xuất Excel/PDF, Springdoc OpenAPI 3.0)
- **3.3 Cơ sở dữ liệu, Lưu trữ đối tượng và Hàng đợi thông điệp**
  - **3.3.1 Hệ quản trị cơ sở dữ liệu MySQL 8.0**
  - **3.3.2 Lưu trữ đối tượng MinIO (và tùy chọn Cloudinary)**
  - **3.3.3 Hàng đợi thông điệp RabbitMQ**
- **3.4 Công nghệ xây dựng dịch vụ AI & Chatbot**
  - **3.4.1 Python 3.10, Flask 3.0, Gunicorn & Worker Pika**
  - **3.4.2 Thị giác máy tính & Chống giả mạo** (`SCRFD-500M` ONNX, `ArcFace MobileFaceNet` 512-D ONNX, `MiniFASNetV2` ONNX, `scikit-learn HistGradientBoostingClassifier`, `ONNX Runtime`, `dlib` HOG dự phòng, NumPy, Pillow)
  - **3.4.3 Xử lý ngôn ngữ tự nhiên & LLM** (ONNX Text Embedding `paraphrase-multilingual-MiniLM-L12-v2`, tích hợp đa nhà cung cấp LLM: Gemini / OpenAI / Anthropic)
- **3.5 Công nghệ triển khai**
  - **3.5.1 Docker & Docker Compose**
- **Kết luận chương**

---

## CHƯƠNG IV. CÀI ĐẶT VÀ KIỂM THỬ

- **4.1 Môi trường triển khai ứng dụng**
  - Cấu hình phần cứng/hệ điều hành, công cụ lập trình, công cụ thiết kế UML/ERD, Git.
  - Mô hình triển khai bằng Docker Compose gồm 5 dịch vụ độc lập (`db`, `ai-service`, `minio`, `backend`, `frontend`).
- **4.2 Kiến trúc và giao diện hệ thống**
  - **4.2.1 Kiến trúc tổng thể và cấu trúc mã nguồn hệ thống**
    - Sơ đồ kiến trúc tổng thể giữa các dịch vụ.
    - Cấu trúc thư mục mã nguồn: `core-backend` (8 module nghiệp vụ: `auth`, `attendance`, `schedule`, `leave`, `adjustment`, `payroll`, `chatbot`, `system`), `frontend`, và `ai-service`.
  - **4.2.2 Giao diện hệ thống ứng với các vai trò người dùng**
    - **a) Giao diện chung & Vai trò Nhân viên / Thực tập sinh:** Đăng nhập, Điểm danh khuôn mặt & GPS, Lịch sử công, Lịch làm việc cá nhân, Đơn từ & Đơn sau kỳ lương, Hồ sơ cá nhân, Lương & Bảo hiểm, Chính sách & Quy chế, Trợ lý Chatbot.
    - **b) Giao diện Quản lý phòng ban & Miền nghiệp vụ (HR / Payroll):** Dashboard tổng quan, Hồ sơ nhân sự, Phân công ca & Khung giờ ca, Bảng chấm công, Bảng công kỳ, Phê duyệt đơn từ & Tiếp nhận đơn muộn, Bảng lương, Kỳ điều chỉnh, Tạm ứng & Lệnh chi.
    - **c) Giao diện Giám đốc / Ban Giám đốc:** Dashboard điều hành, Phê duyệt bảng lương, Ký duyệt lệnh chi, Phê duyệt chính sách/cơ cấu.
    - **d) Giao diện Quản trị hệ thống (Admin IT):** Chi nhánh & Bản đồ Geofence, Phòng ban & Miền nhiệm vụ, Quản lý vai trò & MDO-RBAC, Cấu hình & Danh mục, Giám sát hệ thống, Nhật ký kiểm toán (Audit Logs).
- **4.3 Kiểm thử hệ thống**
  - Kiểm thử chức năng nghiệp vụ chính (điểm danh, đơn từ, chốt công, tính lương).
  - Kiểm thử phân quyền bảo mật MDO-RBAC theo 4 vai trò × 5 miền phòng ban và phạm vi đơn vị.
  - Kiểm thử phân hệ AI Face/PAD và Chatbot Engine.
- **Kết luận chương**

---

## CHƯƠNG V. ĐÁNH GIÁ KẾT QUẢ VÀ HƯỚNG PHÁT TRIỂN

- **5.1 Đánh giá kết quả đạt được**
- **5.2 Ưu điểm của hệ thống**
- **5.3 Hạn chế của hệ thống** *(giới hạn chống tấn công deepfake tinh vi trên webcam RGB phổ thông, cần tập dữ liệu vận hành thực tế lớn hơn để hiệu chuẩn ngưỡng FAR/FRR, chưa kiểm thử tải ở quy mô rất lớn, và nợ kỹ thuật phân mảnh schema CSDL thực tế 85 bảng theo `IL-096` / `IL-121`...)*
- **5.4 Hướng phát triển trong tương lai** *(thực thi hợp nhất schema thực tế theo `IL-096` / `IL-121` về 39 bảng lõi, tích hợp camera chuyên dụng/3D liveness, ứng dụng di động native, kết nối cổng ngân hàng tự động cho lệnh chi lương, CI/CD & triển khai Cloud, mở rộng phân tích dữ liệu nhân sự...)*
- **Kết luận chương**

---

## CÁC PHẦN KẾT THÚC

- **KẾT LUẬN**
- **TÀI LIỆU THAM KHẢO** *(Giáo trình PTIT + Tài liệu chính thức Spring Boot, React, dlib/face_recognition, MiniFASNet, ONNX, MySQL, MinIO, Docker...)*
