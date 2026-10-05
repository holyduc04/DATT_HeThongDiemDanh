# Kiến trúc phát triển: Độ chính xác · Lưu trữ · Tốc độ xử lý ảnh

> Tài liệu kiến trúc — không phải kế hoạch triển khai chi tiết từng task. Mục tiêu: cho ba trục cải
> tiến (nhận diện chính xác hơn, tối ưu lưu trữ ảnh, xử lý ảnh nhanh hơn) một bộ khung thống nhất,
> dùng được cả để viết chương kiến trúc trong luận văn lẫn làm nền khi bắt tay implement từng phần.
> Song song với `docs/face-verification-memory.md` (case memory chi tiết C1-C9) — tài liệu này không
> thay thế case memory, mà sắp xếp lại các case còn dở (C4/C5/C6) và hai trục mới (lưu trữ, tốc độ)
> vào cùng một kiến trúc mục tiêu. Ngày viết: 2026-09-16.

## 0. Nguyên tắc thiết kế

1. **Tăng dần trên nền hiện tại, không đại phẫu.** `app.py` và luồng `CheckInController` đang chạy
   đúng cho C1/C2/C3/C8 (đã ✅ theo case memory) — không viết lại, chỉ thêm/bọc. Mỗi thay đổi khoanh
   vùng nhỏ, test/rollback độc lập được, giống cách C4 hiện đang được thử ở `testbench/` trước khi
   đụng service thật.
2. **Không chốt model nhận diện trong tài liệu này.** dlib 128-D hiện tại có thể đổi sang
   ArcFace/InsightFace 512-D sau (hướng 03 trong `docs/danh-gia-datt-va-huong-do-an.md`), nhưng đó là
   một quyết định cần benchmark riêng, không phải phần của kiến trúc. Kiến trúc chỉ có trách nhiệm
   **để ngỏ chỗ đổi** mà không phải sửa lại backend/DB/route khi đổi model (§2.1).
3. **Thứ tự xử lý ảnh đã chốt trong case memory không đổi:** detect tất cả mặt → liveness từng mặt →
   loại mặt spoof → còn đúng 1 mặt live mới verify 1:1 (0 hoặc >1 mặt live đều reject). Mọi tối ưu
   tốc độ ở đây đều giữ nguyên thứ tự này, chỉ gộp số lần gọi mạng/số lần detect lặp lại.
4. **Ba trục không đánh đổi lẫn nhau theo hướng xấu:** tối ưu lưu trữ không được làm giảm chất lượng
   ảnh enroll (nguồn gốc vector) hay ảnh bằng chứng tới mức không soi được; tối ưu tốc độ không được
   bỏ bước liveness/verify nào.

---

## 1. Kiến trúc hiện tại (baseline)

```
FE (employee_dashboard.html): chụp 3 frame cách nhau ~300ms
  → POST /api/v1/attendance/face-check-in|out  { frames[] , gps }
  → CheckInController.verifyFrames()  [early-exit ≥2/3 MATCH]
        với mỗi frame (tối đa 3):
          1. POST ai-face-service /api/v1/liveness     → decode → detect → crop 2.7× → MiniFASNetV2
          2. nếu live: POST ai-face-service /api/v1/verify-face → decode → detect (LẶP LẠI) → dlib encode → face_distance
  → match → FileStorageService.saveSnapshot() upload ĐỒNG BỘ lên Cloudinary (chặn response)
  → AttendanceService tính status → trả response
```

**Ba điểm nghẽn cụ thể đã xác nhận trong mã nguồn hiện tại (2026-09-16):**

| # | Vị trí | Vấn đề |
|---|---|---|
| 1 | `FaceAiClient.verifyLiveness` ([FaceAiClient.java:124-156](../core-backend/src/main/java/com/attendance/service/FaceAiClient.java#L124-L156)) + `verifyFaceDetailed` ([:168-202](../core-backend/src/main/java/com/attendance/service/FaceAiClient.java#L168-L202)) | 2 HTTP call riêng/frame, mỗi call tự detect mặt lại từ đầu → tối đa 3 frame × 2 = 6 round-trip, 6 lần detect cho 1 lượt check-in |
| 2 | `FileStorageService.saveSnapshot` ([FileStorageService.java:18-47](../core-backend/src/main/java/com/attendance/service/FileStorageService.java#L18-L47)) | upload thẳng bytes decode từ base64, không resize/nén; gọi đồng bộ trong luồng request, chặn response tới khi Cloudinary trả về |
| 3 | `ai-face-service/Dockerfile:24` (`CMD ["python", "app.py"]`), `requirements.txt` không có `gunicorn` | Flask dev server, đơn tiến trình → nhiều nhân viên check-in cùng lúc (giờ cao điểm) bị xử lý tuần tự dù máy nhiều core |

Đây là ba chỗ chính mà kiến trúc bên dưới nhắm vào.

---

## 2. Trục 1 — Độ chính xác

### 2.1 Bọc phần model qua một interface mỏng (để ngỏ, không chọn model)

Thêm một lớp trừu tượng tối thiểu trong `ai-face-service`, tách "biết mặt là gì" khỏi "so 2 vector":

```python
class FaceEmbedder(Protocol):
    def detect_faces(self, image) -> list[BoundingBox]
    def encode(self, image, bbox) -> list[float]     # độ dài vector không cố định — 128-D hôm nay
    def distance(self, enc1: list[float], enc2: list[float]) -> float
```

`DlibEmbedder` (hiện tại, `face_recognition`) là implementation duy nhất bây giờ. Route Flask
(`/api/v1/extract-face`, `/api/v1/verify-face`, route gộp mới ở §2.2) gọi qua interface này thay vì
gọi thẳng `face_recognition.*`. Khi có quyết định đổi model, chỉ viết thêm một class mới — không đụng
route, không đụng backend, không đụng schema DB.

**Vì sao backend không cần đổi gì:** `FaceAiClient` và cột `users.face_encoding` (TEXT JSON) đã không
quan tâm thuật toán hay số chiều vector — chỉ chuyển tiếp mảng số. Đây là ranh giới đúng sẵn có từ
thiết kế microservice hiện tại (Java lo nghiệp vụ, Python lo thị giác máy tính); §2.1 chỉ làm rõ ranh
giới đó cũng nên tồn tại **bên trong** `ai-face-service`, không chỉ ở mức HTTP.

### 2.2 Gộp detect→liveness→verify thành một request/frame

Thêm route mới `POST /api/v1/verify` nhận `{image_base64, known_encoding}`, chạy nội bộ đúng thứ tự
đã chốt (detect → liveness → filter live → encode → distance) và trả một kết quả duy nhất kèm mã lỗi
(`SPOOF|NO_FACE|MULTI_FACE|OCCLUDED|MATCH|MISMATCH`). `verifyFrames` ở backend gọi route này thay vì
2 route cũ. Giữ nguyên `/api/v1/liveness` và `/api/v1/verify-face` (không phá client cũ/testbench),
nhưng cả ba route dùng chung các hàm nội bộ (detect một lần, tái sử dụng bbox) để không lặp logic.

Lợi ích kép: giảm round-trip + detect lặp (trục tốc độ, §4.1), **và** dồn việc "phải gọi đúng thứ tự"
vào một chỗ trong AI service thay vì để backend tự orchestrate 2 lần gọi theo đúng thứ tự — giảm bề
mặt lỗi nếu sau này có thêm client gọi sai thứ tự.

### 2.3 Vị trí của các case đang dở trong kiến trúc này

Không đổi kế hoạch đã chốt ở `docs/face-verification-memory.md`, chỉ định vị chúng vào layer nào:

| Case | Việc | Chạm vào phần nào ở §2.1/§2.2 |
|---|---|---|
| C4 (🧪 đang thử ở testbench) | Merge `liveness.py` vào service chính thức | Trở thành 1 bước trong route gộp `/api/v1/verify` (§2.2), không còn là route riêng cần backend gọi tuần tự |
| C5 (⏳ sau C4) | Challenge-response (blink/turn) | Thêm sau khi `FaceEmbedder` (§2.1) tồn tại — hàm `verify_challenge` cũng nên nhận ảnh qua interface đó để nhất quán |
| C6 (⏳ song song C4) | Đo FAR/FRR, chốt ngưỡng | Không đổi phương pháp; đo lại trên route gộp mới trước khi chốt số cuối |

### 2.4 Ngoài phạm vi trục này

Đổi model lõi (dlib → ArcFace/InsightFace), 1:N + FAISS/pgvector, bảng audit lưu `distance` +
`liveness_score` mỗi lượt verify — đều là đề xuất có sẵn trong case memory (mục 4) hoặc đánh giá đồ
án (hướng 03), nhưng không nằm trong tài liệu kiến trúc này theo đúng phạm vi đã chốt với người dùng.

---

## 3. Trục 2 — Lưu trữ (dung lượng/chi phí Cloudinary)

Hiện tại **không** có bước resize/nén nào: `saveSnapshot` decode base64 rồi upload thẳng bytes gốc.
Ảnh webcam gốc thường 1-3MB (giới hạn hiện tại 4MB, `AI_SERVICE_MAX_IMAGE_BYTES`).

### 3.1 Nén/resize trước khi upload

Thêm một bước xử lý ảnh trong `saveSnapshot` (Java, trước khi gọi `cloudinary.uploader().upload`):
resize cạnh dài về một mức cố định đủ để soi bằng mắt khi đối soát (đề xuất ~960px — số cụ thể cần
so sánh trực quan trước/sau, không chốt cứng ở tài liệu này) + nén JPEG chất lượng vừa phải. Áp dụng
cho **snapshot check-in/out** (folder `attendance-system/snapshots/`) — vì đây là ảnh chụp nhiều
lần/ngày/người. **Không** áp dụng cho avatar enroll (folder `.../employees/`): ảnh này chỉ upload một
lần/người và admin có thể cần xem rõ để đối chiếu thủ công khi có tranh chấp.

Song song, thêm tham số upload Cloudinary `quality: "auto:eco"` và `fetch_format: "auto"` để Cloudinary
tự chọn định dạng nhẹ (WebP/AVIF) khi *serve* ảnh cho trình duyệt hỗ trợ, không ảnh hưởng ảnh gốc lưu.

### 3.2 Chính sách lưu giữ (retention)

Snapshot là bằng chứng đối soát công/lương — không cần giữ vô thời hạn. Đề xuất kiến trúc: một
scheduled job (cùng mô hình với `AttendanceScheduler`) quét các bản ghi `attendances` cũ hơn N ngày,
gọi Cloudinary API xoá theo `public_id`, rồi đánh dấu bản ghi đã purge (không xoá row, chỉ xoá ảnh).
**Số ngày N là quyết định nghiệp vụ** (phụ thuộc chu kỳ lương + thời hạn khiếu nại của công ty demo),
không chốt trong tài liệu kiến trúc — cần hỏi lại khi triển khai. Avatar enroll không nằm trong chính
sách này (giữ vĩnh viễn, còn dùng cho re-enroll/đối chiếu).

### 3.3 Đo đạc

Cloudinary trả field `bytes` trong response mỗi lần upload — log lại (đã có `uploadResult` trong tay ở
`saveSnapshot`) để so sánh dung lượng trung bình/ảnh trước và sau khi áp dụng §3.1. Đây là số liệu
đưa thẳng vào luận văn được (giảm bao nhiêu % dung lượng, quy đổi chi phí lưu trữ ước tính).

---

## 4. Trục 3 — Tốc độ xử lý ảnh (end-to-end)

Phạm vi: toàn bộ từ lúc webcam chụp tới lúc user nhận kết quả, đúng với ràng buộc NF1 (<5s) đã ghi
trong case memory.

### 4.1 Gộp request AI service (đã mô tả ở §2.2)

Tác động trực tiếp nhất: giảm tối đa 6 round-trip + 6 lần detect (3 frame × 2 call) xuống tối đa 3
round-trip + 3 lần detect (3 frame × 1 call gộp). Early-exit hiện có (`verifyFrames`, dừng khi đủ
2/3 MATCH hoặc chắc chắn reject) vẫn áp dụng y nguyên trên route gộp.

### 4.2 Upload Cloudinary bất đồng bộ

`saveSnapshot` hiện chặn response tới khi Cloudinary xử lý xong. Đổi: verify xong → tính status → trả
response cho user ngay; upload ảnh chạy nền (Spring `@Async` + thread pool riêng), cập nhật
`snapshot_path`/`snapshot_out_path` sau khi hoàn tất. Đánh đổi: có một cửa sổ ngắn bản ghi attendance
tồn tại với `snapshot_path = null` trước khi job nền cập nhật — chấp nhận được vì hệ thống đã có sẵn
tiền lệ tương tự (Cloudinary lỗi hiện tại cũng trả `null` mà không chặn nghiệp vụ chính, theo
`docs/face-verification-memory.md` mục 0).

### 4.3 Gunicorn cho `ai-face-service`

`Dockerfile:24` hiện chạy `python app.py` — Flask dev server đơn tiến trình. Đổi `CMD` sang gunicorn
với N worker process (N ≈ số CPU core của container). Vì detect/encode/liveness đều CPU-bound và dlib
giữ GIL khi chạy, chỉ tăng worker (multi-process) mới tận dụng được nhiều core cho các request đến
đồng thời — tăng thread trong 1 process Flask dev server không giúp gì ở đây. Cần thêm `gunicorn` vào
`requirements.txt`.

### 4.4 Giảm kích thước ảnh trước detect

Ảnh webcam gốc thường lớn hơn mức cần cho HOG detector + 68 landmarks của dlib chạy hiệu quả. Downscale
về một cạnh chuẩn (đề xuất khoảng 640px, cần đo thực tế) trước bước detect — trong AI service (không
cần đổi FE, giữ ảnh gốc cho snapshot). Giảm thời gian detect/encode trên CPU mà không đổi độ chính xác
đáng kể (landmarks vẫn đủ điểm ở kích thước này).

### 4.5 Cache parse `face_encoding`

`CheckInController` hiện parse JSON `face_encoding` (Jackson `objectMapper.readValue`) mỗi lần verify.
Có thể cache theo `userId` trong bộ nhớ, invalidate khi user re-enroll (đổi `face_encoding`). Lợi ích
nhỏ so với 4.1-4.4 (JSON parse vốn rẻ) — liệt kê để đầy đủ, không phải ưu tiên.

---

## 5. Kiến trúc mục tiêu (sau khi áp dụng)

```
FE: chụp 3 frame ~300ms cách nhau (giữ nguyên, không đổi FE cho §4.1-4.3)
  → POST /api/v1/attendance/face-check-in|out { frames[], gps }
  → CheckInController.verifyFrames()  [early-exit ≥2/3, giữ nguyên luật vote]
        với mỗi frame (tối đa 3, dừng sớm khi đủ):
          1 lần POST ai-face-service /api/v1/verify  (gunicorn, N worker)
              → decode → downscale (§4.4) → detect 1 lần → liveness (FaceEmbedder §2.1)
              → nếu live: encode → distance → MATCH/MISMATCH
  → match → trả response NGAY (status đã tính xong)
  → (song song, nền) upload Cloudinary: resize+nén (§3.1) → snapshot_path cập nhật sau
  → (định kỳ, tách rời) job retention xoá snapshot cũ hơn N ngày (§3.2)
```

---

## 6. Đo đạc & kiểm chứng

| Trục | Phương pháp | Số liệu đầu ra |
|---|---|---|
| Chính xác | Giữ nguyên phương pháp C6 (genuine/impostor set, quét ngưỡng, ROC/EER) đã có ở `testbench/far_frr_report.py`, chạy lại trên route gộp `/api/v1/verify` trước khi chốt số cuối | FAR/FRR/EER, đường cong ROC |
| Tốc độ | Log timestamp từng chặng (nhận request → detect xong → liveness xong → encode xong → trả response; upload nền riêng) ở cả AI service và backend, đo trước/sau §4.1-4.4 | Latency trung bình/P95 từng chặng, so sánh trước/sau |
| Lưu trữ | Log field `bytes` của Cloudinary mỗi upload, trước/sau §3.1 | % giảm dung lượng trung bình/ảnh, ước tính tiết kiệm chi phí |

---

## 7. Lộ trình đề xuất

Không bắt buộc đúng thứ tự, nhưng nhóm theo rủi ro để làm phần an toàn trước. Mỗi phase vẽ đúng luồng
xử lý **tại thời điểm đó** (tích luỹ dần từ baseline ở §1 tới kiến trúc mục tiêu ở §5) — phần in đậm/
ghi chú `MỚI` trong mỗi sơ đồ là thứ vừa thêm so với phase trước.

### Phase 1 — rủi ro thấp, không đụng luồng verify chính xác

§3.1 (nén/resize snapshot) · §4.3 (gunicorn) · §4.5 (cache encoding). Thứ tự gọi AI service và tính
đồng bộ của upload **giữ nguyên như baseline** — chỉ đổi cách xử lý bên trong từng bước.

```mermaid
sequenceDiagram
    participant FE as FE (employee_dashboard.html)
    participant BE as CheckInController
    participant AI as ai-face-service<br/>(MỚI: gunicorn N worker, §4.3)
    participant CL as Cloudinary

    FE->>BE: POST face-check-in { frames[≤3], gps }
    Note over BE: MỚI (§4.5): lấy face_encoding từ cache theo userId<br/>thay vì parse JSON mỗi lần
    loop mỗi frame (early-exit ≥2/3 MATCH, như cũ)
        BE->>AI: POST /api/v1/liveness
        AI-->>BE: live / spoof
        BE->>AI: POST /api/v1/verify-face
        AI-->>BE: match / mismatch
    end
    BE->>BE: tính status (như cũ)
    Note over BE: MỚI (§3.1): resize + nén ảnh trước khi upload
    BE->>CL: upload snapshot (vẫn ĐỒNG BỘ, chưa đổi ở phase này)
    CL-->>BE: secure_url
    BE-->>FE: response
```

### Phase 2 — đụng luồng verify, cần test kỹ trước khi thay route cũ

§2.2 (route gộp `/api/v1/verify`) · §4.2 (upload async) · §4.4 (downscale trước detect). Đây là phase
đổi **topology** của luồng: 2 call/frame → 1 call/frame, và response không còn đợi Cloudinary.

```mermaid
sequenceDiagram
    participant FE as FE
    participant BE as CheckInController
    participant AI as ai-face-service (gunicorn)
    participant Async as MỚI: thread nền (@Async, §4.2)
    participant CL as Cloudinary

    FE->>BE: POST face-check-in { frames[≤3], gps }
    loop mỗi frame (early-exit ≥2/3, luật vote như cũ)
        BE->>AI: MỚI: POST /api/v1/verify (§2.2 — gộp 1 call thay vì 2)
        Note over AI: decode → MỚI: downscale (§4.4) → detect 1 lần<br/>→ liveness → encode → distance
        AI-->>BE: MATCH / MISMATCH / SPOOF / NO_FACE / MULTI_FACE / OCCLUDED
    end
    BE->>BE: tính status
    BE-->>FE: MỚI: response trả NGAY (không đợi Cloudinary, §4.2)
    BE->>Async: giao việc upload snapshot
    Async->>CL: upload (resize/nén như Phase 1)
    CL-->>Async: secure_url
    Async->>BE: update snapshot_path (bất đồng bộ)
```

### Phase 3 — đúng thứ tự đã chốt ở case memory, làm cùng lúc để không sửa 2 lần

§2.1 (interface `FaceEmbedder`, làm cùng lúc merge C4 vì cả hai đều sửa cùng vùng code) → C4 chính
thức → C5 (challenge) → C6 (đo số cuối trên kiến trúc mới). Đây là phase tái cấu trúc **nội bộ**
`ai-face-service` (route `/api/v1/verify` bên ngoài không đổi) và bổ sung route mới cho C5.

```mermaid
flowchart TD
    subgraph AI["ai-face-service — /api/v1/verify (route không đổi so với Phase 2)"]
        Din[decode + downscale] --> Det["detect_faces() — MỚI: qua FaceEmbedder"]
        Det --> Live["liveness từng mặt (MiniFASNetV2)"]
        Live --> Chk{"đúng 1 mặt live?"}
        Chk -- không --> Rej["reject: SPOOF / MULTI_FACE / NO_FACE"]
        Chk -- có --> Enc["encode() — MỚI: qua FaceEmbedder"]
        Enc --> Dist["distance() — MỚI: qua FaceEmbedder"]
        Dist --> Out["MATCH / MISMATCH"]
    end

    subgraph FE_["MỚI (§2.1): interface FaceEmbedder — chưa chọn model"]
        Impl["DlibEmbedder (implementation duy nhất, dùng face_recognition)"]
    end
    Det -.implement bởi.-> Impl
    Enc -.implement bởi.-> Impl
    Dist -.implement bởi.-> Impl

    subgraph C5box["MỚI: C5 — challenge-response"]
        FE2["FE: hướng dẫn hành động 5s"] --> ChEp["POST /attendance/challenge"]
        ChEp --> ChTbl[("bảng face_challenges<br/>challenge_id, action, expires_at, used")]
        FE2 --> VC["verify_challenge()<br/>dùng chung FaceEmbedder + landmarks"]
    end
```

### Phase 4 — cần chốt số nghiệp vụ trước khi làm

§3.2 (retention — cần HR/người hướng dẫn chốt N ngày). Job độc lập, không nằm trong luồng check-in/
check-out, chạy định kỳ tách rời khỏi request người dùng.

```mermaid
sequenceDiagram
    participant Sched as MỚI: Scheduled Job (retention)
    participant DB as MySQL (attendances)
    participant CL as Cloudinary

    loop định kỳ (vd 1 lần/ngày, giống mô hình AttendanceScheduler)
        Sched->>DB: SELECT bản ghi có snapshot, created_at < now - N ngày, chưa purge
        DB-->>Sched: danh sách public_id
        loop mỗi bản ghi
            Sched->>CL: destroy(public_id)
            CL-->>Sched: ok
            Sched->>DB: UPDATE snapshot_path=NULL, purged=true
        end
    end
```

---

## 8. Rủi ro & đánh đổi

| Thay đổi | Rủi ro | Giảm thiểu |
|---|---|---|
| §2.2 route gộp | Route mới có thể có bug logic khác route cũ dù dùng chung hàm nội bộ | Giữ route cũ song song, test A/B bằng testbench trước khi backend chuyển hẳn |
| §4.2 upload async | `snapshot_path` null tạm thời; nếu job nền lỗi, bằng chứng ảnh mất mà admin không biết ngay | Log lỗi upload nền riêng, có thể thêm cờ `snapshot_pending` để phân biệt "đang upload" với "Cloudinary lỗi thật" |
| §4.3 gunicorn nhiều worker | Mỗi worker load riêng model dlib/MiniFASNet → tăng RAM theo số worker | Chọn N vừa phải (2-4), đo RAM thực tế trước khi tăng thêm |
| §3.1 nén ảnh | Nén quá tay làm ảnh bằng chứng không đủ rõ để đối soát | So sánh trực quan trước/sau ở vài mức chất lượng, chốt bằng mắt trước khi áp dụng |
| §3.2 retention | Xoá nhầm ảnh đang trong thời gian tranh chấp lương | N ngày phải lớn hơn chu kỳ chốt lương + thời hạn khiếu nại thực tế của công ty |

---

## 9. Ngoài phạm vi tài liệu này

Đã cân nhắc nhưng không đưa vào kiến trúc lần này (theo đúng phạm vi đã chốt):

- Đổi model lõi dlib → ArcFace/InsightFace (hướng 03, `docs/danh-gia-datt-va-huong-do-an.md`) — quyết
  định cần benchmark riêng trên dữ liệu người Việt, §2.1 đã chuẩn bị sẵn chỗ để đổi khi có quyết định.
- Đổi cách lưu vector trong MySQL (vẫn giữ TEXT JSON) — 1:N/FAISS/pgvector nằm ngoài scope 1:1 hiện tại.
- Bảng audit `distance` + `liveness_score` mỗi lượt verify (đề xuất sẵn ở case memory mục 4) — không
  chọn đưa vào lần rà soát lưu trữ này.
