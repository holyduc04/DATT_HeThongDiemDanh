# KIẾN TRÚC TỔNG THỂ HỆ THỐNG ĐIỂM DANH SINH TRẮC HỌC & TÍNH LƯƠNG DOANH NGHIỆP
## Enterprise Biometric Attendance & Immutable Payroll Architecture (High-Concurrency Ready: 10,000+ Concurrent Users)

---

## 1. TỔNG QUAN KIẾN TRÚC (EXECUTIVE SUMMARY)

Hệ thống được thiết kế theo mô hình **Kiến trúc Phân tầng Hướng Dịch vụ & Hướng Sự kiện (Tiered & Event-Driven Enterprise Architecture)** nhằm giải quyết trọn vẹn 3 mục tiêu cốt lõi:
1. **Tính chính xác & Chống gian lận Sinh trắc học (High-Fidelity AI Biometrics):** Nhận diện khuôn mặt 128-D vector kết hợp thuật toán chống giả mạo thụ động (Passive Anti-Spoofing MiniFASNetV2) và Geofence GPS sai số thực tế.
2. **Tính toàn vẹn & Bất biến trong Quản trị Tài chính (Immutable Payroll & SoD):** Tách bạch vai trò Maker/Checker, khóa sổ bất biến (Milestone 4 Snapshot Engine) bảo vệ dữ liệu kiểm toán.
3. **Khả năng chịu tải cao trong giờ cao điểm (High-Concurrency Scalability):** Sẵn sàng xử lý lưu lượng đỉnh **> 10.000 người dùng đồng thời (Flash Crowd / Peak Load)** khi mở cổng đăng ký ca tuần hoặc điểm danh đầu giờ sáng mà không nghẽn cơ sở dữ liệu.

---

## 2. SƠ ĐỒ KIẾN TRÚC TỔNG QUÁT (SYSTEM ARCHITECTURE DIAGRAM)

```mermaid
graph TB
    %% ==========================================
    %% TẦNG 1: TRUY CẬP & GIAO DIỆN NGƯỜI DÙNG
    %% ==========================================
    subgraph T1["1. CLIENT & PRESENTATION TIER (ĐA THIẾT BỊ)"]
        direction LR
        WebEmp["Cổng Nhân Viên (React 18 / Vite)<br/>• Điểm danh Face AI HUD<br/>• Đăng ký ca tuần & Đơn từ cá nhân"]
        WebAdmin["Cổng Quản Trị & Quản Lý Đơn Vị (React 18 / Vite)<br/>• Xếp ca Onboarding tuần đầu<br/>• Duyệt đơn & Khóa sổ bảng lương"]
        MobileApp["Mobile Client (PWA / Hybrid Mobile)<br/>• GPS Geofence Check-in<br/>• Liveness camera trực tiếp"]
    end

    %% ==========================================
    %% TẦNG 2: BẢO VỆ MẠNG & ĐIỀU PHỐI TẢI
    %% ==========================================
    subgraph T2["2. EDGE, SECURITY & INGRESS TIER"]
        direction TB
        CDN["Cloudflare CDN (Caching 100% Static HTML/CSS/JS Assets)"]
        WAF["WAF & Anti-DDoS (Bảo vệ Layer 7 & Bot Detection)"]
        NginxLB["Nginx Reverse Proxy & Load Balancer<br/>• SSL/TLS Termination<br/>• Rate Limiting & Leaky Bucket Algorithm<br/>• Gzip / Brotli Compression"]
    end

    %% ==========================================
    %% TẦNG 3: CỔNG API & BẢO MẬT XÁC THỰC
    %% ==========================================
    subgraph T3["3. API GATEWAY & CIRCUIT BREAKER TIER"]
        direction TB
        APIGW["API Gateway (Spring Cloud / Envoy Gateway)<br/>• Định tuyến Routing & Reverse Proxy<br/>• Xác thực JWT Stateless (HMAC-SHA256 / RSA)<br/>• Circuit Breaker (Resilience4j Fail-fast & Graceful Degradation)<br/>• CORS & Rate Limit per User Token"]
    end

    %% ==========================================
    %% TẦNG 4: KHỐI DỊCH VỤ XỬ LÝ LÕI (APPLICATION CORE)
    %% ==========================================
    subgraph T4["4. CORE BACKEND CLUSTER (SPRING BOOT 3.2.5 - JAVA 21)"]
        direction TB
        AuthMod["Authentication & RBAC Module<br/>(5 Roles, Quyền SoD Maker/Checker)"]
        ScopeMod["Data Scope Engine<br/>(Row-Level Security: Chi nhánh & Phòng ban)"]
        AttMod["Attendance State Machine Module<br/>(GoF State Pattern: Chặn gian lận API)"]
        SchedMod["Shift & Schedule Lifecycle Engine<br/>(Ca Onboarding & Đăng ký ca tự phục vụ)"]
        PayMod["Payroll Engine & Frozen Lock<br/>(Snapshot Bất biến & Hybrid Reading)"]
    end

    %% ==========================================
    %% TẦNG 5: PHÂN HỆ TRÍ TUỆ NHÂN TẠO (AI BIOMETRICS)
    %% ==========================================
    subgraph T5["5. AI BIOMETRIC SERVICE (FLASK / GUNICORN - PYTHON 3.10)"]
        direction TB
        FaceDetect["Face Detector (RetinaFace / Dlib HOG)"]
        AntiSpoof["Passive Anti-Spoofing (MiniFASNetV2)"]
        FaceExtract["128-D Vector Extraction (Face Recognition)"]
        DistanceMatcher["Euclidean Distance Matcher (&lt; 0.45 Tolerance)"]
    end

    %% ==========================================
    %% TẦNG 6: BỘ ĐỆM TỐC ĐỘ CAO & HÀNG ĐỢI BẤT ĐỒNG BỘ
    %% ==========================================
    subgraph T6["6. IN-MEMORY CACHING & MESSAGE BROKER TIER"]
        direction LR
        RedisCluster[("Redis Cluster (In-Memory)<br/>• Quota Ca (Atomic Counter)<br/>• Distributed Lock (Redisson)<br/>• JWT Blacklist & Active Sessions")]
        KafkaMQ[["Message Broker (Apache Kafka / RabbitMQ)<br/>• Topic: schedule.registration.events<br/>• Topic: attendance.logs.events<br/>• Topic: audit.security.events"]]
    end

    %% ==========================================
    %% TẦNG 7: TẦNG LƯU TRỮ VĨNH VIỄN (PERSISTENCE)
    %% ==========================================
    subgraph T7["7. PERSISTENCE STORAGE & OBJECT STORAGE TIER"]
        direction TB
        DBMaster[("MySQL 8 Primary (Master Node)<br/>• Ghi theo Batch Transaction<br/>• Quản lý Bảng lương & Snapshots bất biến")]
        DBSlave[("MySQL Read Replicas (Slave Nodes)<br/>• Phục vụ 95% truy vấn Đọc, Tra cứu Lịch & KPI")]
        MinIO[("MinIO / AWS S3 Object Storage<br/>• Lưu trữ ảnh gốc Face Check-in/Check-out<br/>• File xuất Excel Bảng lương")]
    end

    %% ==========================================
    %% LUỒNG TƯƠNG TÁC CHÍNH (INTERACTION FLOWS)
    %% ==========================================
    WebEmp -->|HTTPS / WSS| CDN
    WebAdmin -->|HTTPS / WSS| CDN
    MobileApp -->|HTTPS / WSS| CDN
    CDN --> WAF
    WAF --> NginxLB
    NginxLB --> APIGW
    APIGW --> AuthMod
    APIGW --> ScopeMod
    APIGW --> AttMod
    APIGW --> SchedMod
    APIGW --> PayMod

    %% Backend tương tác với AI Biometrics
    AttMod -->|HTTP / gRPC Verify 128-D| FaceDetect
    FaceDetect --> AntiSpoof
    AntiSpoof --> FaceExtract
    FaceExtract --> DistanceMatcher
    DistanceMatcher -.->|Kết quả Match Vector| AttMod

    %% Backend tương tác In-Memory & Message Broker
    SchedMod -->|Kiểm tra Quota ca còn trống 2ms| RedisCluster
    RedisCluster -.->|Xác nhận giữ chỗ Atomic| SchedMod
    SchedMod -->|Đẩy Đơn Đăng Ký Vào Hàng Đợi 5ms| KafkaMQ
    AttMod -->|Log Event Điểm Danh| KafkaMQ

    %% Xử lý ngầm (Consumers) & Ghi Database
    KafkaMQ -->|Batch Consumers ghi gom 500 records| DBMaster
    SchedMod -->|Đọc Danh mục ca| DBSlave
    PayMod -->|Đọc Dữ liệu tính lương| DBSlave
    PayMod -->|Ghi Snapshot Bất biến| DBMaster
    AttMod -->|Đọc Lịch sử chấm công| DBSlave
    DBMaster -.->|Replication Sync| DBSlave

    %% Lưu trữ file và hình ảnh
    AttMod -->|Upload Ảnh Bằng Chứng| MinIO
```

---

## 3. CHI TIẾT CÁC THÀNH PHẦN KIẾN TRÚC (COMPONENTS BREAKDOWN)

### 3.1. Tầng 1: Presentation & Client Tier
- **Frontend Stack:** React 18, Vite 8, Tailwind CSS, Ant Design 5, Lucide Icons, WebRTC Camera Stream.
- **Phân tách giao diện & Data Scope người dùng:**
  - `Cổng Nhân viên (/employee)`: Tự động khóa các route quản trị, tập trung vào đồng hồ thời gian thực, Face Camera HUD (quét laser, bo góc công nghệ), nộp đơn nghỉ/đổi ca và tra cứu phiếu lương cá nhân.
  - `Cổng Quản trị & Điều hành (/admin)`: Phân hóa linh hoạt theo 5 cấp vai trò:
    - **IT Admin (`ROLE_ADMIN`)**: Quản lý tài khoản, hạ tầng chi nhánh, geofence, nhật ký kiểm toán; ẩn 100% bảng lương (SoD).
    - **Ban Lãnh Đạo (`ROLE_EXECUTIVE`)**: Xem báo cáo vĩ mô toàn công ty, phê duyệt tối hậu, khóa sổ bảng lương.
    - **Quản lý Đơn vị (`ROLE_LINE_MANAGER`)**: Quản lý nhân sự phòng ban trực thuộc, xếp ca tuần Onboarding, duyệt đơn nghỉ phép/đổi ca.
    - **Chuyên viên C&B (`ROLE_HR_PAYROLL - Maker`)**: Lập bảng lương, tính toán ngày công động, xuất Excel; ẩn nút khóa sổ.
    - **Kế toán trưởng (`ROLE_HR_PAYROLL - Checker`)**: Đối soát và bấm khóa sổ bất biến (`payroll:lock`).

### 3.2. Tầng 2: Edge & Ingress Security Tier
- **Cloudflare CDN:** Cache toàn bộ file tĩnh (CSS, JS bundle, font Google Inter, logo). Khi 10.000 user tải trang cùng lúc, server ứng dụng **không tốn 1 byte băng thông** phân phối tài nguyên tĩnh.
- **Nginx Reverse Proxy & Load Balancer:**
  - Tiếp nhận kết nối HTTPS port 443, giải mã SSL (SSL Termination).
  - Áp dụng thuật toán **Leaky Bucket Rate Limiting** (`limit_req_zone` 10 req/s, burst 20) để ngăn chặn request spam hoặc bot crawl.

### 3.3. Tầng 3: API Gateway & Circuit Breaker Tier
- **Stateless JWT Verification:** Kiểm tra chữ ký bí mật của token ngay tại cổng Gateway trong thời gian < 1 mili-giây mà không cần gọi vào CSDL.
- **Resilience4j Circuit Breaker:** Cơ chế tự động ngắt mạch bảo vệ hệ thống:
  - Khi tỷ lệ lỗi tăng cao hoặc Database bị quá tải, Gateway tự động trả về phản hồi suy giảm chức năng nhẹ nhàng (Graceful Degradation).
  - Tạm thời khóa các API tốn tài nguyên (như báo cáo thống kê phức tạp, audit log query) để ưu tiên 100% năng lực phục vụ cho luồng đăng ký ca và điểm danh.

### 3.4. Tầng 4: Core Application Tier (Spring Boot 3.2.5 - Java 21)
- **Kiến trúc Clean Architecture / Domain-Driven Design (DDD):**
  - **Data Scope Engine (`DataScopeService`)**: Tự động chèn điều kiện lọc phòng ban/chi nhánh vào câu lệnh SQL (`visibleUserIds()`) dựa trên ngữ cảnh đăng nhập, ngăn chặn hoàn toàn rò rỉ dữ liệu chéo phòng ban.
  - **Attendance State Machine (`com.attendance.statemachine`)**: Triển khai mẫu thiết kế GoF State Pattern với 5 trạng thái (`AwaitingCheckIn`, `InShift`, `ShiftCompleted`, `RemotePending`, `RemoteInShift`). Đặt **State Guard** tại controller chặn 100% hành vi gọi API bất thường (bypassing frontend).
  - **Schedule & Shift Lifecycle Engine**:
    - *Luồng Onboarding*: Trưởng phòng gán trọn gói ca làm việc 5-7 ngày đầu tiên cho nhân sự mới.
    - *Luồng Self-Service*: Nhân viên chủ động nộp đơn đăng ký ca tuần tới $\rightarrow$ Trưởng phòng kiểm duyệt định biên.
  - **Payroll Snapshot Engine (Milestone 4)**: Cơ chế Hybrid Reading. Bảng lương đã `LOCKED` sẽ được đọc trực tiếp từ bảng snapshot bất biến mà không tính toán lại, bảo đảm an toàn kiểm toán tuyệt đối.

### 3.5. Tầng 5: AI Biometric Microservice Tier (Python / Flask / Gunicorn)
- Chạy độc lập hoàn toàn trong container riêng biệt (port 5000) với Gunicorn đa tiến trình (multi-workers + multi-threads).
- Chuỗi xử lý ảnh 4 bước:
  1. **Face Detection**: Phát hiện tọa độ hộp khuôn mặt (Bounding Box).
  2. **Passive Anti-Spoofing (MiniFASNetV2)**: Phân loại ảnh thật vs ảnh chụp từ màn hình điện thoại / ảnh in giấy (ngưỡng liveness $\ge 0.5$).
  3. **Feature Extraction**: Trích xuất vector đặc trưng khuôn mặt 128 chiều (128-D Embedding).
  4. **Vector Matching**: So khớp khoảng cách Euclidean với vector đã lưu (`distance < 0.45`).

### 3.6. Tầng 6: In-Memory & Message Broker Tier (Cơ Chế Chịu Tải 10.000+ Users)
- **Redis Cluster:**
  - Lưu trữ hạn mức ca làm việc (Shift Quota Counter) bằng **Redis Lua Script**: Thực thi atomic check-and-decrement trong RAM chỉ mất **1-2ms**, loại bỏ 100% hiện tượng tranh chấp khóa hàng (Row Lock Contention) trên MySQL.
  - Quản lý phiên làm việc, Distributed Lock (Redisson) và danh sách đen JWT (Token Blacklist).
- **Apache Kafka / RabbitMQ:**
  - San phẳng đỉnh tải (**Traffic Smoothing**): Khi 10.000 nhân viên cùng bấm "Đăng ký ca", Backend chỉ xác thực nhanh rồi đẩy tin nhắn vào topic `schedule.registration.events`, trả về ngay `HTTP 202 Accepted` kèm `ticket_id` (Latency < 10ms).
  - Các **Worker Consumers** phía sau sẽ đọc dần từ Kafka và thực hiện ghi CSDL theo từng đợt (**Batch Insert** gom 200 - 500 bản ghi/lần).

### 3.7. Tầng 7: Persistence & Object Storage Tier
- **MySQL 8.0 (Master - Slave Replication):**
  - **Master Node**: Chuyên xử lý các tác vụ ghi (Insert/Update) được điều phối từ Message Queue.
  - **Read Replicas (Slaves)**: Tiếp nhận toàn bộ các truy vấn đọc (Xem lịch ca, xem bảng lương, danh sách nhân sự), giảm 90% tải cho Master Node.
- **MinIO / AWS S3 Storage:**
  - Lưu trữ phi tập trung toàn bộ file ảnh khuôn mặt check-in, ảnh hồ sơ nhân sự và file báo cáo Excel xuất từ hệ thống. Database chỉ lưu đường dẫn URI, giúp CSDL luôn nhẹ và tối ưu hóa index.

---

## 4. SƠ ĐỒ TUẦN TỰ: ĐĂNG KÝ CA LÀM VIỆC CHỊU TẢI CAO (SEQUENCE DIAGRAM)

Quy trình xử lý bất đồng bộ khi 10.000 người dùng đồng thời gửi yêu cầu đăng ký ca làm việc:

```mermaid
sequenceDiagram
    autonumber
    actor Employee as 10.000+ Nhân Viên (Client)
    participant Edge as Nginx LB & CDN
    participant Gateway as API Gateway
    participant Backend as Core Backend (Spring Boot)
    participant Redis as Redis Cluster (In-Memory)
    participant Queue as Kafka Message Broker
    participant Worker as Background Batch Worker
    participant DB as MySQL Database (Master)

    Employee->>Edge: POST /api/v1/shift-requests/submit (Tải đỉnh 10.000 req/s)
    Edge->>Edge: Áp dụng Leaky Bucket Rate Limiting
    Edge->>Gateway: Chuyển tiếp Request hợp lệ
    Gateway->>Gateway: Xác thực chữ ký Stateless JWT (0.5ms)
    Gateway->>Backend: Route tới Schedule Engine

    critical Kiểm tra Quota bằng Redis Lua Script
        Backend->>Redis: EVAL script check_and_decr_quota(shift_id, quota)
        Redis-->>Backend: OK (Còn chỗ - thời gian xử lý: 1.2ms)
    end

    Backend->>Queue: Đẩy Event vào topic 'schedule.registration.events' (2ms)
    Backend-->>Employee: HTTP 202 Accepted { ticketId: "REQ-89012", status: "QUEUED" } (Tổng phản hồi: 8ms)

    Note over Employee: Giao diện hiển thị: "Yêu cầu đã tiếp nhận vào hàng đợi xử lý..."

    par Xử lý ngầm theo lô (Async Batch Worker)
        Queue->>Worker: Consume lô 500 tin nhắn đăng ký
        Worker->>DB: Thực hiện Batch Insert: INSERT INTO shift_change_requests VALUES (...), (...)
        DB-->>Worker: Commit Transaction thành công
        Worker->>Employee: (Tùy chọn) Bắn thông báo SSE / WebSocket: "Đăng ký ca thành công!"
    end
```

---

## 5. MA TRẬN ĐÁNH GIÁ CHỈ SỐ HOẠT ĐỘNG (PERFORMANCE & SCALABILITY METRICS)

| Chỉ số kỹ thuật (KPI) | Kiến trúc Tiêu chuẩn (Monolith) | Kiến trúc Phân tầng Chịu tải cao (Thiết kế này) |
| :--- | :--- | :--- |
| **Khả năng chịu tải đồng thời** | ~500 - 1.000 Concurrent Requests | **> 10.000 - 20.000 Concurrent Requests** |
| **Độ trễ phản hồi (Response Latency)** | 350ms - 2.500ms (dễ timeout khi nghẽn DB) | **5ms - 15ms** (Nhờ hàng đợi đệm bất đồng bộ) |
| **Hiện tượng quá tải Cơ sở dữ liệu** | Connection Pool cạn kiệt, CPU DB chạm 100% | **Hoàn toàn an toàn**, DB nhận ghi theo lô kiểm soát |
| **Khả năng tranh chấp suất ca (Overbooking)**| Dễ xảy ra tranh chấp hoặc deadlock | **Triệt tiêu 100%** nhờ Redis Atomic Lua Script |
| **Độ độc lập của phân hệ AI** | Dễ kéo chậm server nếu chạy chung | **Cô lập hoàn toàn** trên microservice Python riêng biệt |
| **Bảo vệ toàn vẹn tài chính & lương** | Rủi ro bị biến động nếu sửa công quá khứ | **Bất biến tuyệt đối** nhờ Milestone 4 Snapshot Engine |

---

## 6. KẾT LUẬN

Kiến trúc trên là sự kết hợp hoàn hảo giữa:
- **Hiện thực hóa đồ án thực tế**: Hệ thống đã được tổ chức phân tầng rõ ràng giữa `core-backend` (Spring Boot 3, Java 21), `ai-face-service` (Flask, Gunicorn), `frontend` (React, Vite, Ant Design), cơ sở dữ liệu MySQL 8 và MinIO.
- **Tầm nhìn chuẩn mực doanh nghiệp**: Đáp ứng toàn diện các tiêu chuẩn bảo mật RBAC, phân quyền SoD, kiểm toán Audit Logs, và mở ra lộ trình mở rộng quy mô lớn (High Scalability Roadmap) cho tương lai.
