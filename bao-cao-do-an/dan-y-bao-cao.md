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
    - **4 vai trò cơ bản:**
      1. **Nhân viên / Thực tập sinh** (`ROLE_EMPLOYEE` / `ROLE_INTERN` trên UI)
      2. **Trưởng phòng** (`ROLE_MANAGER`)
      3. **Giám đốc / Ban Giám đốc** (`ROLE_DIRECTOR`)
      4. **Quản trị viên hệ thống – Admin IT** (`ROLE_ADMIN`)
    - **Cơ chế phân quyền MDO-RBAC:** Vai trò cơ bản kết hợp **5 miền nhiệm vụ phòng ban** (`GENERAL`, `HR`, `PAYROLL`, `TECH`, `BUSINESS`) qua `departments.domain` và `domain_permissions` để cấp phát `permission_grants` theo phạm vi đơn vị.
  - **2.1.3 Biểu đồ Use Case tổng quát** (`Hình 2.1`)
  - **2.1.4 Biểu đồ Use Case chi tiết & Kịch bản** *(Gồm 9 biểu đồ chi tiết `Hình 2.2 – 2.10` kèm 14 bảng kịch bản chuẩn 5 mục: Tên usecase, Tác nhân chính, Tiền điều kiện, Chuỗi sự kiện chính, Ngoại lệ — đã hoàn thiện tại `chuong-2-muc-2-1-phan-tich-usecase.md`)*
    - `Hình 2.2`: Đăng nhập - Đổi / Khôi phục mật khẩu *(Người dùng)*
    - `Hình 2.3`: Điểm danh khuôn mặt *(Người dùng, Nhân viên)*
    - `Hình 2.4`: Quản lý đơn từ và lịch cá nhân *(Nhân viên)*
    - `Hình 2.5`: Quản lý hồ sơ và thu nhập cá nhân *(Nhân viên)*
    - `Hình 2.6`: Tra cứu qua Trợ lý Chatbot *(Nhân viên, Trưởng phòng)*
    - `Hình 2.7`: Quản lý nhân sự phòng ban *(Trưởng phòng)*
    - `Hình 2.8`: Quản lý tiền lương và lệnh chi *(Trưởng phòng, Giám đốc)*
    - `Hình 2.9`: Điều hành và phê duyệt *(Giám đốc)*
    - `Hình 2.10`: Quản trị hệ thống *(Quản trị viên)*

- **2.2 Thiết kế hệ thống**
  - **2.2.1 Xây dựng biểu đồ lớp**
    - **a) Trích rút danh từ và lựa chọn danh từ làm thực thể** (nhóm theo miền: Định danh – Tổ chức – Phân quyền MDO-RBAC; Ca kíp & Phân công; Chấm công & Sinh trắc học; Đơn từ & Phép năm; Tiền lương, Tạm ứng, Điều chỉnh & Lệnh chi; Chatbot & Chính sách; Giám sát & Kiểm toán).
    - **b) Xác định thuộc tính và phương thức cho các lớp**
    - **c) Xác định mối quan hệ giữa các lớp**
    - **d) Biểu đồ lớp**
  - **2.2.2 Xây dựng cơ sở dữ liệu**
    - Lược đồ cơ sở dữ liệu (ERD) trên MySQL 8 cho mô hình một doanh nghiệp đa chi nhánh/phòng ban.
    - Thiết kế các bảng cốt lõi, ràng buộc khóa ngoại, tách `annual_leave_periods` cho phép năm, quản lý phiên bản bảng công/bảng lương, và quản trị lược đồ theo phiên bản bằng **Flyway Migration**.

- **2.3 Thiết kế phân hệ AI Nhận diện khuôn mặt & Chống giả mạo (PAD)**
  - **2.3.1 Kiến trúc luồng xác thực khuôn mặt** (Đăng ký mẫu khuôn mặt vs. Điểm danh; xử lý buffer tối thiểu 3 khung hình độc lập và cơ chế bỏ phiếu đa số).
  - **2.3.2 Trích xuất đặc trưng 128 chiều và Chính sách xử lý che phủ (Occlusion Policy)** (Khoảng cách Euclidean với `dlib` / `face_recognition`, kiểm tra che phủ mắt/miệng khi đeo kính hoặc khẩu trang).
  - **2.3.3 Cơ chế chống giả mạo khuôn mặt (Anti-Spoofing / Liveness)** (Kết hợp mô hình học sâu `MiniFASNetV2` ONNX và `Random Forest` phía server; chặn toàn bộ phiên 3 khung hình nếu phát hiện `SPOOF`).
  - **2.3.4 Kết quả kiểm thử nhận diện khuôn mặt & chống giả mạo**

- **2.4 Thiết kế Chatbot trợ lý nhân sự & quy chế**
  - **2.4.1 Nguồn dữ liệu sử dụng** (Kho tài liệu chính sách/quy chế nội bộ + Cơ sở dữ liệu nghiệp vụ thời gian thực + Lịch sử hội thoại bền vững).
  - **2.4.2 Kiến trúc xử lý câu hỏi & Kiểm soát quyền dữ liệu**
    - Luồng xử lý tổ hợp: `SemanticConditionCompiler` → `SubjectPipelineResolver` → `ConditionTreeEvaluator` → `QueryPlanExecutor` → `ConversationReplyComposer`.
    - Cơ chế **Bản nháp hội tụ 2 nhịp (`TurnDraftBoard`)** và **Đồ thị ngữ cảnh hội thoại (`ConversationContextGraph`)**.
    - Tích hợp ONNX Text Embedding (`paraphrase-multilingual-MiniLM-L12-v2`) với LLM đa nhà cung cấp (Gemini / OpenAI / Anthropic) cùng nhánh dự phòng offline, và thực thi tác vụ qua Job nền (`ChatbotActionJob` + đồng thuận 2 bên `Peer Consent`).
    - Kiểm soát ranh giới dữ liệu (`DataScopeService`): phân tách danh bạ công vụ công khai và dữ liệu nhạy cảm theo quyền/phạm vi đơn vị.
  - **2.4.3 Kết quả kiểm thử Chatbot**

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
- **3.3 Cơ sở dữ liệu và Lưu trữ đối tượng**
  - **3.3.1 Hệ quản trị cơ sở dữ liệu MySQL 8.0**
  - **3.3.2 Lưu trữ đối tượng MinIO (và tùy chọn Cloudinary)**
- **3.4 Công nghệ xây dựng dịch vụ AI & Chatbot**
  - **3.4.1 Python 3.10, Flask 3.0 & Gunicorn**
  - **3.4.2 Thị giác máy tính & Chống giả mạo** (`dlib`, `face_recognition`, `ONNX Runtime`, `MiniFASNetV2`, `scikit-learn` Random Forest, NumPy, Pillow)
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
- **5.3 Hạn chế của hệ thống** *(giới hạn chống tấn công deepfake tinh vi trên webcam RGB phổ thông, cần tập dữ liệu vận hành thực tế lớn hơn để hiệu chuẩn ngưỡng FAR/FRR, chưa kiểm thử tải ở quy mô rất lớn...)*
- **5.4 Hướng phát triển trong tương lai** *(tích hợp camera chuyên dụng/3D liveness, ứng dụng di động native, kết nối cổng ngân hàng tự động cho lệnh chi lương, CI/CD & triển khai Cloud, mở rộng phân tích dữ liệu nhân sự...)*
- **Kết luận chương**

---

## CÁC PHẦN KẾT THÚC

- **KẾT LUẬN**
- **TÀI LIỆU THAM KHẢO** *(Giáo trình PTIT + Tài liệu chính thức Spring Boot, React, dlib/face_recognition, MiniFASNet, ONNX, MySQL, MinIO, Docker...)*
