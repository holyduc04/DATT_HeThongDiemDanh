# 🏢 Hệ Thống Chấm Công Khuôn Mặt AI, Quản Lý Nhân Sự & Tính Lương Tự Động

> **Đồ án Tốt nghiệp / Enterprise Attendance, HR & Payroll Management System**  
> Nền tảng quản trị chấm công, nhân sự, đơn từ và tính lương doanh nghiệp tích hợp nhận diện khuôn mặt AI kèm chống giả mạo (**Face Verification & Anti-Spoofing**), xác thực vị trí **GPS Geofencing**, xử lý bất đồng bộ qua **RabbitMQ**, đối soát lệnh chi ngân hàng tự động và **Trợ lý ảo AI (RAG + Action Engine)**.

> [!IMPORTANT]
> **Quy tắc đồng bộ và chạy trên máy khác:** Tạo tệp `.env` từ [.env.example](.env.example) và tự cấu hình đầy đủ credential; biến `SEED_ADMIN_PASSWORD` không có mật khẩu mặc định trong Compose. Các script kiểm thử cần biến `ATTENDANCE_AUDIT_PASSWORD` được export trong shell và không tự đọc `.env`. Bản sao database, môi trường `.venv`, tệp override Docker cục bộ và bằng chứng kiểm thử thô được giữ tại máy cục bộ, không đưa lên Git. Xem thêm [memory/repository-publishing.md](memory/repository-publishing.md).

---

## 📌 Mục Lục

- [Giới Thiệu](#-giới-thiệu)
- [Tính Năng Nổi Bật](#-tính-năng-nổi-bật)
- [Kiến Trúc Hệ Thống & Công Nghệ](#-kiến-trúc-hệ-thống--công-nghệ)
- [Cấu Trúc Thư Mục](#-cấu-trúc-thư-mục)
- [Hướng Dẫn Cài Đặt & Khởi Chạy](#-hướng-dẫn-cài-đặt--khởi-chạy)
  - [Cách 1: Khởi chạy bằng Docker Compose (Khuyên dùng)](#cách-1-khởi-chạy-bằng-docker-compose-khuyên-dùng)
  - [Cách 2: Khởi chạy thủ công trên môi trường Local](#cách-2-khởi-chạy-thủ-công-trên-môi-trường-local)
- [Tài Khoản Quản Trị Khởi Tạo](#-tài-khoản-quản-trị-khởi-tạo)
- [Danh Sách Nhóm Endpoint API Chính](#-danh-sách-nhóm-endpoint-api-chính)
- [Phân Tầng Cấu Hình & Biến Môi Trường (.env)](#-phân-tầng-cấu-hình--biến-môi-trường-env)
- [Kiểm Thử & Tài Liệu Tham Khảo](#-kiểm-thử--tài-liệu-tham-khảo)

---

## 📖 Giới Thiệu

Hệ thống số hóa trọn vẹn chu trình vận hành nhân sự – tiền lương của doanh nghiệp: từ tiếp nhận hồ sơ nhân sự, thiết lập quy chế/chính sách, phân ca làm việc, điểm danh khuôn mặt theo vị trí chi nhánh, phê duyệt đơn từ trực tuyến, tổng hợp – xác nhận – khóa kỳ công, tính lương kiểm tra chéo, ký duyệt lệnh chi và đối soát ngân hàng, tới điều chỉnh lương sau kỳ có chứng cứ.

### 🌟 Điểm nổi bật kỹ thuật
- **Kiến trúc đa dịch vụ bất đồng bộ:** Tách biệt `core-backend` (Spring Boot), `frontend` (React + Vite), `ai-service` (Flask API + `ai-verify-worker` xử lý queue), và `bank-sim-worker` (Node.js) giao tiếp qua **RabbitMQ** và lưu trữ đối tượng qua **MinIO**.
- **Xác thực sinh trắc học & chống giả mạo:** Trích xuất vector đặc trưng 128 chiều (`face_recognition`/`dlib`), kiểm tra che khuất khuôn mặt (occlusion) và phát hiện giả mạo (anti-spoofing / liveness) kết hợp ranh giới **GPS Geofencing** theo chi nhánh.
- **Trợ lý ảo AI theo ngữ cảnh & quyền hạn:** Nhúng văn bản cục bộ bằng ONNX (`fastembed`) cho luồng hỏi đáp quy chế (RAG), truy vấn dữ liệu nghiệp vụ đa điều kiện theo phạm vi quyền hiệu lực, thực thi 6 tác vụ thật có thẻ xác nhận và chuyển tiếp yêu cầu hỗ trợ trung gian realtime qua **WebSocket (STOMP)**.
- **Quy trình Tài chính – Nhân sự chặt chẽ:** Kiểm soát phân tách nhiệm vụ (SoD), chuỗi duyệt bảng lương 4 bước (`Maker -> Checker -> HR -> Giám đốc`), ký số lệnh chi, đối soát giao dịch ngân hàng bất đồng bộ và khóa kỳ công kèm kiểm soát chứng từ điều chỉnh.

---

## 🔥 Tính Năng Nổi Bật

### 1. 📷 Điểm Danh Sinh Trắc Học AI & GPS Geofencing
- **Check-in / Check-out đa ca:** Tự động nhận diện ca làm việc khả dụng trong ngày hoặc đang trong ca (ca thường, ca đêm xuyên ngày, ca gãy) và xác định trạng thái vào/ra ca.
- **Xác thực 2 lớp (Khuôn mặt + Vị trí):** Kiểm tra bán kính GPS / dải IP / cấu hình xác minh theo từng chi nhánh; đối chiếu vector 128D, chống che mặt và chống giả mạo ảnh/màn hình.
- **Xử lý bất đồng bộ & Hàng đợi duyệt thủ công:** Ảnh điểm danh được đẩy lên MinIO và xử lý qua RabbitMQ (`ai-verify-worker`); hỗ trợ chấm công từ xa chờ quản lý duyệt và hàng đợi xử lý lại/duyệt thủ công khi AI bận hoặc lỗi.

### 2. ⏰ Quản Lý Ca Làm Việc, Lịch Phân Ca & Kỳ Công
- **Phân ca & Định biên phòng ban:** Thiết lập khung ca chuẩn, giờ nghỉ giữa ca, định biên tối đa theo phòng ban; quản lý ngày lễ (`public-holidays`) và ngày làm việc/làm bù (`working-day-overrides`).
- **Tự động chốt công (`AttendanceScheduler`):** Quét chốt công cuối ngày, tự động đánh dấu vắng mặt / quên check-out (`FORGOT_CHECKOUT`), quét bù các ca quên check-out khi khởi động backend và hỗ trợ quản lý chốt ra ca thủ công có lý do.
- **Xác nhận & Khóa kỳ công:** Tổng hợp bảng công chi tiết theo nhân viên & ngày; luồng xác nhận bảng công cấp phòng ban (`TimesheetDeptConfirmation`), HR trả lại/khóa kỳ công toàn công ty, và tiếp nhận đơn muộn mở điều chỉnh kỳ công.

### 3. 📝 Đơn Từ, Phép Năm & Thông Báo Thời Gian Thực
- **Luồng xin nghỉ phép thống nhất:** Tự động tính và phân bổ ngày trừ quỹ phép năm và ngày vượt quỹ không hưởng lương trong cùng một đơn; khởi tạo phép năm tự động khi tiếp nhận nhân viên và reset định kỳ hằng năm.
- **Đầy đủ loại đơn nghiệp vụ:** Đơn xin nghỉ phép, Đăng ký làm thêm giờ (OT), Giải trình chấm công, và Đổi ca (có bước xác nhận từ đồng nghiệp trước khi trình Trưởng phòng).
- **Chống tự duyệt & Real-time Notification:** Chặn tự duyệt đơn cá nhân, hỗ trợ duyệt vượt cấp (Giám đốc) và đẩy thông báo tức thời qua WebSocket STOMP.

### 4. 💰 Tiền Lương, Chế Độ, Lệnh Chi & Kỳ Điều Chỉnh Lương
- **Chính sách & Chế độ có hiệu lực:** Quản lý hợp đồng lương theo phiên bản, khung lương tham chiếu/phụ cấp theo vai trò, hệ số OT, lương tối thiểu vùng và đăng ký bảo hiểm.
- **Quy trình tính lương 4 bước:** Khởi tạo & tính lương (`Maker`) -> Kiểm tra chéo độc lập (`Checker`) -> Xác nhận vòng Nhân sự (`HR`) -> Giám đốc phê duyệt; hỗ trợ tạm ứng lương (`salary-advances`).
- **Lệnh chi & Đối soát ngân hàng bất đồng bộ:** Ký duyệt điện tử lệnh chi (`digital-signature`), xuất tệp ủy nhiệm chi (UNC), đẩy yêu cầu chuyển khoản qua RabbitMQ tới `bank-sim-worker` ký phản hồi bằng khóa RSA để đối soát tự động hoặc tải tệp đối soát đối chiếu.
- **Kỳ điều chỉnh lương sau kỳ:** Xử lý chênh lệch có chứng cứ (hủy đơn đã duyệt, hoàn ứng...) mà không sửa dữ liệu kỳ lương gốc; hỗ trợ lập khoản chi bổ sung hoặc thu hồi có xác minh chứng từ.

### 5. 🤖 Trợ Lý Ảo AI (Chatbot RAG & Tác Vụ Nghiệp Vụ)
- **Hỏi đáp quy chế (RAG):** Tự động phân mảnh và nhúng văn bản quy chế nội bộ bằng `fastembed` (`ONNX`) lưu trữ tách bạch với thông báo chung, hỗ trợ trích dẫn đúng phạm vi quyền xem.
- **Tra cứu dữ liệu đa điều kiện:** Tra cứu công, phép năm, lịch làm việc, bảng lương, thông tin phòng ban theo đúng quyền hạn (`DataScope`).
- **6 tác vụ thực thi thật & Hộp thư Handoff:** Tạo dự thảo xác nhận trực tiếp cho Xin nghỉ phép, Đăng ký OT, Đổi ca, Giải trình công, Tạm ứng lương và Cập nhật hồ sơ cá nhân; tích hợp hộp thư chuyển tiếp yêu cầu hỗ trợ trung gian (`Chatbot Handoff`) cập nhật realtime qua STOMP.

### 6. 🛡️ Phân Quyền Đa Lớp, Tách Bạch Nhiệm Vụ (SoD) & Quản Trị Hệ Thống
- **Phân quyền kết hợp Vai trò – Miền – Phạm vi:** Quản lý `SystemRole`, `Permission`, miền phòng ban (`DomainPermission`) và `PermissionGrant` theo nhân sự/chi nhánh/phòng ban.
- **Phân tầng cấu hình:** Tách bạch bí mật triển khai (`.env`), cấu hình tĩnh (`application.yml`, `ai-service/config.json`), siêu dữ liệu hệ thống (`system_metadata`) và cấu hình động (`system_configs`, ví dụ bật/tắt `gps_check_required`).
- **Giám sát & Kiểm toán:** Bảng điều khiển kiểm tra trạng thái dịch vụ (`/api/v1/system/monitoring`), quản lý khóa ký số, xuất báo cáo Excel/PDF và lưu vết `AuditLog` toàn hệ thống.

---

## 🏗️ Kiến Trúc Hệ Thống & Công Nghệ

```mermaid
graph TD
    User([Người dùng / Trình duyệt]) -->|HTTP / WebSocket STOMP| Frontend[Frontend - React / Vite / Nginx :5173]
    Frontend -->|REST API /api/v1 & WS /ws| Backend[Core Backend - Spring Boot :8080]

    Backend -->|JPA / Flyway| MySQL[(MySQL 8.0 :3306)]
    Backend -->|Upload / Download Ảnh & Tệp| MinIO[(MinIO Storage :9000/:9001)]
    Backend -->|REST API + X-API-Key| AIService[AI Service - Flask / Gunicorn :5000]
    Backend -->|Publish / Consume| RabbitMQ[(RabbitMQ :5672/:15672)]
    Backend -->|SMTP Mail| Mail[SMTP Mail Server]
    Backend -->|Optional API| LLM[Gemini / OpenAI / Anthropic]

    RabbitMQ -->|Verify Face Queue| AIWorker[AI Verify Worker - Python]
    AIWorker -->|Read/Write MinIO| MinIO
    AIWorker -->|Result Queue| RabbitMQ

    RabbitMQ -->|Transfer Request Queue| BankWorker[Bank Sim Worker - Node.js]
    BankWorker -->|Signed Reconciliation Result| RabbitMQ
```

### Stack Công Nghệ

| Thành phần | Công nghệ sử dụng |
| :--- | :--- |
| **Core Backend** | Java 21, Spring Boot 3.2.5, Spring Security (JWT `jjwt 0.11.5`), Spring Data JPA, Flyway, Spring WebSocket (STOMP), Spring AMQP (RabbitMQ), Spring Mail, Apache POI `5.2.3`, Apache PDFBox `3.0.2`, MinIO SDK, Cloudinary SDK, Lombok |
| **Frontend** | React 19, Vite 8, Ant Design 6 (`antd`), Tailwind CSS 4, React Router 7, Axios, `@stomp/stompjs`, SockJS, Chart.js, Leaflet, Lucide React, Oxlint |
| **AI Service & Worker** | Python 3.11, Flask 3.0, Gunicorn, `face_recognition 1.3.0` (`dlib`), `onnxruntime`, `fastembed 0.4.2`, `scikit-learn`, `scipy`, NumPy, Pillow, `pika` (RabbitMQ), `minio` |
| **Bank Sim Worker** | Node.js, `amqplib` (giả lập đối soát lệnh chi ngân hàng ký số RSA qua RabbitMQ) |
| **Hạ tầng & Cơ sở dữ liệu** | MySQL 8.0, MinIO (`pgsty/minio`), RabbitMQ 3.13 Management, Docker & Docker Compose, Ngrok (tùy chọn) |

---

## 📂 Cấu Trúc Thư Mục

```text
DATT_HeThongDiemDanh-verify_face/
├── core-backend/                      # Backend nghiệp vụ chính (Java 21 + Spring Boot 3.2.5)
│   ├── src/main/java/com/attendance/
│   │   ├── config/                    # Security, WebSocket, RabbitMQ, MinIO, Seed data
│   │   ├── enums/                     # Các Enum nghiệp vụ dùng chung
│   │   ├── exception/                 # Xử lý ngoại lệ tập trung
│   │   ├── security/                  # JWT Filter, Auth context, RBAC enforcement
│   │   └── module/                    # Kiến trúc modular theo 8 miền nghiệp vụ:
│   │       ├── adjustment/            # Kỳ điều chỉnh lương & đơn muộn sau kỳ công
│   │       ├── attendance/            # Chấm công, geofencing, hàng đợi xác thực AI, kỳ công
│   │       ├── auth/                  # Xác thực, hồ sơ, chi nhánh, phòng ban, chức danh, RBAC
│   │       ├── chatbot/               # Trợ lý ảo RAG, action engine & handoff realtime
│   │       ├── leave/                 # Nghỉ phép, quỹ phép năm, ngày lễ & làm bù
│   │       ├── payroll/               # Chế độ lương, tính lương 4 bước, tạm ứng, lệnh chi & đối soát
│   │       ├── schedule/              # Ca làm việc, phân ca, định biên & đổi ca
│   │       └── system/                # Quy chế, cấu hình động, metadata, ký số, báo cáo, giám sát
│   ├── src/main/resources/
│   │   ├── application.yml            # Static Config kỹ thuật cho Backend
│   │   └── db/migration/              # Flyway SQL migrations
│   ├── Dockerfile
│   ├── pom.xml
│   └── CHANGELOG.md
│
├── frontend/                          # Giao diện người dùng SPA (React 19 + Vite + Ant Design)
│   ├── src/                           # api, components, config (roleUiMap), context, layouts, pages, utils
│   ├── Dockerfile & nginx.conf
│   ├── package.json
│   └── CHANGELOG.md
│
├── ai-service/                        # Dịch vụ AI nhận diện khuôn mặt, liveness & text embedding
│   ├── app.py                         # Flask API (/api/v1/* & /embed)
│   ├── worker.py                      # RabbitMQ consumer xử lý xác minh khuôn mặt bất đồng bộ
│   ├── verify_pipeline.py             # Pipeline detector, embedder, liveness, occlusion
│   ├── text_embedder.py               # ONNX text embedding cho Chatbot RAG
│   ├── config.json & config.py        # Static config & hằng số cho AI Service
│   ├── models/                        # Mô hình phục vụ suy luận
│   ├── Dockerfile & requirements.txt
│   └── CHANGELOG.md
│
├── bank-sim-worker/                   # Worker giả lập ngân hàng xử lý lô chi lương qua RabbitMQ
│   ├── worker.js
│   ├── package.json
│   └── Dockerfile
│
├── docs/                              # Tài liệu kiến trúc, ADR, database, edge cases, face verification
├── memory/                            # Ghi chép quyết định thiết kế, ràng buộc & quy tắc repository
├── bao-cao-do-an/                     # Tài liệu phân tích thiết kế, biểu đồ UML & báo cáo đồ án
├── scripts/ & tests/                  # Kịch bản kiểm thử, đối chiếu dữ liệu & công cụ vận hành
├── docker-compose.yml                 # Điều phối toàn bộ 8 service Docker
├── .env.example                       # Mẫu biến môi trường (chỉ chứa Secrets, Credentials & URL)
├── openapi.yaml & openapi.json        # OpenAPI contract của hệ thống
├── AGENTS.md & GLOSSARY.md            # Quy tắc làm việc & từ điển thuật ngữ miền
└── CHANGELOG.md                       # Nhật ký thay đổi chung toàn dự án
```

---

## 🚀 Hướng Dẫn Cài Đặt & Khởi Chạy

### Yêu cầu tiên quyết
- **Cách 1 (Khuyên dùng):** **Docker** và **Docker Compose** (có quyền kết nối mạng ở lần build đầu để tải image và gói phụ thuộc).
- **Cách 2 (Chạy trực tiếp trên máy):**
  - **JDK 21** & **Maven 3.9+**
  - **Node.js 20+** & `npm`
  - **Python 3.10 hoặc 3.11** (cần CMake / C++ Build Tools nếu cài `dlib` từ nguồn)
  - **MySQL 8.0**, **RabbitMQ 3.13+**, và **MinIO**

---

### Cách 1: Khởi chạy bằng Docker Compose (Khuyên dùng)

1. **Tạo tệp `.env` từ mẫu cấu hình:**
   ```bash
   cp .env.example .env
   ```
   Mở `.env` và điền đầy đủ giá trị cho các biến bắt buộc (`JWT_SECRET`, `AI_SERVICE_API_KEY`, `MYSQL_ROOT_PASSWORD`, `SPRING_DATASOURCE_PASSWORD`, `MINIO_ROOT_PASSWORD`, `MINIO_SECRET_KEY`, `RABBITMQ_PASS`, `SEED_ADMIN_PASSWORD`, cùng thông tin SMTP/LLM/Ngrok nếu sử dụng).

2. **Build và khởi động toàn bộ hệ thống:**
   ```bash
   docker compose up --build -d
   ```
   Các container sẽ khởi động theo thứ tự phụ thuộc: `attendance-db` (MySQL), `attendance-minio`, `attendance-rabbitmq`, `attendance-ai-service`, `attendance-ai-verify-worker`, `attendance-bank-sim-worker`, `attendance-core-backend`, `attendance-frontend` (và `attendance-ngrok` nếu cấu hình token).

3. **Truy cập các dịch vụ sau khi khởi động:**
   - **Giao diện web (Frontend):** `http://localhost:5173`
   - **Core Backend API:** `http://localhost:8080`
   - **AI Service Health Check:** `http://localhost:5000/embed/health`
   - **MinIO Console:** `http://localhost:9001`
   - **RabbitMQ Management UI:** `http://localhost:15672`

---

### Cách 2: Khởi chạy thủ công trên môi trường Local

1. **Khởi chạy hạ tầng phụ trợ (MySQL, MinIO, RabbitMQ):**  
   Có thể bật nhanh 3 dịch vụ hạ tầng bằng Docker rồi chạy code ứng dụng trực tiếp trên máy:
   ```bash
   docker compose up -d db minio rabbitmq
   ```

2. **Chạy AI Service & AI Verify Worker (`ai-service/`):**
   ```bash
   cd ai-service
   python -m venv .venv
   # Windows PowerShell: .venv\Scripts\Activate.ps1
   # Linux/macOS: source .venv/bin/activate
   pip install -r requirements.txt
   python app.py
   ```
   *(Mở thêm terminal thứ 2 trong `ai-service` và kích hoạt `.venv`, chạy `python worker.py` nếu bật xác minh bất đồng bộ qua RabbitMQ).*

3. **Chạy Core Backend (`core-backend/`):**
   ```bash
   cd core-backend
   mvn spring-boot:run
   ```

4. **Chạy Frontend (`frontend/`):**
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
   Mở trình duyệt tại `http://localhost:5173`.

5. **Chạy Bank Sim Worker (`bank-sim-worker/`, tùy chọn cho luồng đối soát ngân hàng tự động):**
   ```bash
   cd bank-sim-worker
   npm install
   npm start
   ```

---

## 🔑 Tài Khoản Quản Trị Khởi Tạo

Khi backend khởi chạy lần đầu và bật cấu hình khởi tạo dữ liệu quản trị (`SEED_ADMIN_ENABLED`), hệ thống tạo tài khoản Quản trị viên từ biến môi trường trong `.env`:
- **Email:** giá trị của `SEED_ADMIN_EMAIL` (mặc định trong [.env.example](.env.example): `admin@congty.com`)
- **Mật khẩu:** giá trị bạn tự cấu hình tại `SEED_ADMIN_PASSWORD` trong `.env` (Compose không đặt mật khẩu mặc định trong mã nguồn).
- **Lưu ý bảo mật:** Đối với tài khoản quản trị hoặc nhân sự cấp phát mới, đổi mật khẩu ngay sau lần đăng nhập đầu tiên theo chính sách bảo mật của hệ thống.

---

## 📡 Danh Sách Nhóm Endpoint API Chính

Toàn bộ đặc tả chi tiết (schema, request/response, mã lỗi) được đồng bộ trong [openapi.yaml](openapi.yaml) và [openapi.json](openapi.json).

### Core Backend (`http://localhost:8080/api/v1`)
- **Xác thực, Tổ chức & Phân quyền:** `/auth`, `/profile`, `/admin`, `/admin/verification-jobs`, `/branches`, `/departments`, `/job-titles`, `/organization`, `/rbac` (`/api/v1/roles`, `/api/v1/permissions`, ...)
- **Chấm công & Kỳ công:** `/attendance` (check-in/out khuôn mặt, kiểm tra trạng thái ca, chấm công từ xa), `/corrections` (giải trình công), `/timesheets` (bảng công kỳ, xác nhận phòng ban, khóa/mở kỳ công), `/timesheets/late-requests` (tiếp nhận đơn muộn sau kỳ)
- **Ca làm việc & Lịch nghỉ:** `/shifts`, `/schedules`, `/shift-requests` (đổi ca), `/leaves`, `/leave-types`, `/public-holidays`, `/working-day-overrides`
- **Tiền lương, Chế độ & Thanh toán:** `/compensation` (khung lương, phụ cấp, OT, bảo hiểm), `/salary-advances` (tạm ứng), `/payroll/workflow` (tính lương, thẩm tra, xác nhận HR, duyệt), `/disbursements` (lệnh chi & đối soát ngân hàng), `/payroll/adjustments`, `/payroll/adjustment-settlements`, `/digital-signature`
- **Quy chế, Trợ lý ảo & Hệ thống:** `/policies`, `/chatbot` (hỏi đáp RAG & tra cứu), `/chatbot/actions` (6 tác vụ thực thi), `/chatbot/handoffs` (hỗ trợ trung gian), `/reports` (báo cáo & xuất Excel/PDF), `/system-configs`, `/metadata`, `/system/monitoring`

### AI Service (`http://localhost:5000`)
- `POST /api/v1/extract-face` — Trích xuất vector 128D và ảnh khuôn mặt từ tệp đăng ký (Header: `X-API-Key`).
- `POST /api/v1/verify-face` — So sánh ảnh camera với vector 128D đã đăng ký.
- `POST /api/v1/liveness` & `POST /api/v1/verify` / `POST /api/v1/verify-batch` — Kiểm tra chống giả mạo, che khuất và xác minh tổng hợp.
- `POST /embed` & `GET /embed/health` — Sinh vector nhúng văn bản ONNX và kiểm tra trạng thái sẵn sàng của AI Service.

---

## ⚙️ Phân Tầng Cấu Hình & Biến Môi Trường (`.env`)

Hệ thống áp dụng mô hình **3 tầng cấu hình** để tránh trộn lẫn bí mật với tham số nghiệp vụ:
1. **`.env` (Secrets, Credentials & External URLs):** Chỉ lưu thông tin nhạy cảm và địa chỉ truy cập theo môi trường triển khai (xem [.env.example](.env.example)).
2. **Static Config trong mã nguồn:** Tham số kỹ thuật cố định đặt tại [core-backend/src/main/resources/application.yml](core-backend/src/main/resources/application.yml) và [ai-service/config.json](ai-service/config.json).
3. **Dynamic Config trong MySQL:** Tham số vận hành cho phép quản trị viên thay đổi trực tiếp trên giao diện (như `gps_check_required`) lưu tại bảng `system_configs` (`/api/v1/system-configs`).

| Nhóm biến (`.env`) | Tên biến chính | Ý nghĩa |
| :--- | :--- | :--- |
| **URL ngoài** | `APP_BASE_URL`, `ATTENDANCE_APP_BASE_URL`, `MINIO_EXTERNAL_ENDPOINT` | Địa chỉ truy cập Backend, Frontend (CORS) và MinIO từ trình duyệt |
| **Bảo mật nội bộ** | `JWT_SECRET`, `AI_SERVICE_API_KEY` | Khóa ký JWT (>= 32 ký tự) và khóa xác thực gọi sang AI Service |
| **Cơ sở dữ liệu** | `MYSQL_ROOT_PASSWORD`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Thông tin kết nối MySQL 8.0 |
| **MinIO & RabbitMQ** | `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, `RABBITMQ_USER`, `RABBITMQ_PASS` | Credential lưu trữ đối tượng và hàng đợi thông điệp |
| **Email & Seed Admin** | `MAIL_USERNAME`, `MAIL_PASSWORD`, `SEED_ADMIN_EMAIL`, `SEED_ADMIN_PASSWORD` | Tài khoản SMTP gửi thông báo và tài khoản Quản trị khởi tạo |
| **AI Chatbot & Tùy chọn** | `GEMINI_API_KEY`, `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `NGROK_AUTHTOKEN`, `CLOUDINARY_URL` | API Key LLM (chỉ điền nhà cung cấp sử dụng) và tích hợp tùy chọn |

---

## 🧪 Kiểm Thử & Tài Liệu Tham Khảo

### Lệnh kiểm thử nhanh
- **Core Backend:**
  ```bash
  cd core-backend
  mvn clean test
  ```
- **Frontend (Lint & Build):**
  ```bash
  cd frontend
  npm run lint
  npm run build
  ```

### Tài liệu nội bộ liên quan
- Hợp đồng API OpenAPI: [openapi.yaml](openapi.yaml) · [openapi.json](openapi.json)
- Quy tắc làm việc & từ điển miền: [AGENTS.md](AGENTS.md) · [GLOSSARY.md](GLOSSARY.md)
- Bộ nhớ quyết định & quy tắc đồng bộ repo: [memory/README.md](memory/README.md) · [memory/repository-publishing.md](memory/repository-publishing.md)
- Tài liệu xác minh khuôn mặt AI: [docs/face-verification-memory.md](docs/face-verification-memory.md)
- Nhật ký thay đổi: [CHANGELOG.md](CHANGELOG.md) · [core-backend/CHANGELOG.md](core-backend/CHANGELOG.md) · [frontend/CHANGELOG.md](frontend/CHANGELOG.md) · [ai-service/CHANGELOG.md](ai-service/CHANGELOG.md)
