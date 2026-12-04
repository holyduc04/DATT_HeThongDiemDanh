# 🏢 Hệ Thống Chấm Công Thông Minh & Tính Lương Tự Động (Smart Attendance & Payroll System)

> **Dự án Đồ án Tốt nghiệp / MVP Enterprise Management System**  
> Hệ thống quản lý điểm danh đa phương thức tích hợp nhận diện khuôn mặt bằng AI (**Computer Vision**), xác thực vị trí **GPS Geofencing**, quản lý ca làm việc linh hoạt, duyệt đơn từ xa và tính toán bảng lương tự động cho doanh nghiệp.

---

## 📌 Bảng Mục Lục

**Khi đồng bộ/chạy trên máy khác:** tạo `.env` từ `.env.example` và tự cấu hình credential; `SEED_ADMIN_PASSWORD` không có mật khẩu mặc định trong Compose. Các script kiểm thử cần biến `ATTENDANCE_AUDIT_PASSWORD` được export trong shell và không tự đọc `.env`. Backup database, môi trường `.venv`, cấu hình Docker override của máy hiện tại và bằng chứng kiểm thử thô được giữ cục bộ, không nằm trong source Git. Xem [quy tắc đồng bộ repository](memory/repository-publishing.md).

- [Giới Thiệu](#-giới-thiệu)
- [Tính Năng Nổi Bật](#-tính-năng-nổi-bật)
- [Kiến Trúc Hệ Thống & Công Nghệ](#-kiến-trúc-hệ-thống--công-nghệ)
- [Cấu Trúc Thư Mục](#-cấu-trúc-thư-mục)
- [Hướng Dẫn Cài Đặt & Khởi Chạy](#-hướng-dẫn-cài-đặt--khởi-chạy)
  - [Cách 1: Khởi chạy bằng Docker Compose (Khuyên dùng)](#cách-1-khởi-chạy-bằng-docker-compose-khuyên-dùng)
  - [Cách 2: Khởi chạy thủ công trên môi trường Local](#cách-2-khởi-chạy-thủ-công-trên-môi-trường-local)
- [Tài Khoản Khởi Tạo Mặc Định](#-tài-khoản-khởi-tạo-mặc-định-seed-data)
- [Danh Sách Các Endpoint API Chính](#-danh-sách-các-endpoint-api-chính)
- [Cấu Hình Biến Môi Trường (.env)](#-cấu-hình-biến-môi-trường-env)
- [Tài Liệu Tham Khảo Khác](#-tài-liệu-tham-khảo-khác)

---

## 📖 Giới Thiệu

Hệ thống được phát triển nhằm giải quyết bài toán quản lý nhân sự và chấm công hiện đại cho các doanh nghiệp, cơ quan hoặc tổ chức. Hệ thống khắc phục tình trạng điểm danh hộ, gian lận vị trí và tự động hóa toàn bộ quy trình từ chốt công đến tính lương cuối tháng.

### 🌟 Điểm nổi bật kỹ thuật:
- **Kiến trúc Microservices rời:** Tách biệt giữa dịch vụ xử lý nghiệp vụ kinh doanh chính (Spring Boot Backend) và dịch vụ xử lý trí tuệ nhân tạo (Flask AI Service).
- **Điểm danh sinh trắc học 2 lớp:** Xác thực khuôn mặt qua vector 128 chiều (128D Face Embeddings) kết hợp kiểm tra bán kính tọa độ GPS.
- **Tự động hóa theo lịch trình (Cron Jobs):** Chốt công tự động vào 23:00 hằng ngày, tự ghi nhận vắng mặt / quên check-out và gửi mail cảnh báo tới nhân viên.
- **Giao diện đa nền tảng (PWA):** Tương thích hoàn hảo trên cả máy tính bàn và thiết bị di động (hỗ trợ camera quét khuôn mặt và GPS vị trí).

---

## 🔥 Tính Năng Nổi Bật

### 1. 📷 Điểm Danh Sinh Trắc Học & Địa Lý (AI Face & GPS Geofencing)
- **Check-in / Check-out khuôn mặt:** Nhận diện khuôn mặt từ camera thiết bị, so sánh độ tương đồng khoảng cách Euclidean với ảnh đăng ký ban đầu.
- **Hàng rào địa lý GPS:** Chỉ cho phép điểm danh khi thiết bị nằm trong bán kính quy định xung quanh tọa độ cơ quan/công ty.
- **Chống gian lận:** Chụp ảnh khoảnh khắc (snapshot) lưu lại thời điểm điểm danh để Admin/Manager đối soát.

### 2. ⏰ Quản Lý Ca Làm Việc & Ca Đêm (Shift Management)
- Phân ca linh hoạt cho từng nhân viên hoặc phòng ban.
- Hỗ trợ ca làm bình thường và **ca đêm xuyên ngày** (ví dụ: ca từ 22:00 hôm trước đến 06:00 sáng hôm sau).
- Tự động nhận diện và gắn nhãn trạng thái: `ON_TIME` (Đúng giờ), `LATE` (Đi trễ), `EARLY_LEAVE` (Về sớm), `OUT_TIME` (Ngoài giờ ca).

### 3. 📝 Quản Lý Đơn Từ & Duyệt Đơn Trực Tuyến (Workflow & Approval)
- **Đơn làm việc từ xa (Remote Work):** Gửi yêu cầu làm từ xa kèm lý do, chờ Quản lý/Admin duyệt.
- **Đơn nghỉ phép (Leave Requests):** Quản lý quỹ phép năm, tự động trừ số ngày phép sau khi duyệt.
- **Tăng ca (Overtime - OT):** Đăng ký ca tăng ca để tính công chuẩn xác.
- **Giải trình điểm danh (Attendance Correction):** Gửi yêu cầu điều chỉnh lại giờ check-in/out khi xảy ra sự cố kỹ thuật.
- **Real-time Push Notifications:** Sử dụng **WebSocket (STOMP)** để phát thông báo tới Manager ngay khi có đơn từ mới.

### 4. ⚙️ Chốt Công Tự Động & Gửi Email (Automated Scheduler)
- Chạy tác vụ tự động lúc **23:00 hàng ngày**:
  - Ghi nhận trạng thái `VẮNG MẶT` cho nhân viên không có lịch check-in trong ngày làm việc.
  - Ghi nhận trạng thái `QUÊN CHECK-OUT` cho nhân viên mở ca nhưng quên check-out.
  - Gửi email thông báo tự động (qua SMTP Gmail) tới từng nhân viên vi phạm.

### 5. 📊 Bảng Lương & Báo Cáo Xuất Excel (Payroll & Reporting)
- Tự động tổng hợp số giờ làm thực tế, tính công, phạt trễ/về sớm, cộng giờ OT.
- **Xuất báo cáo Excel (Apache POI):** Báo cáo điểm danh chi tiết theo khoảng thời gian, phòng ban và Bảng lương định kỳ hàng tháng.

### 6. 🛡️ Phân Quyền & Bảo Mật (RBAC & Audit Trail)
- **3 vai trò người dùng:** `ROLE_ADMIN` (Quản trị hệ thống), `ROLE_MANAGER` (Quản lý phòng ban), `ROLE_EMPLOYEE` (Nhân viên).
- **Bảo mật JWT:** Mã hóa token xác thực người dùng cho tất cả các request.
- **Audit Logging:** Lưu vết nhật ký chi tiết đối với các hành động chỉnh sửa điểm danh, duyệt đơn, sửa thông tin hệ thống.

---

## 🏗️ Kiến Trúc Hệ Thống & Công Nghệ

```mermaid
graph TD
    User([Người dùng / Trình duyệt PWA]) -->|HTTP / JWT / WebRTC| SpringBoot[Core Backend - Spring Boot 8080]
    User -->|WebSocket STOMP| SpringBoot
    SpringBoot -->|REST API + X-API-Key| FlaskAI[AI Face Service - Flask 5000]
    SpringBoot -->|JPA / Hibernate| MySQL[(MySQL Database 3306)]
    SpringBoot -->|SMTP Mail| Gmail[Google SMTP Mail Server]
    FlaskAI -->|Dlib / FaceRecognition| FaceModel[128D Face Encodings]
```

### Stack Công Nghệ

| Thành phần | Công nghệ sử dụng |
| :--- | :--- |
| **Core Backend** | Java 25 LTS, Spring Boot 3.x, Spring Security (JWT), Spring Data JPA, Spring WebSocket, Lombok, Apache POI |
| **AI Microservice** | Python 3.10, Flask, `dlib`, `face_recognition`, OpenCV, NumPy, Pillow |
| **Database** | MySQL 8.0 |
| **Frontend** | HTML5, CSS3, JavaScript (Vanilla JS), WebRTC Camera API, HTML5 Geolocation API, Service Worker (PWA) |
| **DevOps / Infra** | Docker, Docker Compose, Cloudinary / Local File Storage, Git |

---

## 📂 Cấu Trúc Thư Mục

```text
Attendance-System-MVP/
├── ai-face-service/               # Microservice xử lý AI nhận diện khuôn mặt (Python Flask)
│   ├── app.py                     # Mã nguồn Flask API (Trích xuất & Verify 128D encodings)
│   ├── Dockerfile                 # Dockerfile xây dựng container Python AI
│   └── requirements.txt           # Thư viện Python (flask, face_recognition, numpy, PIL)
│
├── core-backend/                  # Backend xử lý nghiệp vụ chính (Java Spring Boot)
│   ├── src/main/java/com/attendance/
│   │   ├── config/                # Cấu hình Security, WebSocket, Seed data, Cloudinary
│   │   ├── controller/            # REST Controllers (Auth, Checkin, Leave, Report, Admin,...)
│   │   ├── dto/                   # Data Transfer Objects
│   │   ├── model/                 # Entity JPA (User, Attendance, Shift, LeaveRequest, AuditLog)
│   │   ├── repository/            # Spring Data JPA Repositories
│   │   ├── scheduler/             # Cron Job chốt công tự động 23:00 (AttendanceScheduler)
│   │   ├── security/              # JWT Filters & Utilities
│   │   └── service/               # Logic nghiệp vụ (Attendance, Report, Email, FaceAiClient,...)
│   ├── src/main/resources/
│   │   ├── static/                # Giao diện Frontend HTML/JS/CSS (Dashboard, Admin, PWA Manifest)
│   │   └── application.yml        # Cấu hình Spring Boot
│   ├── Dockerfile                 # Dockerfile xây dựng container Spring Boot
│   └── pom.xml                    # File quản lý phụ thuộc Maven
│
├── .env.example                   # Mẫu cấu hình biến môi trường
├── docker-compose.yml             # Cấu hình điều phối Container (Backend, AI Service, MySQL)
├── DOCKER.md                      # Hướng dẫn chi tiết triển khai bằng Docker
└── README.md                      # Tài liệu hướng dẫn dự án
```

---

## 🚀 Hướng Dẫn Cài Đặt & Khởi Chạy

### Yêu cầu tiên quyết
- **Docker** và **Docker Compose** (Dành cho Cách 1)
- Hoặc nếu chạy thủ công (Cách 2):
  - **JDK 17** trở lên & Maven
  - **Python 3.10** (đã cài CMake / Visual C++ Build Tools để build `dlib`)
  - **MySQL Server 8.0**

---

### Cách 1: Khởi chạy bằng Docker Compose (Khuyên dùng)

1. **Sao chép file cấu hình môi trường:**
   ```bash
   cp .env.example .env
   ```
   *(Bạn có thể tùy chỉnh lại mật khẩu MySQL, JWT Secret hoặc API Key trong file `.env` nếu cần)*.

2. **Khởi động hệ thống:**
   ```bash
   docker compose up --build -d
   ```
   *(Toàn bộ các dịch vụ gồm MySQL DB, Backend, AI Face Service, Frontend và ngrok sẽ tự động khởi động)*.

3. **Truy cập ứng dụng:**
   - Đăng nhập hệ thống: `http://localhost:8080/login.html`
   - Kiểm tra AI Service: `http://localhost:5000/`

---

### Cách 2: Khởi chạy thủ công trên môi trường Local

#### Bước 1: Khởi chạy MySQL Database
- Tạo database mới tên `attendance_sys` trên MySQL Local (Port 3306).

#### Bước 2: Khởi chạy AI Face Service (Python)
```bash
cd ai-face-service

# Tạo môi trường ảo Python
python -m venv .venv
# On Windows:
.venv\Scripts\activate
# On Linux/macOS:
source .venv/bin/activate

# Cài đặt các thư viện cần thiết
pip install -r requirements.txt

# Khởi chạy Flask Service (Port 5000)
python app.py
```

#### Bước 3: Khởi chạy Core Backend (Spring Boot)
```bash
cd core-backend

# Biên dịch và chạy ứng dụng Spring Boot (Port 8080)
mvn spring-boot:run
```

---

## 🔑 Tài Khoản Khởi Tạo Mặc Định (Seed Data)

Khi ứng dụng khởi chạy lần đầu tiên, hệ thống sẽ tự động khởi tạo tài khoản Quản trị viên (nếu biến `SEED_ADMIN_ENABLED=true`):
- **Email:** `admin@congty.com`
- **Mật khẩu:** `admin123` (hoặc mật khẩu quy định tại biến `SEED_ADMIN_PASSWORD` trong `.env`)
- **Vai trò:** `ROLE_ADMIN`

---

## 📡 Danh Sách Các Endpoint API Chính

### 1. Xử Lý Điểm Danh (`/api/v1/attendance`)
- `POST /face-check-in`: Điểm danh Check-in bằng khuôn mặt + vị trí GPS.
- `POST /face-check-out`: Điểm danh Check-out kết thúc ca làm.
- `GET /check-status`: Lấy trạng thái điểm danh hiện tại của nhân viên trong ngày.
- `POST /remote-check-in`: Gửi đơn yêu cầu làm việc từ xa.
- `POST /approve-remote/{id}`: Duyệt / Từ chối đơn làm việc từ xa (Manager/Admin).

### 2. Quản Lý Đơn Từ & Giải Trình (`/api/v1/leaves`, `/api/v1/corrections`)
- `POST /leaves/request`: Tạo mới đơn xin nghỉ phép / OT.
- `GET /leaves/pending`: Lấy danh sách đơn chờ duyệt.
- `POST /leaves/approve/{id}`: Phê duyệt đơn từ.
- `POST /corrections/request`: Yêu cầu giải trình / sửa giờ điểm danh.

### 3. Báo Cáo & Tính Lương (`/api/v1/reports`)
- `GET /reports/download`: Xuất báo cáo điểm danh ra file Excel.
- `GET /reports/payroll`: Lấy danh sách bảng lương chi tiết theo tháng/năm.
- `GET /reports/payroll/export`: Xuất bảng lương chi tiết ra file Excel.

### 4. Dịch Vụ AI Face (`/api/v1/` trên Port 5000)
- `POST /api/v1/extract-face`: Trích xuất vector 128D và ảnh cropped từ file upload (Header: `X-API-Key`).
- `POST /api/v1/verify-face`: So sánh Base64 ảnh camera với vector 128D đã đăng ký.

---

## ⚙️ Cấu Hình Biến Môi Trường (.env)

| Tên biến | Ý nghĩa | Giá trị mặc định |
| :--- | :--- | :--- |
| `JWT_SECRET` | Khóa bí mật dùng cho JWT Token | *Thay đổi ở môi trường thật* |
| `SPRING_DATASOURCE_URL` | Chuỗi kết nối MySQL | `jdbc:mysql://localhost:3306/attendance_sys...` |
| `AI_SERVICE_BASE_URL` | URL kết nối từ Spring Boot sang Flask AI | `http://localhost:5000` |
| `AI_FACE_TOLERANCE` | Ngưỡng khoảng cách khớp khuôn mặt (nhỏ hơn = khắt khe hơn) | `0.45` |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | Tài khoản Gmail gửi email tự động | App Password từ Google Account |

---

## 📚 Tài Liệu Tham Khảo Khác
- Tài liệu chi tiết hướng dẫn triển khai Docker: [DOCKER.md](file:///d:/Attendance-System-MVP/DOCKER.md)

---

> 💡 *Dự án được xây dựng với mục tiêu sẵn sàng làm Đồ án Tốt nghiệp / Sản phẩm MVP quản trị doanh nghiệp thực tế.*
