# Kế hoạch Triển khai Chi tiết theo Milestone (Roadmap 10 – 12 Tuần)

> **Dự án:** Hệ thống Quản lý Ca làm việc và Tính lương cho Nhân viên Ứng dụng Nhận diện Sinh trắc học Khuôn mặt (Nền tảng Web Application)  
> **Quy chuẩn:** Tuân thủ nghiêm ngặt quy trình làm việc tại `AGENTS.md`, `memory/memory-required.md`, `docs/face-verification-memory.md` và `docs/Architecture.md`.  
> **Phiên bản:** 2.0 (Nâng cấp Chuyên sâu — Đạt chuẩn Đồ án Tốt nghiệp Xuất sắc)  
> **Ngày cập nhật:** 19/09/2026  

---

## I. TỔNG QUAN ĐỊNH HƯỚNG VÀ 4 TRỤ CỘT MỞ RỘNG (PURE WEB PLATFORM)

Toàn bộ hệ thống được định vị là **Nền tảng Web Doanh nghiệp Thuần túy (Pure Web Application)**, hoạt động trên các trình duyệt máy tính cá nhân, máy tính bảng và thiết bị di động thông qua Camera Web/Webcam, không phụ thuộc máy chấm công phần cứng vật lý hay thiết bị nhúng IoT.

Để đồ án đạt chất lượng **Điểm Giỏi/Xuất sắc (A/A+)**, khối lượng công việc 12 tuần được mở rộng toàn diện theo **4 Trụ Cột Chuyên Sâu**:

```
                               ┌────────────────────────────────────────────────────────┐
                               │   HỆ THỐNG QUẢN TRỊ CA LƯƠNG & ĐIỂM DANH KHUÔN MẶT WEB │
                               └──────────────────────────┬─────────────────────────────┘
                                                          │
     ┌────────────────────────────┬───────────────────────┴───────────────────────┬────────────────────────────┐
     ▼                            ▼                                               ▼                            ▼
┌────────────────────────┐  ┌───────────────────────────┐                   ┌────────────────────┐       ┌────────────────────┐
│   TRỤ CỘT 1: AI & WEB  │  │  TRỤ CỘT 2: NGHIỆP VỤ WEB │                   │ TRỤ CỘT 3: TẢI CAO │       │  TRỤ CỘT 4: BẢO MẬT│
│     VISION NÂNG CAO    │  │   DOANH NGHIỆP THỰC TẾ    │                   │   & ĐO ĐẠC THỰC    │       │    DỮ LIỆU & AUDIT │
├────────────────────────┤  ├───────────────────────────┤                   ├────────────────────┤       ├────────────────────┤
│• Lọc ảnh mờ/tối trên   │  │• Phân quyền Web 4 cấp     │                   │• Stress Test k6    │       │• Mã hóa vector AES │
│  Canvas (Client FIQA)  │  │  (Admin/HR/Manager/Staff) │                   │  (300-500 CCU Web) │       │  (Nghị định 13/2023)│
│• So sánh ArcFace ONNX  │  │• Duyệt đơn đa cấp Web     │                   │• Đường cong ROC/DET│       │• Cảnh báo giả mạo  │
│  vs dlib 128D (A/B test)│ │• Ca đêm xuyên ngày/ca gãy │                   │• Đo chuẩn ISO 30107│       │  thời gian thực WS │
│• Active Challenge Web  │  │• Đóng băng kỳ lương       │                   │• P95/P99 latency   │       │• Nhật ký truy vết  │
│  (Chớp mắt EAR + Yaw)  │  │  (Frozen Payroll)         │                   │  dưới 1 giây       │       │  Audit Log chi tiết│
└────────────────────────┘  └───────────────────────────┘                   └────────────────────┘       └────────────────────┘
```

---

## II. QUY TRÌNH THỰC HIỆN CHUẨN HÓA (STANDARD OPERATING PROCEDURE - SOP)

Mỗi Milestone nhỏ khi thực hiện **BẮT BUỘC** tuân thủ chu trình 5 bước khép kín dưới đây:

```
┌────────────────────────────────────────────────────────────────────────┐
│ BƯỚC 1: XÁC ĐỊNH PHẠM VI, ĐẶC TẢ CONTRACT VÀ CASE MEMORY               │
│ - Xác định rõ Input/Output, DTOs, bảng CSDL bị tác động.               │
│ - Rà soát docs/face-verification-memory.md (nếu liên quan tới AI/Face).│
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│ BƯỚC 2: TRIỂN KHAI MÃ NGUỒN (IMPLEMENTATION)                           │
│ - Triển khai mã nguồn Backend / AI Service / Frontend.                 │
│ - NGUYÊN TẮC VÀNG: Nếu sửa API Backend, BẮT BUỘC chạy script           │
│   `scripts/generate-openapi.ps1` để sinh lại OpenAPI tự động.          │
│ - TUYỆT ĐỐI KHÔNG sửa file openapi.json / openapi.yaml bằng tay.       │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│ BƯỚC 3: KIỂM THỬ XÁC NHẬN (VERIFICATION & QUALITY GATES)               │
│ - Backend: Chạy `mvn compile` và chạy unit/integration tests (`mvn test`)│
│ - Frontend: Chạy kiểm tra lint và build đóng gói (`npm run build`).    │
│ - AI Service: Chạy testbench hoặc test mock verify tương ứng.          │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│ BƯỚC 4: CẬP NHẬT TRI THỨC DỰ ÁN (PROJECT MEMORY & CASE MEMORY)         │
│ - Nếu có quyết định kiến trúc/convention mới -> Cập nhật memory/.      │
│ - Nếu case khuôn mặt đổi trạng thái -> Cập nhật bảng và mục "Thực tế"  │
│   trong docs/face-verification-memory.md.                              │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│ BƯỚC 5: GHI NHẬT KÝ CHANGELOG ĐÚNG MODULE (BẮT BUỘC TRƯỚC KHI KẾT THÚC)│
│ - Sửa core-backend/  -> Ghi vào core-backend/CHANGELOG.md             │
│ - Sửa ai-face-service/ -> Ghi vào ai-face-service/CHANGELOG.md         │
│ - Sửa frontend/      -> Ghi vào frontend/CHANGELOG.md                  │
│ - Sửa tài liệu/cấu hình chung -> Ghi vào CHANGELOG.md (root).          │
│ - Format bắt buộc: YYYY-MM-DD ; Added|Changed|Fixed...                 │
│   (Mô tả / Notes / Pending).                                           │
└────────────────────────────────────────────────────────────────────────┘
```

---

## III. DANH SÁCH CÁC MILESTONE CHI TIẾT (M1 $\to$ M8)

---

### 🏁 MILESTONE 1 (Tuần 1 – Tuần 2): Dọn dẹp Nợ Kỹ thuật Nền tảng & Chuẩn hóa Mô hình Dữ liệu
*Trạng thái: [x] ĐÃ HOÀN THÀNH 100% (18/09/2026)*

> **Mục tiêu:** Khắc phục triệt để 4 lỗi tính toán sai số liệu tài chính, chuẩn hóa cấu trúc thực thể nền tảng bằng Lombok `@Builder` và enum an toàn để không xây dựng tính năng mới trên nền móng lỗi.

* **Công việc cụ thể đã triển khai:**
  1. **Sửa 4 lỗi tính toán trong `ReportService` và `AttendanceService`:**
     - Sửa nhánh chết `LATE_AND_EARLY_LEAVE`, phạt đủ 2 lỗi vi phạm ($100.000$đ thay vì bị nuốt lỗi về sớm).
     - Đưa tiền lương làm thêm giờ (OT) tích lũy vào lương thực nhận (`otSalary`).
     - Khắc phục lỗi chia số nguyên `baseSalary / standardDays` sang phép tính số thực `dailyRateExact`.
     - Đồng bộ cột tổng giờ làm trong file Excel xuất báo cáo lấy từ `getTotalHours()` đã chuẩn hóa của CSDL.
  2. **Chuẩn hóa trạng thái bằng `AttendanceStatus` Enum & Converter:**
     - Thay thế chuỗi tự do hỗn hợp ngôn ngữ bằng Enum `AttendanceStatus` (`ON_TIME`, `LATE`, `EARLY_LEAVE`, `LATE_AND_EARLY_LEAVE`, `ABSENT`, `HALF_DAY`, `REMOTE`, `PENDING_REMOTE`, `FORGOT_CHECKOUT`, `APPROVED_LEAVE`).
     - Áp dụng JPA `AttendanceStatusConverter` tương thích ngược 2 chiều hoàn hảo với dữ liệu cũ.
  3. **Ràng buộc an toàn CSDL & Cấu hình tập trung:**
     - Thêm unique constraint `@UniqueConstraint(name = "uk_attendance_user_date", columnNames = {"user_id", "date"})` cho bảng `attendances` và `@Transactional` chống race condition check-in trùng lặp.
     - Khai báo chính sách nghiệp vụ tập trung trong `application.yml`: `attendance.policy` (mức phạt 50.000đ, ân hạn 5 phút, giờ chuẩn 8h, hệ số OT 1.5) và `attendance.geofence`.
  4. **Áp dụng toàn diện Lombok `@Builder`, `@Getter`, `@Setter`:**
     - Cấu hình `annotationProcessorPaths` cho Lombok trong `pom.xml` (Java 21).
     - Áp dụng `@Getter`, `@Setter`, `@Builder`, `@NoArgsConstructor`, `@AllArgsConstructor` cho toàn bộ 8 Entity và 6 DTO; loại bỏ hơn 80 dòng code viết tay trong `UserResponseDTO`.
     - Refactor toàn bộ các điểm khởi tạo object sang Builder pattern.
  5. **Tương thích Hibernate 6 & Tự động sinh OpenAPI:**
     - Sửa hàm `sumApprovedLeaveDays` trong `LeaveRequestRepository`: chuyển từ `DATEDIFF` sang chuẩn `TIMESTAMPDIFF(DAY, l.startDate, l.endDate)` tương thích cả MySQL lẫn H2.
     - Tự động sinh `openapi.json` và `openapi.yaml` qua `OpenApiGeneratorTest`.
* **Definition of Done (DoD):**
  - [x] Biên dịch Backend `mvn compile` thành công 100%.
  - [x] Unit test `ReportServiceTest` (JUnit 5) kiểm thử phạt đi muộn + về sớm và lương OT đạt 100% Pass.
  - [x] Tái sinh OpenAPI specification qua `scripts/generate-openapi.ps1`.
  - [x] Cập nhật `core-backend/CHANGELOG.md` và `CHANGELOG.md` (root).
* **Giá trị đưa vào Luận văn:** Cơ sở kiến trúc backend và giải pháp khắc phục các lỗi nghiệp vụ trong hệ thống kế thừa.

---

### 🏁 MILESTONE 2 (Tuần 3 – Tuần 4): Tuyến Dịch vụ AI Single-Pass, Lọc Ảnh Canvas (FIQA) & Đối chuẩn ArcFace
*Trạng thái: [ ] ĐANG THỰC HIỆN*

> **Mục tiêu:** Tối ưu hóa chuỗi pipeline thị giác máy tính, giảm 50% số lượng request mạng nội bộ, khắc phục lỗi nhận diện khẩu trang (Case C8 vs C4), lọc ảnh kém chất lượng ngay tại Client (FIQA) và chuẩn bị mô hình ArcFace ONNX để đối chuẩn A/B testing.

* **Công việc cụ thể:**
  1. **Xây dựng Route Gộp `POST /api/v1/verify` trong `ai-face-service/app.py`:**
     - Thiết kế luồng xử lý đơn lượt (Single-Pass): Decode base64 1 lần $\to$ Detect mặt 1 lần.
     - Khắc phục thứ tự đúng:
       - Nếu 0 mặt $\to$ Kiểm tra tỷ lệ màu da HSV (`skin_ratio`). Nếu có da $\to$ `OCCLUDED` (khẩu trang che kín), ngược lại $\to$ `NO_FACE`.
       - Nếu 1 mặt $\to$ Chạy `check_occlusion` (nếu che miệng/kính râm $\to$ `OCCLUDED`).
       - Tái sử dụng Bounding Box: Chạy MiniFASNetV2 + Random Forest (nếu giả mạo $\to$ `SPOOF`).
       - Tái sử dụng Bounding Box: Trích xuất embedding và tính khoảng cách Euclidean/Cosine $\to$ trả `MATCH` hoặc `MISMATCH` kèm `distance` và `liveness_score`.
  2. **Bộ lọc Chất lượng Ảnh Tiền kỳ trên Web Canvas (Client-side FIQA):**
     - Bổ sung hàm tính phương sai Laplacian (Laplacian Variance) trên HTML5 Canvas ($160 \times 120$) trong `FaceCamera.jsx`: cảnh báo *"Ảnh bị mờ, vui lòng giữ yên camera"* nếu $Var < 80$.
     - Phân tích histogram độ sáng: cảnh báo *"Ánh sáng quá tối"* hoặc *"Quá chói"* trước khi gửi request.
  3. **Tích hợp Kiến trúc Trừu tượng `FaceEmbedder` & Động cơ ArcFace / MobileFaceNet ONNX:**
     - Thiết kế interface `FaceEmbedder` trong `ai-face-service` để cắm rút đa mô hình linh hoạt.
     - Cài đặt 2 động cơ chạy song song:
       - *Baseline Engine:* dlib ResNet-34 128-D.
       - *SOTA Engine:* MobileFaceNet / ArcFace 512-D ONNX (tối ưu hóa inference CPU bằng ONNX Runtime).
     - Cho phép chuyển đổi linh hoạt qua biến môi trường `AI_EMBEDDER_TYPE=arcface|dlib`.
  4. **Cập nhật Backend `FaceAiClient` và `CheckInController`:**
     - Chuyển `verifyFrames` sang gọi route gộp duy nhất `/api/v1/verify`.
     - Giữ nguyên cơ chế Early-Exit (dừng ngay khi đủ 2 frames MATCH liên tiếp).
* **Definition of Done (DoD):**
  - [ ] Testbench `camera_verify_test.py` phân biệt chính xác: Người thật (Pass), Ảnh in/Video (Spoof), Khẩu trang che kín/hở (Occluded).
  - [ ] Thời gian xử lý 1 frame trên AI service giảm tối thiểu 40% so với topology 2-call cũ.
  - [ ] Canvas trên trình duyệt tự động chặn khung hình mờ trước khi gửi.
  - [ ] Chạy kiểm thử thành công cả 2 engine `dlib` và `arcface` trên cùng một tập ảnh test.
  - [ ] Cập nhật `docs/face-verification-memory.md` (chuyển Case C4 và C8 sang trạng thái hoàn thành).
  - [ ] Cập nhật `ai-face-service/CHANGELOG.md` và `core-backend/CHANGELOG.md`.
* **Giá trị đưa vào Luận văn (Chương 2 & Chương 4):**
  - Cơ sở toán học hàm mất mát ArcFace (Additive Angular Margin Loss) so sánh với Triplet Loss của FaceNet.
  - Thuật toán phân tích chất lượng ảnh khuôn mặt FIQA trên trình duyệt Web.

---

### 🏁 MILESTONE 3 (Tuần 5): Tối ưu Tốc độ Phản hồi Hệ thống Web & Async Cloudinary Upload
*Trạng thái: [ ] CHƯA BẮT ĐẦU*

> **Mục tiêu:** Đưa thời gian phản hồi điểm danh trên giao diện Web từ ~3.5s xuống dưới 0.8s, giải phóng tắc nghẽn I/O và tối ưu máy chủ AI bằng Gunicorn đa worker.

* **Công việc cụ thể:**
  1. **Kiến trúc Tải ảnh Bất đồng bộ (`@Async` Snapshot Upload):**
     - Cấu hình `ThreadPoolTaskExecutor` chuyên dụng (`snapshotUploadExecutor`) với `corePoolSize = 4`, `maxPoolSize = 8`, `queueCapacity = 50`.
     - Sửa luồng `CheckInController`: Lưu bản ghi `Attendance` trước để chốt trạng thái và lấy `attendanceId`, trả ngay HTTP 200 OK cho Web UI.
     - Đẩy tác vụ nén JPEG (max 960px, quality 80%) và upload Cloudinary sang luồng `@Async` ngầm; tự động cập nhật URL vào `snapshot_path` sau khi tải xong.
  2. **Bộ nhớ đệm Caffeine Cache cho Vector khuôn mặt:**
     - Cấu hình Caffeine Cache lưu danh sách vector `List<Double>` của nhân viên trên RAM Backend theo `userId` ($\text{TTL} = 12\text{h}$).
     - Thêm `@CacheEvict` khi nhân viên đổi avatar hoặc Admin cập nhật khuôn mặt.
  3. **Cấu hình Gunicorn Production trong Container AI:**
     - Cập nhật `ai-face-service/Dockerfile` chuyển từ Flask dev server (`app.run`) sang `gunicorn` với 2–4 workers sync, giải phóng Python GIL và phục vụ đồng thời nhiều request từ Web.
* **Definition of Done (DoD):**
  - [ ] Đo kiểm thực tế: Thời gian nhận kết quả phản hồi trên giao diện React đạt $< 0.8\text{s}$.
  - [ ] Ảnh snapshot vẫn xuất hiện đầy đủ trong CSDL và Cloudinary sau khi upload ngầm hoàn tất.
  - [ ] Cập nhật `docs/Architecture.md` (đánh dấu hoàn thành Phase 1 & 2 của tài liệu kiến trúc).
  - [ ] Cập nhật `core-backend/CHANGELOG.md`, `ai-face-service/CHANGELOG.md`, `frontend/CHANGELOG.md`.
* **Giá trị đưa vào Luận văn (Chương 3 & Chương 4):** Thiết kế kiến trúc xử lý bất đồng bộ đa luồng (Asynchronous Multi-threading) và tối ưu độ trễ end-to-end trên hệ thống Web.

---

### 🏁 MILESTONE 4 (Tuần 6 – Tuần 7): Quản lý Ca kíp Nâng cao, Phân quyền Web RBAC 4 Cấp & Smart Scheduler
*Trạng thái: [ ] CHƯA BẮT ĐẦU*

> **Mục tiêu:** Hỗ trợ toàn diện các mô hình ca làm việc thực tế (ca ngày, ca đêm xuyên ngày, ca gãy), mở rộng phân quyền 4 cấp cho doanh nghiệp và thiết lập quy trình duyệt đơn đa cấp trên Web.

* **Công việc cụ thể:**
  1. **Nâng cấp Nghiệp vụ Ca làm việc Phức tạp (`Shift`):**
     - Bổ sung trường cấu hình ca: `isOvernight` (ca đêm xuyên ngày: 22:00 hôm nay đến 06:00 hôm sau), `nightMultiplier` (hệ số ca đêm 1.3), `isSplitShift` (hỗ trợ ca gãy: sáng 09:00 - 13:00 và chiều 17:00 - 21:00).
     - Khắc phục triệt để quy tắc trừ cứng 60 phút nghỉ trưa khi làm $> 240$ phút; chuyển sang cấu hình giờ nghỉ động theo từng ca (`breakStartTime`, `breakEndTime`).
  2. **Mở rộng Phân quyền Doanh nghiệp 4 Cấp (RBAC) trên Web:**
     - Nâng cấp enum quyền hạn:
       - `ROLE_ADMIN`: Cấu hình hệ thống, quản lý tài khoản, xem toàn bộ nhật ký truy vết.
       - `ROLE_HR_PAYROLL`: Quản lý ca kíp toàn công ty, xem dữ liệu chấm công, chốt và khóa bảng lương.
       - `ROLE_LINE_MANAGER` (Trưởng phòng ban): Có dashboard phòng ban riêng; theo dõi tỷ lệ đi làm của nhân viên trong ngày; duyệt đơn xin nghỉ phép, đơn đổi ca, đơn giải trình sửa công của nhân viên cùng phòng ban.
       - `ROLE_EMPLOYEE`: Điểm danh webcam, gửi đơn từ, xem lịch làm việc cá nhân, xem phiếu lương.
  3. **Quy trình Duyệt đơn Đa cấp (Approval Workflow):**
     - Đơn xin nghỉ $> 3$ ngày: Trưởng phòng duyệt bước 1 $\to$ HR xác nhận bước 2 $\to$ Tự động tạo bản ghi phép trên CSDL.
     - Đơn đổi ca giữa 2 nhân viên (Peer-to-Peer Shift Swap): Nhân viên A đề xuất đổi ca với B $\to$ Nhân viên B chấp thuận $\to$ Trưởng phòng duyệt $\to$ Cập nhật `UserShiftSchedule`.
  4. **Smart Scheduler (Chốt công tự động thông minh):**
     - Sửa `AttendanceScheduler.java`: Không quét toàn bộ nhân viên lúc 23:00 cố định.
     - Quét chu kỳ 30 phút và **chỉ chốt công cho các ca đã qua giờ kết thúc + 2 giờ đệm**.
     - Nhân viên ca đêm (22:00 – 06:00) được chốt vào 08:00 sáng hôm sau, tuyệt đối không bị đánh vắng mặt oan lúc nửa đêm.
* **Definition of Done (DoD):**
  - [ ] Kiểm thử toàn diện ca đêm xuyên ngày: Check-in 21:55, check-out 06:05 hôm sau, tính đúng giờ công và hệ số lương ca đêm.
  - [ ] Đăng nhập với tài khoản `ROLE_LINE_MANAGER` chỉ xem và duyệt được đơn của nhân viên thuộc phòng ban mình quản lý.
  - [ ] Chạy `scripts/generate-openapi.ps1` đồng bộ schema API phân quyền mới.
  - [ ] Cập nhật `core-backend/CHANGELOG.md`, `frontend/CHANGELOG.md`.
* **Giá trị đưa vào Luận văn (Chương 3):** Mô hình kiểm soát truy cập dựa trên vai trò (Role-Based Access Control) và giải thuật chốt công tự động thông minh cho mô hình ca kíp hỗn hợp.

---

### 🏁 MILESTONE 5 (Tuần 8): Chống Giả mạo Chủ động (Active Challenge), Bảo mật Sinh trắc học & Real-time Alert
*Trạng thái: [ ] CHƯA BẮT ĐẦU*

> **Mục tiêu:** Loại bỏ hoàn toàn nguy cơ video quay sẵn phát lại (Replay Attack) bằng thử thách cử chỉ ngẫu nhiên, mã hóa vector khuôn mặt tuân thủ luật bảo vệ dữ liệu và phát cảnh báo giả mạo tức thì qua WebSocket.

* **Công việc cụ thể:**
  1. **Thử thách Chống giả mạo Chủ động trên Web (Active Challenge-Response):**
     - Backend API sinh thử thách ngẫu nhiên từ tập $\{ \text{chớp mắt 2 lần}, \text{nghiêng đầu sang trái}, \text{nghiêng đầu sang phải} \}$ kèm `challengeToken` ($\text{TTL} = 60\text{s}$) lưu bảng `face_challenges`.
     - Frontend `FaceCamera.jsx`: Hiển thị hướng dẫn trực quan động và đếm ngược 5 giây yêu cầu người dùng thực hiện trước webcam.
     - AI Service tính toán:
       - Biến thiên tỷ lệ mở mắt EAR qua 6 điểm mốc mắt ($\Delta EAR \ge 0.15$ chứng minh có nháy mắt tự nhiên).
       - Biến thiên góc quay đầu Yaw qua vị trí chóp mũi và hai góc mắt ($\Delta \text{yaw} > 15^\circ$).
  2. **Bảo mật Dữ liệu Sinh trắc học (Tuân thủ Nghị định 13/2023/NĐ-CP):**
     - Dữ liệu vector khuôn mặt (128-D / 512-D) được mã hóa tại chỗ (Encryption at Rest) bằng thuật toán đối xứng **AES-256-GCM** trước khi lưu vào cột `face_encoding` trong MySQL.
     - Khóa mã hóa `BIOMETRIC_ENCRYPTION_KEY` lưu trong biến môi trường bảo mật, ngăn chặn lộ lọt dữ liệu sinh trắc học khi CSDL bị dump.
  3. **Cảnh báo Giả mạo Thời gian thực (Real-time Spoofing Alert qua WebSocket):**
     - Khi hệ thống phát hiện hành vi tấn công giả mạo (ảnh in giấy, video replay): Chụp snapshot vi phạm $\to$ Đẩy thông điệp cảnh báo tức thì qua kênh WebSocket `/topic/security-alerts`.
     - Web Admin/Manager Dashboard hiển thị pop-up cảnh báo đỏ chớp nháy kèm hình ảnh kẻ gian lận và tên tài khoản vi phạm.
* **Definition of Done (DoD):**
  - [ ] Video quay sẵn phát lại trên màn hình điện thoại/máy tính bảng bị từ chối 100% khi gặp thử thách ngẫu nhiên.
  - [ ] Dữ liệu vector trong bảng `users` được mã hóa hoàn toàn thành chuỗi ciphertext dạng base64 kèm GCM auth tag.
  - [ ] Khi tấn công giả mạo xảy ra, màn hình Admin Web lập tức hiển thị cảnh báo vi phạm thời gian thực mà không cần tải lại trang.
  - [ ] Cập nhật `docs/face-verification-memory.md` (chuyển Case C5 sang trạng thái hoàn thành).
  - [ ] Cập nhật `core-backend/CHANGELOG.md`, `ai-face-service/CHANGELOG.md`, `frontend/CHANGELOG.md`.
* **Giá trị đưa vào Luận văn (Chương 2 & Chương 4):**
  - Cơ chế nhận biết gian lận cử động tự nhiên dựa trên tỷ lệ hình học khuôn mặt Facial Landmarks.
  - Giải pháp mã hóa và bảo vệ quyền riêng tư dữ liệu sinh trắc học cá nhân theo luật định.

---

### 🏁 MILESTONE 6 (Tuần 9): Động cơ Tính lương Chuẩn mực (Payroll Engine) & Đóng băng Kỳ lương
*Trạng thái: [ ] CHƯA BẮT ĐẦU*

> **Mục tiêu:** Xây dựng cỗ máy tính lương tự động, chuẩn xác từng đồng theo Luật Lao động Việt Nam, hỗ trợ khóa sổ kỳ lương bất biến (Frozen Payroll Snapshot).

* **Công việc cụ thể:**
  1. **Chuyển đổi Toàn bộ Phép tính Tài chính sang `BigDecimal`:**
     - Sử dụng `BigDecimal` với quy tắc làm tròn `RoundingMode.HALF_UP` cho toàn bộ các phép tính tiền lương, thuế và bảo hiểm.
  2. **Công thức Tính lương Chuẩn mực theo Luật Lao động:**
     - Đơn giá giờ làm việc: $\text{Lương 1 giờ} = \text{Lương cơ bản} / (\text{Ngày công chuẩn} \times 8)$.
     - Tiền lương làm thêm giờ (OT): Ngày thường $150\%$, Ngày nghỉ hàng tuần $200\%$, Ngày lễ Tết $300\%$.
     - Khấu trừ đi muộn/về sớm: Áp dụng biểu phạt bậc thang theo số phút vi phạm (5-15 phút: 20k; 15-30 phút: 50k; > 30 phút: trừ nửa ngày công).
     - Trích nộp bảo hiểm bắt buộc người lao động: BHXH ($8\%$), BHYT ($1.5\%$), BHTN ($1\%$).
     - Tính Thuế Thu nhập Cá nhân (TNCN): Áp dụng biểu thuế lũy tiến từng phần sau khi trừ giảm trừ gia cảnh (bản thân 11.000.000đ + người phụ thuộc 4.400.000đ/người).
  3. **Kiến trúc Bảng lương Đóng băng (Payroll Snapshot):**
     - Tạo bảng `payrolls` (tháng/năm, trạng thái `DRAFT` / `LOCKED`, người khóa sổ) và `payroll_details` (chi tiết lương cứng, giờ OT, tiền OT, phụ cấp, bảo hiểm, thuế, thực lĩnh từng người).
     - Chức năng "Khóa bảng lương": Lưu cố định snapshot dữ liệu; một khi đã khóa (`LOCKED`), mọi thay đổi thông tin nhân sự sau này tuyệt đối không làm sai lệch số liệu của các tháng quá khứ.
     - Giao diện xem Phiếu lương cá nhân (Payslip UI) trực quan cho nhân viên và chức năng xuất báo cáo Excel đa bảng (Kế toán & Thuế).
* **Definition of Done (DoD):**
  - [ ] Bảng lương khớp chính xác từng chữ số khi đối chiếu chéo với bảng tính Excel chuẩn của kế toán.
  - [ ] Kỳ lương đã khóa không thể bị sửa đổi hoặc tính lại.
  - [ ] Nhân viên xem được phiếu lương chi tiết từng khoản thu nhập/khấu trừ trên Web.
  - [ ] Chạy `scripts/generate-openapi.ps1` cập nhật các endpoint payroll.
  - [ ] Cập nhật `core-backend/CHANGELOG.md`, `frontend/CHANGELOG.md`.
* **Giá trị đưa vào Luận văn (Chương 3):** Phân tích thiết kế hệ thống tính lương tự động tuân thủ Luật Lao động Việt Nam và kiến trúc đóng băng dữ liệu tài chính kế toán.

---

### 🏁 MILESTONE 7 (Tuần 10): Thực nghiệm Khoa học Đa Mô hình & Kiểm thử Chịu tải Cao điểm (Stress Test)
*Trạng thái: [ ] CHƯA BẮT ĐẦU*

> **Mục tiêu:** Tạo dựng toàn bộ số liệu thực nghiệm khoa học chất lượng cao, đối chuẩn 2 mô hình AI (A/B testing), kiểm thử chịu tải k6 mô phỏng giờ cao điểm và bảo đảm độ bao phủ mã nguồn $> 85\%$.

* **Công việc cụ thể:**
  1. **Thực nghiệm Khoa học Sinh trắc học & Đối chuẩn A/B 2 Mô hình AI:**
     - Chạy script đo kiểm [far_frr_report.py](file:///D:/DATN/DATT_HeThongDiemDanh/ai-face-service/testbench/far_frr_report.py) trên tập dữ liệu thử nghiệm người Việt đối với cả 2 động cơ:
       - *Model A:* dlib ResNet-34 128-D.
       - *Model B:* MobileFaceNet / ArcFace 512-D ONNX.
     - Lập bảng so sánh đối đầu trực diện: Thời gian xử lý 1 khuôn mặt (ms), dung lượng RAM tiêu thụ, tỷ lệ FAR, FRR, điểm cân bằng EER, và diện tích dưới đường cong AUC.
     - Vẽ đồ thị đường cong ROC (Receiver Operating Characteristic) và đường cong DET (Detection Error Tradeoff).
     - Đo lường các chỉ số chống giả mạo theo tiêu chuẩn ISO/IEC 30107-3: $APCER$ (Attack Presentation Classification Error Rate), $BPCER$ (Bona Fide Presentation Classification Error Rate), và $ACER$ (Average Classification Error Rate) trên các kịch bản tấn công (ảnh in màu A4, video màn hình smartphone 4K, đeo khẩu trang).
  2. **Kiểm thử Chịu tải Giờ Cao điểm (High Concurrency Stress Testing với k6):**
     - Viết kịch bản k6 giả lập 100, 300, 500 Virtual Users (VU) cùng truy cập Web và gọi API check-in dồn dập trong khung giờ cao điểm (mô phỏng 07:55 - 08:05 sáng).
     - Thu thập biểu đồ thời gian phản hồi (Response Time P90, P95, P99), Throughput (Requests Per Second - RPS), và tỷ lệ lỗi (HTTP Error Rate).
     - Đưa ra phân tích chứng minh kiến trúc tải ảnh ngầm `@Async` và Caffeine Cache giúp hệ thống sống sót dưới tải cao.
  3. **Xây dựng Bộ Kiểm thử Tự động Toàn diện (Unit & Integration Tests):**
     - Viết bộ test JUnit 5 + Mockito bao phủ toàn bộ các tầng Service: `AttendanceServiceTest`, `ShiftServiceTest`, `PayrollServiceTest`, `LeaveServiceTest`.
     - Đạt độ bao phủ mã nguồn (Code Coverage) tầng Service tối thiểu **$> 85\%$**.
* **Definition of Done (DoD):**
  - [ ] Toàn bộ bài kiểm thử `mvn test` chạy thành công (100% BUILD SUCCESS).
  - [ ] Hoàn thành báo cáo thực nghiệm đầy đủ bảng số liệu đối chuẩn A/B, đường cong ROC/DET và biểu đồ k6 sẵn sàng đưa vào Chương 4 Luận văn.
  - [ ] Cập nhật `docs/face-verification-memory.md` (chốt số liệu Case C6).
  - [ ] Cập nhật `core-backend/CHANGELOG.md`, `ai-face-service/CHANGELOG.md`.
* **Giá trị đưa vào Luận văn (Chương 4 — Trọng tâm Điểm số Thực nghiệm):** Toàn bộ dữ liệu thực nghiệm khoa học, đồ thị đường cong ROC, bảng so sánh đa mô hình AI và biểu đồ kiểm thử chịu tải k6.

---

### 🏁 MILESTONE 8 (Tuần 11 – Tuần 12): Đóng gói Docker Production, Hoàn thiện Luận văn & Kịch bản Bảo vệ
*Trạng thái: [ ] CHƯA BẮT ĐẦU*

> **Mục tiêu:** Đóng gói toàn bộ sản phẩm chạy ổn định trên Docker Compose bằng 1 lệnh duy nhất, hoàn thiện tài liệu luận văn tốt nghiệp 5 chương và chuẩn bị kịch bản demo đối kháng xuất sắc trước Hội đồng.

* **Công việc cụ thể:**
  1. **Hoàn thiện Quyển Luận văn Tốt nghiệp Đầy đủ (5 Chương, ~90 – 120 trang):**
     - **Chương 1: Tổng quan Đề tài** (Bối cảnh chuyển đổi số quản trị nhân sự, mục tiêu, đối tượng nghiên cứu, phạm vi đồ án).
     - **Chương 2: Cơ sở Lý thuyết & Công nghệ** (Mạng nơ-ron tích chập CNN, cơ chế Attention, hàm mất mát ArcFace vs Triplet Loss, tiêu chuẩn PAD ISO/IEC 30107-3, MiniFASNetV2, kiến trúc Microservices Spring Boot & React).
     - **Chương 3: Phân tích & Thiết kế Hệ thống** (Biểu đồ Use Case, Activity Diagram, Class Diagram, ERD CSDL, Thiết kế kiến trúc phân quyền RBAC 4 cấp, Luồng xử lý Single-pass AI và Async Upload).
     - **Chương 4: Hiện thực & Đánh giá Thực nghiệm** (Mô tả chi tiết các màn hình chức năng Web, Bảng đối chuẩn A/B giữa dlib và ArcFace, Đồ thị đường cong ROC/DET, Bảng số liệu liveness APCER/BPCER/ACER, Kết quả Stress test k6).
     - **Chương 5: Kết luận & Hướng Phát triển** (Đánh giá mức độ hoàn thành so với mục tiêu, những hạn chế còn tồn đọng và định hướng nâng cấp).
  2. **Đóng gói Docker Production-Ready:**
     - Tối ưu hóa `docker-compose.yml`: Gom toàn bộ 4 dịch vụ (Database MySQL 8, Backend Spring Boot 3, AI Service Gunicorn, Frontend React Nginx) chạy qua mạng nội bộ cô lập.
     - Loại bỏ toàn bộ hardcode credentials, đọc an toàn từ file `.env`.
     - Đảm bảo chỉ cần gõ 1 lệnh duy nhất `docker compose up -d` là toàn bộ hệ thống Web sẵn sàng phục vụ.
  3. **Xây dựng Kịch bản Demo Đối kháng Trực tiếp trước Hội đồng:**
     - **Màn 1 (Thử thách Tấn công Giả mạo):** Cầm ảnh chân dung in trên giấy A4 và mở video 4K trên iPad đưa trước webcam $\to$ Hệ thống lập tức phát hiện `SPOOF_SUSPECTED`, từ chối điểm danh và bắn cảnh báo đỏ tức thì lên màn hình Admin.
     - **Màn 2 (Chấm công Người thật & Thử thách Chủ động):** Người thật ngồi trước webcam, thực hiện cử chỉ chớp mắt theo yêu cầu trên màn hình $\to$ Hệ thống nhận diện thành công trong $< 0.8\text{s}$.
     - **Màn 3 (Nghiệp vụ Quản trị Doanh nghiệp):** Đăng nhập tài khoản Trưởng phòng duyệt đơn nghỉ phép/đổi ca $\to$ Đăng nhập tài khoản HR chốt ca đêm xuyên ngày và bấm Khóa kỳ lương $\to$ Xuất phiếu lương cá nhân và tải file Excel kế toán hoàn chỉnh.
* **Definition of Done (DoD):**
  - [ ] Quyển luận văn hoàn chỉnh (~90 – 120 trang), đóng bìa cứng mạ vàng theo đúng quy chuẩn nhà trường.
  - [ ] Hệ thống triển khai trên Docker chạy ổn định 100% không phát sinh lỗi ngoại lệ.
  - [ ] Slide thuyết trình bảo vệ (khoảng 30 – 40 slides) và video quay demo dự phòng sẵn sàng.
  - [ ] Cập nhật tổng kết toàn diện vào `CHANGELOG.md` (root).
* **Giá trị đưa vào Luận văn:** Toàn bộ công trình nghiên cứu và sản phẩm hoàn chỉnh sẵn sàng chuyển giao hoặc thương mại hóa.

---

## IV. MA TRẬN PHÂN CÔNG VÀ TIẾN ĐỘ THỰC HIỆN (2 THÀNH VIÊN)

| Tuần | Milestone | Trọng tâm công việc | Thành viên 1 (Backend & System) | Thành viên 2 (AI, Vision & Frontend) | Giá trị đưa vào Luận văn |
|:---:|---|---|---|---|---|
| **Tuần 1 – 2** | **M1** *(Xong)* | Nền tảng Dữ liệu & Sửa lỗi Nghiệp vụ | Sửa 4 lỗi tính lương/phạt, Enum status, Unique index, Config YAML, Lombok `@Builder`, Unit test. | Thu thập dataset ảnh thử nghiệm người Việt và các mẫu ảnh in/video giả mạo. | Chương 1 & Chương 3 |
| **Tuần 3 – 4** | **M2** | Pipeline AI Single-Pass & Lọc Ảnh FIQA | Sửa backend `FaceAiClient`, hỗ trợ route gộp `/verify`, xử lý mã lỗi `OCCLUDED`. | Xây dựng route gộp `/verify`, sửa C8-C4 (khẩu trang/da), lọc ảnh mờ/tối trên Canvas, tích hợp ArcFace ONNX. | Chương 2 & Chương 4 (FIQA & ArcFace) |
| **Tuần 5** | **M3** | Tối ưu Độ trễ Web & Async Upload | Cấu hình `@Async` upload Cloudinary ngầm, Caffeine Cache vector trên RAM. | Cấu hình Docker Gunicorn 4 workers CPU-bound, tối ưu luồng webcam React. | Chương 3 & Chương 4 (Latency & Async) |
| **Tuần 6 – 7** | **M4** | Quản lý Ca kíp & Phân quyền RBAC 4 Cấp | Ca đêm xuyên ngày, ca gãy, Smart Cron 30 phút chốt công, phân quyền RBAC 4 roles, duyệt đơn đa cấp. | Giao diện Web Dashboard Trưởng phòng (duyệt đơn, theo dõi chuyên cần), giao diện đổi ca giữa nhân viên. | Chương 3 (RBAC & Shift Engine) |
| **Tuần 8** | **M5** | Active Challenge & Bảo mật Sinh trắc | Token Nonce, mã hóa vector khuôn mặt AES-256-GCM, kênh WebSocket `/topic/security-alerts`. | Nhận diện cử chỉ chớp mắt EAR và quay đầu Yaw trên webcam Web, pop-up cảnh báo giả mạo trên UI. | Chương 2 & Chương 4 (ISO 30107 & AES-256) |
| **Tuần 9** | **M6** | Payroll Engine & Đóng băng Kỳ lương | Tính toán lương `BigDecimal` (OT ngày nghỉ/lễ 300%, BHXH 10.5%, Thuế TNCN lũy tiến), Khóa sổ kỳ lương. | Giao diện xem Phiếu lương cá nhân (Payslip UI), xuất báo cáo Excel đa bảng kế toán. | Chương 3 (Quy trình Tính lương VN) |
| **Tuần 10** | **M7** | Thực nghiệm Khoa học & Stress Test k6 | Viết kịch bản kiểm thử tải k6 (300-500 CCU), Unit test Service coverage $> 85\%$. | Chạy benchmark đo FAR/FRR, vẽ đường cong ROC/DET đối chuẩn dlib vs ArcFace, đo APCER/BPCER/ACER. | Chương 4 (Trọng tâm Điểm số Thực nghiệm) |
| **Tuần 11 – 12** | **M8** | Đóng gói Docker, Viết Luận văn & Kịch bản Demo | Đóng gói Docker Compose production, viết Chương 1, 3, 5; chuẩn bị kịch bản demo nghiệp vụ. | Viết Chương 2, 4; làm slide thuyết trình; chuẩn bị kịch bản demo live attack trước Hội đồng. | Quyển Luận văn hoàn chỉnh (~90-120 trang) & Slide bảo vệ |
