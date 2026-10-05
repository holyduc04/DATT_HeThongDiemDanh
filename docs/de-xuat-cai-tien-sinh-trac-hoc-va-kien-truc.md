# Đề xuất Cải tiến Kỹ thuật: Sinh trắc học Khuôn mặt, Chống Giả mạo (PAD) và Tối ưu Hiệu năng Hệ thống

> **Tài liệu Kỹ thuật & Thực nghiệm Đồ án Tốt nghiệp**  
> **Dự án:** Hệ thống quản lý ca làm việc và tính lương cho nhân viên ứng dụng nhận diện khuôn mặt  
> **Ngày lập:** 17/09/2026  
> **Tác giả:** Nhóm phát triển DATT  

---

## MỤC LỤC

1. [Tổng quan và Động lực Cải tiến](#1-tổng-quan-và-động-lực-cải-tiến)
2. [Cơ sở Lý thuyết Sinh trắc học Khuôn mặt](#2-cơ-sở-lý-thuyết-sinh-trắc-học-khuôn-mặt)
   - 2.1. Phát hiện khuôn mặt (Face Detection)
   - 2.2. Căn chỉnh hình học (Face Alignment)
   - 2.3. Không gian biểu diễn đặc trưng (Feature Embedding & Loss Functions)
   - 2.4. Phân biệt đối sánh 1:1 (Verification) vs Nhận dạng 1:N (Identification)
3. [Bài toán Chống Giả mạo Sinh trắc học (PAD - ISO/IEC 30107-3)](#3-bài-toán-chống-giả-mạo-sinh-trắc-học-pad---isoiec-30107-3)
   - 3.1. Chống giả mạo thụ động (Passive Liveness)
   - 3.2. Chống giả mạo chủ động (Active Challenge-Response)
   - 3.3. Tiêu chuẩn đánh giá quốc tế (APCER, BPCER, ACER)
4. [Phân tích Hiện trạng Codebase & Lỗ hổng Nghịch đảo Luồng (Pipeline Inversion)](#4-phân-tích-hiện-trạng-codebase--lỗ-hổng-nghịch-đảo-luồng-pipeline-inversion)
5. [Chi tiết Các Giải pháp Đột phá về Kiến trúc & Thuật toán](#5-chi-tiết-các-giải-pháp-đột-phá-về-kiến-trúc--thuật-toán)
   - 5.1. Tuyến dịch vụ tích hợp một lượt (`POST /api/v1/verify`)
   - 5.2. Kiến trúc tải ảnh snapshot bất đồng bộ (`@Async` Thread Pool)
   - 5.3. Bộ lọc biên phía trình duyệt (Client-side Edge Pre-filtering)
   - 5.4. Lựa chọn khung hình tối ưu (Best-Frame Selection)
   - 5.5. Cấu hình Gunicorn Multi-Worker CPU-bound chuẩn xác
   - 5.6. Lớp trừu tượng `FaceEmbedder` sẵn sàng nâng cấp ArcFace
   - 5.7. Bộ nhớ đệm Caffeine Cache cho Vector khuôn mặt
6. [Bảng Đánh giá & So sánh Chỉ số Định lượng](#6-bảng-đánh-giá--so-sánh-chỉ-số-định-lượng)
7. [Danh mục Tài liệu Tham khảo & Bài báo Khoa học](#7-danh-mục-tài-liệu-tham-khảo--bài-báo-khoa-học)

---

## 1. Tổng quan và Động lực Cải tiến

Trong các hệ thống chấm công sinh trắc học hiện đại, bài toán không dừng lại ở việc so khớp ảnh khuôn mặt mà đòi hỏi phải giải quyết đồng thời ba thách thức then chốt:
1. **Độ an toàn sinh trắc học (Security & Biometric Integrity):** Ngăn chặn triệt để các hình thức tấn công trình diễn (Presentation Attacks) như giơ ảnh in màu, phát video trên smartphone/tablet, đeo khẩu trang, hoặc dùng mặt nạ giả mạo đồng nghiệp.
2. **Độ chính xác và công bằng (Accuracy & Fairness):** Triệt tiêu tỷ lệ từ chối nhầm người thật (FRR/BPCER) và chấp nhận nhầm kẻ gian (FAR/APCER), khắc phục độ lệch nhân chủng học đối với khuôn mặt người Việt Nam/Châu Á.
3. **Độ trễ phản hồi thời gian thực (Real-time Latency & Throughput):** Đảm bảo thời gian từ lúc bấm chụp webcam tới khi nhận kết quả check-in dưới **1.0 – 1.2 giây**, đồng thời duy trì thông lượng ổn định vào giờ cao điểm đầu ca làm việc.

Tài liệu này tổng hợp cơ sở lý thuyết toán học, phân tích trực tiếp mã nguồn của dự án và đề xuất các giải pháp cải tiến mang tính khả thi cao, có số liệu thực nghiệm làm đóng góp khoa học cho đồ án tốt nghiệp.

---

## 2. Cơ sở Lý thuyết Sinh trắc học Khuôn mặt

Chuỗi xử lý sinh trắc học khuôn mặt tiêu chuẩn bao gồm 4 công đoạn khép kín:

```
┌─────────────────┐       ┌─────────────────┐       ┌──────────────────────┐       ┌─────────────────┐
│ Face Detection  │ ────► │ Face Alignment  │ ────► │  Feature Embedding   │ ────► │ Metric Matching │
│ Định vị BBox    │       │ 68 Landmarks    │       │ Vector e ∈ R^D       │       │ So sánh ngưỡng T│
└─────────────────┘       └─────────────────┘       └──────────────────────┘       └─────────────────┘
```

### 2.1. Phát hiện khuôn mặt (Face Detection)
* **HOG + Linear SVM (Mặc định trong thư viện `dlib` / `face_recognition`):**
  * Ma trận ảnh xám được phân hoạch thành các cell $8 \times 8$ pixels. Tại mỗi điểm ảnh, tính toán độ lớn gradient $|G|$ và góc hướng $\theta$:
    $$|G| = \sqrt{G_x^2 + G_y^2}, \quad \theta = \arctan\left(\frac{G_y}{G_x}\right)$$
  * Hướng gradient được lượng tử hóa vào 9 bins góc từ $0^\circ$ đến $180^\circ$. Biểu đồ HOG được chuẩn hóa theo khối (block normalization) để triệt tiêu ảnh hưởng ánh sáng, sau đó đưa qua Linear SVM trượt đa tỷ lệ.
  * *Hạn chế:* Dễ mất dấu khi khuôn mặt nghiêng quá $30^\circ$ hoặc bị che khuất (khẩu trang).
* **Deep Learning Detectors (RetinaFace, MTCNN, BlazeFace):**
  * Sử dụng Feature Pyramid Network (FPN) kết hợp Dense Anchors để phát hiện khuôn mặt ở nhiều tỷ lệ phân giải, đồng thời dự đoán 5 điểm mốc chính (2 mắt, mũi, 2 khóe miệng).

### 2.2. Căn chỉnh hình học (Face Alignment)
* **Bản chất:** Nếu không chuẩn hóa tư thế, một góc nghiêng $10^\circ$ của đầu sẽ làm phân tán các giá trị kích hoạt trong mạng nơ-ron, làm suy giảm tới **30% – 50% độ chính xác** của bộ trích xuất đặc trưng.
* **Ensemble of Regression Trees (Kazemi & Sullivan, 2014):**
  `dlib` tối ưu trực tiếp hàm mất mát bình phương khoảng cách giữa tập điểm mốc ước lượng và ground-truth bằng tầng thác cây quyết định gradient boost, định vị 68 điểm mốc chỉ trong $\approx 1.5\text{ms}$.
* **Phép biến đổi tương đồng (Similarity Transform):**
  Ước lượng ma trận Affine $M \in \mathbb{R}^{2 \times 3}$ triệt tiêu góc nghiêng (Roll $\theta$), chuẩn hóa tỷ lệ khoảng cách giữa hai đồng tử mắt về hằng số, và tịnh tiến tâm mặt về giữa khung cắt chuẩn ($150 \times 150$ hoặc $112 \times 112$).

### 2.3. Không gian biểu diễn đặc trưng (Feature Embedding & Loss Functions)
* **Siêu cầu đơn vị $\mathbb{S}^{D-1}$:**
  Ảnh căn chỉnh được đưa qua mạng nơ-ron sâu (Deep CNN) để ánh xạ phi tuyến thành vector $\mathbf{e} \in \mathbb{R}^D$ và chuẩn hóa $L_2$:
  $$\|\mathbf{e}\|_2 = \sqrt{\sum_{i=1}^D e_i^2} = 1$$
* **Sự khác biệt giữa Triplet Loss và ArcFace Loss:**
  * **Triplet Loss (`dlib` ResNet-34 128-D hiện tại):**
    $$\mathcal{L}_{triplet} = \max\left(0, \|\mathbf{e}_a - \mathbf{e}_p\|_2^2 - \|\mathbf{e}_a - \mathbf{e}_n\|_2^2 + \alpha\right)$$
    Ép khoảng cách giữa mẫu gốc (Anchor) và ảnh cùng người (Positive) nhỏ hơn khoảng cách tới người khác (Negative) một biên $\alpha$. Huấn luyện phức tạp do bùng nổ số lượng cặp $\mathcal{O}(N^3)$, vector 128-D dễ bị suy thoái khi số lượng người lớn.
  * **Additive Angular Margin Loss (ArcFace 512-D - Deng et al., 2019):**
    $$\mathcal{L}_{arc} = -\log \frac{e^{s \cos(\theta_{y_i} + m)}}{e^{s \cos(\theta_{y_i} + m)} + \sum_{j \ne y_i} e^{s \cos \theta_j}}$$
    Cộng trực tiếp một biên góc $m \approx 0.5\text{ rad} \ (\sim 28.6^\circ)$ vào góc quay $\theta$ trên siêu cầu đơn vị. ArcFace nén phương sai nội lớp cực nhỏ và tối đa hóa khoảng cách liên lớp, tạo ra không gian vector 512 chiều có năng lực phân biệt vượt trội.

### 2.4. Phân biệt đối sánh 1:1 (Verification) vs Nhận dạng 1:N (Identification)
* **Mối liên hệ toán học giữa Euclidean và Cosine Similarity:**
  Với 2 vector có $\|\mathbf{u}\| = \|\mathbf{v}\| = 1$:
  $$\|\mathbf{u} - \mathbf{v}\|_2 = \sqrt{2(1 - \cos\theta)}$$
  Hệ thống cấu hình ngưỡng Euclidean `FACE_TOLERANCE = 0.45`, tương đương với:
  $$\cos\theta \ge 1 - \frac{0.45^2}{2} = 0.89875 \iff \theta \le 26.0^\circ$$
* **Lý do chọn đối sánh 1:1:**
  * **1:1 Verification:** Xác minh tuyên bố danh tính của phiên đăng nhập JWT. Thực hiện đúng 1 phép đo khoảng cách, độ phức tạp $\mathcal{O}(1)$ ($\approx 0.05\text{ms}$).
  * **1:N Identification:** Quét tìm mặt trên toàn bộ $N$ nhân viên. Tỷ lệ nhận diện sai tổng thể tăng theo cấp số nhân:
    $$FAR_{1:N} = 1 - (1 - FAR_{1:1})^N$$
    Với $N = 1,000$ và $FAR_{1:1} = 0.1\%$, thì $FAR_{1:N} \approx 63.2\%$! Do đó, kiến trúc đối sánh 1:1 kết hợp tài khoản và Geofencing là lựa chọn an toàn tuyệt đối cho doanh nghiệp.

---

## 3. Bài toán Chống Giả mạo Sinh trắc học (PAD - ISO/IEC 30107-3)

Hệ thống triển khai mô hình phòng thủ hai lớp (Hybrid Defense):

```
                            ┌───────────────────────────────────┐
                            │    TẤN CÔNG TRÌNH DIỆN (PAI)      │
                            └─────────────────┬─────────────────┘
                                              │
                ┌─────────────────────────────┴─────────────────────────────┐
                ▼                                                           ▼
      TẦNG 1: THỤ ĐỘNG (Passive)                                  TẦNG 2: CHỦ ĐỘNG (Active)
  ├── 1. Tán xạ dưới bề mặt (Subsurface Scattering)          ├── 1. Thử thách ngẫu nhiên (Nonce Challenge)
  ├── 2. Suy giảm độ nét cạnh (Laplacian Variance)           ├── 2. Chu kỳ chớp mắt sinh lý (EAR)
  ├── 3. Vân nhiễu màn hình (Moiré Artifacts)                ├── 3. Góc quay đầu tương đối (Relative Yaw)
  └── 4. MiniFASNetV2 Crop 2.7x + Random Forest 56 đặc trưng └── 4. Chống ảnh khoét lỗ mắt (Hybrid PAD)
```

### 3.1. Chống giả mạo thụ động (Passive Liveness)
* **Khuếch tán dưới bề mặt (Subsurface Scattering) vs Phản xạ gương:**
  Da người thật là môi trường bán trong suốt; ánh sáng đi xuyên qua biểu bì, tán xạ khuếch tán bên trong hệ mao mạch rồi mới hắt ra ngoài. Ngược lại, ảnh in hoặc màn hình kính tạo phản xạ gương phẳng (Specular Reflection), gây ra các đốm lóa sáng cục bộ và dải màu bão hòa phẳng.
* **Suy giảm biến thiên cạnh (Laplacian Variance):**
  $$\sigma^2(\nabla^2 I) = \frac{1}{HW}\sum_{x,y}\left(\nabla^2 I(x,y) - \mu\right)^2$$
  Ảnh in chụp lại luôn bị suy giảm kết cấu tần số cao (lỗ chân lông, nếp nhăn vi mô). Thực nghiệm testbench của dự án chứng minh ảnh người thật có $\sigma^2 \ge 100$, trong khi ảnh in giơ trước webcam chỉ đạt $< 80$.
* **Vân nhiễu Moiré:**
  Hiện tượng giao thoa không gian giữa mạng lưới lọc Bayer của camera và ma trận sub-pixel của màn hình hiển thị tạo ra các vân sóng đặc trưng ở miền tần số cao (phân tích được qua biến đổi Fourier 2D).
* **Mô hình MiniFASNetV2 Crop Margin $2.7\times$:**
  Bắt buộc mở rộng vùng cắt gấp $2.7$ lần Bounding Box vì hơn $70\%$ manh mối của tấn công 2D nằm ở vùng biên: viền giấy A4, cạnh bezel điện thoại, hoặc ngón tay cầm ảnh.
* **Bộ phân loại Random Forest (Đúng 56 đặc trưng thực tế):**
  Mô hình tại `rf_liveness.py` tổng hợp 56 đặc trưng gồm: 2 điểm MiniFASNet, 1 phương sai Laplacian, 2 tỷ lệ che phủ mắt/miệng, 48 bins màu RGB phân tích độ lệch dải màu màn hình, 2 chỉ số chiếu sáng và 1 tỷ lệ diện tích mặt. Ngưỡng quyết định chốt tại `RF_LIVENESS_THRESHOLD = 0.65`.

### 3.2. Chống giả mạo chủ động (Active Challenge-Response)
* **Mã Nonce Token (Chống Replay Video):**
  Server sinh ngẫu nhiên một thử thách trong tập $\{ \text{chớp mắt}, \text{quay trái}, \text{quay phải} \}$ kèm `challenge_id` có $\text{TTL} = 30\text{s} - 60\text{s}$. Kẻ gian dùng video quay sẵn không thể đoán trước được yêu cầu của server.
* **Tỷ lệ mở mắt EAR (Eye Aspect Ratio):**
  $$EAR = \frac{\|p_{38} - p_{42}\|_2 + \|p_{39} - p_{41}\|_2}{2 \|p_{37} - p_{40}\|_2}$$
  Mắt bình thường có $EAR \approx 0.28 - 0.35$; khi nhắm mắt hoàn toàn $EAR < 0.18 - 0.20$. Hệ thống bắt buộc ghi nhận chu kỳ sinh lý: **Mở $\to$ Nhắm $\to$ Mở lại** trong khoảng $150\text{ms} - 400\text{ms}$ với độ giảm $\Delta EAR \ge 0.15$.
* **Chống tấn công khoét lỗ mắt:** Kẻ tấn công khoét 2 lỗ mắt trên ảnh in rồi chớp mắt thật phía sau có thể lọt qua EAR, nhưng sẽ bị chặn đứng ngay ở tầng Passive Liveness do viền cắt giấy và độ phẳng bề mặt bị MiniFASNet phát hiện.

### 3.3. Tiêu chuẩn đánh giá quốc tế (ISO/IEC 30107-3)
Báo cáo thực nghiệm luận văn cần công bố theo 3 chỉ số chuẩn:
* **APCER (Attack Presentation Classification Error Rate):** Tỷ lệ mẫu tấn công giả mạo bị phân loại nhầm thành người thật (lọt lưới kẻ gian). Mục tiêu: $APCER < 1.0\%$.
* **BPCER (Bona Fide Presentation Classification Error Rate):** Tỷ lệ mẫu người thật bị từ chối nhầm do nghi ngờ giả mạo. Mục tiêu: $BPCER < 2.0\%$.
* **ACER (Average Classification Error Rate):** Sai số phân lớp trung bình:
  $$ACER = \frac{APCER + BPCER}{2}$$

---

## 4. Phân tích Hiện trạng Codebase & Lỗ hổng Nghịch đảo Luồng (Pipeline Inversion)

### Thực trạng mã nguồn hiện tại:
* **Backend:** [CheckInController.java](file:///D:/DATN/DATT_HeThongDiemDanh/core-backend/src/main/java/com/attendance/controller/CheckInController.java) chụp buffer 3 frame, áp dụng luật đa số $\ge 2/3$ MATCH và đã có cơ chế Early-Exit tại dòng 271 (dừng ngay khi đủ 2 MATCH).
* **AI Service:** [app.py](file:///D:/DATN/DATT_HeThongDiemDanh/ai-face-service/app.py) tách riêng 2 endpoint: `/api/v1/liveness` và `/api/v1/verify-face`.

### 🔴 Lỗ hổng nghịch đảo Pipeline (Pipeline Inversion Bug):
1. Tại `CheckInController.java:263-266`, hệ thống gọi `faceAiClient.verifyLiveness(frame)` trước. Nếu kết quả không phải `MATCH`, nó ngắt ngay và **không bao giờ gọi** `verifyFaceDetailed(frame)`.
2. Tuy nhiên, bên trong route `/api/v1/liveness` tại `app.py:388-396`, mã nguồn **hoàn toàn không gọi** `check_occlusion()` và `skin_ratio()`!
3. **Hậu quả thực tế khi nhân viên đeo khẩu trang điểm danh:**
   * **Đeo khẩu trang kín:** dlib HOG không thấy mặt $\to$ `/liveness` trả ngay mã lỗi `NO_FACE` (bỏ qua cơ chế phát hiện da người `skin_ratio`). Nhân viên nhận thông báo: *"Không tìm thấy khuôn mặt"* thay vì *"Khuôn mặt đang bị che"*.
   * **Đeo khẩu trang hở:** dlib nhận diện 1 khuôn mặt, nhưng MiniFASNet và Random Forest đánh giá kết cấu vải là vật thể giả $\to$ trả về `live: false` $\to$ Backend chuyển thành lỗi `SPOOF`! Nhân viên bị cảnh báo sai: *"Phát hiện ảnh/video giả mạo!"*.
4. **Ý nghĩa cải tiến:** Việc gộp tuyến dịch vụ `POST /api/v1/verify` là điều kiện bắt buộc để **khôi phục trật tự đúng của pipeline thị giác máy tính**:
   $$\text{Detect} \longrightarrow \text{Skin Check (nếu 0 mặt)} \longrightarrow \text{Occlusion Check (nếu 1 mặt)} \longrightarrow \text{Liveness PAD} \longrightarrow \text{Embedding Match}$$

---

## 5. Chi tiết Các Giải pháp Đột phá về Kiến trúc & Thuật toán

```mermaid
sequenceDiagram
    autonumber
    participant FE as Frontend (FaceCamera.jsx)
    participant Core as Core Backend (Spring Boot)
    participant AI as AI Service (Gunicorn Workers)
    participant DB as MySQL Database
    participant Cloud as Cloudinary Storage

    FE->>Core: POST /face-check-in {frames[3], gps}
    Note over Core: 1. Kiểm tra GPS Geofence (Haversine < 1ms)
    Note over Core: 2. Lấy face_encoding từ Caffeine Cache
    loop Tối đa 3 frame (Dừng sớm khi đủ 2 MATCH)
        Core->>AI: POST /api/v1/verify {frame, known_encoding}
        Note over AI: Single-Pass Pipeline:<br/>Decode 1 lần -> Detect 1 lần<br/>Occlusion -> Liveness -> Encode 128-D
        AI-->>Core: HTTP 200 {match: true, distance: 0.28}
    end
    Note over Core: Đủ 2/3 MATCH -> Xác thực hợp lệ!
    Core->>DB: INSERT attendances (snapshot_path = NULL)
    Core-->>FE: HTTP 200 OK (UI báo Thành công ngay lập tức! ~0.8s)
    
    Note over Core,Cloud: Xử lý nền bất đồng bộ (@Async Thread Pool)
    Core-)Cloud: Nén JPEG 80% (960px) & Upload Cloudinary
    Cloud-->>Core: Trả về secure_url
    Core->>DB: UPDATE attendances SET snapshot_path = url WHERE id = attendanceId
```

### 5.1. Tuyến dịch vụ tích hợp một lượt (`POST /api/v1/verify`)
* **Nguyên lý Single-Pass:**
  1. Base64 decode sang numpy array $\to$ **1 lần duy nhất**.
  2. Resize ảnh (640px) $\to$ HOG Detection $\to$ **1 lần duy nhất**.
  3. Nếu 0 mặt: Tính `skin_ratio`. Nếu $\ge 0.03 \to$ Trả `OCCLUDED`; ngược lại trả `NO_FACE`.
  4. Nếu $>1$ mặt: Trả ngay `MULTI_FACE`.
  5. Nếu đúng 1 mặt: Kiểm tra `check_occlusion`. Nếu che miệng/mắt $\ge 0.60 \to$ Trả `OCCLUDED`.
  6. Tái sử dụng Bounding Box, crop $2.7\times \to$ MiniFASNetV2 + Random Forest $\to$ Nếu giả mạo trả `SPOOF`.
  7. Tái sử dụng Bounding Box đưa vào `face_encodings` $\to$ Đo khoảng cách Euclidean với `known_encoding` $\to$ Trả về `MATCH` / `MISMATCH`.
* **Hiệu quả:** Trên luồng bình thường (Happy Path), giảm từ 4 HTTP calls xuống **2 calls**, triệt tiêu 50% số lần chạy dlib detection lặp lại, tiết kiệm **500ms – 800ms**.

### 5.2. Kiến trúc tải ảnh snapshot bất đồng bộ (`@Async` Thread Pool)
* **Vấn đề:** Hiện tại `FileStorageService.saveSnapshot` tải ảnh trực tiếp lên Cloudinary ngay trong luồng HTTP request chính, khiến nhân viên phải chờ từ $800\text{ms} - 2000\text{ms}$ chỉ để đẩy ảnh lên mạng Internet.
* **Giải pháp:** Chỉnh sửa luồng lưu CSDL trong `CheckInController`:
  1. Lưu bản ghi `Attendance` trước với `snapshot_path = NULL` để lấy `attendanceId`.
  2. Trả phản hồi thành công về giao diện người dùng ngay lập tức ($< 0.8\text{s}$).
  3. Bắn sự kiện upload ảnh sang một Thread Pool chuyên dụng (`@Async("snapshotUploadExecutor")`): nén ảnh JPEG 80% (kích thước 960px), upload lên Cloudinary, và cập nhật lại trường `snapshot_path` theo `attendanceId`.

### 5.3. Bộ lọc biên phía trình duyệt (Client-side Edge Pre-filtering)
* **Giải pháp:** Tích hợp kiểm tra độ nét ma trận ảnh (Laplacian variance) trên HTML5 Canvas nhỏ ($160 \times 120$ pixels, $< 10\text{ms}$) trực tiếp trong `FaceCamera.jsx`.
* Chỉ chụp và gửi về server khi ảnh đạt độ ổn định và khuôn mặt nằm đúng khung elip. Loại bỏ 100% request rác do lỗi nhòe rung lắc trước khi chạm tới server.

### 5.4. Lựa chọn khung hình tối ưu (Best-Frame Selection)
* Thay vì lưu frame đầu tiên khớp làm snapshot bằng chứng, tính chỉ số chất lượng khung hình:
  $$QualityScore = \sigma^2(\nabla^2 I_{crop}) \times \frac{\text{Area}(bbox)}{\text{Area}(Image)} \times (1.0 - |0.5 - \text{Brightness}|)$$
* Lưu frame có điểm cao nhất để ảnh đối soát của nhà quản lý luôn rõ nét nhất.

### 5.5. Cấu hình Gunicorn Multi-Worker CPU-bound chuẩn xác
* **Đính chính:** Không dùng công thức I/O $2 \times CPUs + 1$ vì dlib và numpy ngốn 100% CPU core. Cấu hình quá nhiều worker sẽ gây nghẽn đổi ngữ cảnh (context-switch thrashing) và tràn RAM container.
* **Cấu hình chuẩn trong `Dockerfile`:**
  ```dockerfile
  CMD ["gunicorn", "-w", "2", "-b", "0.0.0.0:5000", "--worker-class", "sync", "--timeout", "60", "app:app"]
  ```
  Đặt số workers xấp xỉ số CPU core vật lý (2 đến 4 workers), mỗi worker là một tiến trình OS riêng biệt giúp phá vỡ rào cản Global Interpreter Lock (GIL) của Python.

### 5.6. Lớp trừu tượng `FaceEmbedder` sẵn sàng nâng cấp ArcFace
* Tạo lớp giao diện `FaceEmbedder(Protocol)` trong Python. Khi cần nâng cấp từ dlib 128-D sang ArcFace 512-D (để nhận diện tốt hơn người Việt và các cặp họ hàng), Backend và Database hoàn toàn không phải sửa đổi cấu trúc.

### 5.7. Bộ nhớ đệm Caffeine Cache cho Vector khuôn mặt
* Cấu hình Caffeine Cache lưu danh sách `List<Double>` của nhân viên trên RAM Backend theo `userId` (TTL 12h, `@CacheEvict` khi đăng ký lại mặt). Giảm tải chu kỳ phân tích cú pháp chuỗi JSON ở mỗi lần điểm danh.

---

## 6. Bảng Đánh giá & So sánh Chỉ số Định lượng

| Tiêu chí kỹ thuật | Hệ thống hiện tại | Sau cải tiến toàn diện | Mức độ cải thiện |
|---|---|---|---|
| **Số HTTP calls AI (Happy Path)** | **4 round-trips** (2 frame $\times$ 2 call) | **2 round-trips** (2 frame $\times$ 1 call `/verify`) | **Giảm 50% số cuộc gọi** |
| **Số lần chạy dlib detection CPU** | **4 lần** (bị lặp lại vô ích) | **2 lần duy nhất** (tái sử dụng bbox) | **Tiết kiệm 50% CPU load** |
| **Thời gian phản hồi UI (Latency)** | **2.5s – 4.0s** (chặn bởi Cloudinary upload) | **0.8s – 1.2s** (Async Cloudinary + Route gộp) | **Nhanh hơn gấp 3 lần** |
| **Đeo khẩu trang kín** | Báo nhầm `NO_FACE` (do bypass `skin_ratio`) | Nhận diện chính xác `OCCLUDED` | **Báo đúng bệnh cho người dùng** |
| **Đeo khẩu trang hở** | Báo nhầm `SPOOF` ("Phát hiện giả mạo") | Nhận diện đúng `OCCLUDED` (tháo khẩu trang) | **Tránh hoang mang cho nhân viên** |
| **Kích thước ảnh gửi đi** | 50KB – 80KB (đã nén 640x480 ở React) | Giữ nguyên 50KB – 80KB (tối ưu đường truyền) | **Đạt chuẩn băng thông nhẹ** |
| **Năng lực phục vụ đồng thời** | Kém (Flask dev server đơn tiến trình) | Cao (Gunicorn 2–4 workers theo CPU core) | **Chống nghẽn đầu ca làm việc** |
| **Độ tin cậy chống giả mạo** | Chỉ có Random Forest thụ động | Hai lớp: MiniFASNet/RF + Active Challenge | **Đạt chuẩn an ninh sinh trắc học** |

---

## 7. Danh mục Tài liệu Tham khảo & Bài báo Khoa học

Dưới đây là các tài liệu tiêu chuẩn quốc tế và bài báo khoa học chính thức được sử dụng làm cơ sở lý thuyết và đối sánh thực nghiệm trong đồ án:

### 1. Nhận diện Khuôn mặt & Hàm mất mát (Face Recognition & Loss Functions)
* **[ArcFace (CVPR 2019)]** Deng, J., Guo, J., Xue, N., & Zafeiriou, S. (2019). *ArcFace: Additive Angular Margin Loss for Deep Face Recognition*. IEEE/CVF Conference on Computer Vision and Pattern Recognition (CVPR).  
  Link Arxiv: [https://arxiv.org/abs/1801.07698](https://arxiv.org/abs/1801.07698)
* **[FaceNet (CVPR 2015)]** Schroff, F., Kalenichenko, D., & Philbin, J. (2015). *FaceNet: A Unified Embedding for Face Recognition and Clustering*. IEEE Conference on Computer Vision and Pattern Recognition (CVPR).  
  Link Arxiv: [https://arxiv.org/abs/1503.03832](https://arxiv.org/abs/1503.03832)
* **[CosFace (CVPR 2018)]** Wang, H., et al. (2018). *CosFace: Large Margin Cosine Loss for Deep Face Recognition*. IEEE/CVF CVPR.  
  Link Arxiv: [https://arxiv.org/abs/1801.09414](https://arxiv.org/abs/1801.09414)

### 2. Căn chỉnh & Điểm mốc Khuôn mặt (Alignment & Landmarks)
* **[One Millisecond Face Alignment (CVPR 2014)]** Kazemi, V., & Sullivan, J. (2014). *One Millisecond Face Alignment with an Ensemble of Regression Trees*. IEEE Conference on Computer Vision and Pattern Recognition (CVPR).  
  Link Paper: [CVPR 2014 OpenAccess PDF](https://openaccess.thecvf.com/content_cvpr_2014/papers/Kazemi_One_Millisecond_Face_2014_CVPR_paper.pdf)

### 3. Chống Giả mạo & Tiêu chuẩn Quốc tế (Presentation Attack Detection & Standards)
* **[Tiêu chuẩn ISO/IEC 30107-3:2017]** International Organization for Standardization. *Information technology — Biometric presentation attack detection — Part 3: Testing and reporting*.  
  Link Tiêu chuẩn: [https://www.iso.org/standard/67381.html](https://www.iso.org/standard/67381.html)
* **[Silent-Face-Anti-Spoofing & MiniFASNet]** Minivision AI Team. *Silent-Face-Anti-Spoofing: MiniFASNet Architecture for Real-time Presentation Attack Detection*.  
  Kho mã nguồn & Tài liệu: [https://github.com/minivision-ai/Silent-Face-Anti-Spoofing](https://github.com/minivision-ai/Silent-Face-Anti-Spoofing)
* **[CelebA-Spoof Dataset (ECCV 2020)]** Zhang, Y., et al. (2020). *CelebA-Spoof: Large-Scale Face Anti-Spoofing Dataset with Rich Annotations*. European Conference on Computer Vision (ECCV).  
  Link Arxiv: [https://arxiv.org/abs/2007.12342](https://arxiv.org/abs/2007.12342)
* **[Phát hiện Chớp mắt EAR (CVWW 2016)]** Soukupová, T., & Čech, J. (2016). *Real-Time Eye Blink Detection using Facial Landmarks*. 21st Computer Vision Winter Workshop (CVWW).  
  Link Paper: [CVWW 2016 PDF](https://vision.fe.uni-lj.si/cvww2016/proceedings/papers/05.pdf)

### 4. Độ lệch Nhân chủng học & Phân đoạn Da (Biometric Bias & Skin Segmentation)
* **[RFW Dataset (ICCV 2019)]** Wang, M., et al. (2019). *Racial Faces in the Wild: Reducing Bias in Facial Recognition*. IEEE/CVF International Conference on Computer Vision (ICCV).  
  Link Arxiv: [https://arxiv.org/abs/1908.09643](https://arxiv.org/abs/1908.09643)
* **[Phân đoạn Màu da YCbCr (IEEE TCSVT 1999)]** Chai, D., & Ngan, K. N. (1999). *Face segmentation using skin-color map in videophone applications*. IEEE Transactions on Circuits and Systems for Video Technology.  
  Link IEEE: [https://ieeexplore.ieee.org/document/764892](https://ieeexplore.ieee.org/document/764892)

### 5. Hạ tầng & Xử lý Đồng thời (Architecture & High Concurrency)
* **[Gunicorn Architecture & Worker Model]** Gunicorn Documentation. *Design & Concurrency Model for Python WSGI*.  
  Link Tài liệu: [https://docs.gunicorn.org/en/stable/design.html](https://docs.gunicorn.org/en/stable/design.html)
* **[Spring Boot Asynchronous Execution]** Spring Guides. *Creating Asynchronous Methods using @Async and ThreadPoolTaskExecutor*.  
  Link Hướng dẫn: [https://spring.io/guides/gs/async-method](https://spring.io/guides/gs/async-method)
