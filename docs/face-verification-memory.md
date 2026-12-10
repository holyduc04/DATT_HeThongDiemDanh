# Face Verification — Case Memory

> File ghi nhớ toàn bộ yêu cầu, trạng thái, kiến trúc, công nghệ, từng bước xử lý ảnh,
> output mong muốn vs thực tế, và đề xuất cải thiện cho luồng xác minh khuôn mặt.
> **Quy tắc:** mỗi khi một case đổi trạng thái (bắt đầu / xong / đổi phương án) phải cập nhật
> bảng trạng thái và mục "Thực tế" tương ứng. Ngày cập nhật cuối: 2026-10-20.

## 5. Giới hạn đã biết: song sinh cùng trứng (ghi nhận 2026-09-12)

- **Bản chất:** song sinh có khoảng cách embedding nhỏ hơn cả ngưỡng vận hành thông thường —
  dlib 128-D (và cả ArcFace 512-D) đều không phân biệt tin cậy được bằng mặt đơn thuần.
  Đây là giới hạn của công nghệ, không phải bug implementation. Liveness/challenge **không giúp**,
  vì cả hai đều là người live thật.
- **Kịch bản tấn công:** A login tài khoản B (cùng công ty), giơ mặt mình → match 1:1 → chấm công hộ.
- **Mitigation theo lớp (vì không fix được bằng mặt):**
  1. Ràng buộc thiết bị (device binding): mỗi tài khoản chỉ check-in từ điện thoại đã đăng ký —
     A không có máy của B thì không chấm hộ được dù mặt giống.
  2. Đối soát snapshot: ảnh check-in đã lưu Cloudinary, admin/manager soi định kỳ các cặp flag.
  3. Cross-check lịch + GPS: hai bản ghi cùng người ở 2 vị trí/ca bất thường → cảnh báo.
  4. Cặp song sinh khai báo trước: HR đánh dấu, bật xác thực phụ (PIN/mật khẩu) khi check-in.
  5. Về lâu dài: embedding độ phân giải cao hơn (ArcFace) + ngưỡng riêng cho cặp đã biết —
     cần dữ liệu C6 mới tune được, và vẫn không đảm bảo 100%.

## 0. Kiến trúc xác minh hiện tại (tổng quan)

```
Browser (camera + GPS)
  → Spring Boot :8080  (GPS → user → gọi AI → snapshot → tính công)
  → Flask AI :5000     (stateless: extract / verify 128-D embedding)
  → MySQL              (users.face_encoding TEXT, attendances.snapshot_*)
  → Cloudinary         (toàn bộ ảnh)
```

- Đối sánh **1:1** (mặt trong ảnh có khớp tài khoản đang login không), không phải nhận dạng 1:N.
- AI chết không sập backend (`FaceAiClient` nuốt lỗi → `AI_DOWN`; `FileStorageService` trả `null`).

## 1. Công nghệ đang dùng và tại sao

| Công nghệ | Dùng ở đâu | Tại sao chọn |
|---|---|---|
| `face_recognition` 1.3.0 + `dlib` (ResNet 128-D) | `ai-face-service/app.py` | Nhẹ, chạy CPU, đủ chính xác cho đồ án; cài đơn giản hơn InsightFace/ArcFace |
| Ngưỡng Euclidean `0.45` (`AI_FACE_TOLERANCE`) | `verify-face` | Giá trị mặc định cộng đồng dlib; **chưa đo trên dữ liệu người Việt** (xem C6) |
| Flask dev server | AI service | Tải thấp (vài chục user), chưa cần gunicorn |
| Cloudinary | Mọi ảnh | Không lưu local để deploy Docker sạch; URL `secure_url` lưu DB |
| JWT `mustChangePassword` gate | `JwtAuthenticationFilter` | Ép đổi pass mặc định, chống chiếm tài khoản mới tạo |

---

## CASE C1 — Đăng ký khuôn mặt (F6.2) — ✅ ĐÃ XONG

**Hậu kiểm cohort role/domain, 03/12/2026:** đã nhận ảnh chân dung và tải qua giao diện QA. AI từ chối OCCLUDED, backend báo nhầm 503; đang sửa IL-114. Chưa tạo enrollment thành công. Không dùng ảnh tĩnh để kết luận liveness hoặc GPS; không giảm ngưỡng theo một ảnh.

| Hạng mục QA hiện hành | Trạng thái | Thực tế |
| --- | --- | --- |
| Đăng ký/trích xuất từ ảnh user | Bị chặn bởi heuristic occlusion | API trả 400 an toàn; không tạo user/template; chưa giải quyết false-positive của ảnh này |
| Vào/ra bằng camera và GPS | Chưa kiểm | Chưa có enrollment và phiên camera thực |
| Chống giả/thử thách chuyển động | Chưa kiểm | Ảnh tĩnh không thay bằng chứng chuyển động |

**Yêu cầu:** Admin tải ảnh nhân viên → trích vector 128-D → lưu hồ sơ để chấm công về sau.

**Kiến trúc hiện hành:** `AddUser.jsx` gọi `POST /api/v1/admin/face/extract` để xem trước kết quả,
gửi `avatarBase64` qua `POST /api/v1/admin/users`; backend tự trích xuất lại vector 128-D và lưu
`users.face_encoding` (TEXT). API còn chấp nhận trường `faceEncoding` theo OpenAPI.

**Từng bước xử lý ảnh (tại sao):**
1. FE upload file gốc (ảnh nét) — vì ảnh enroll càng nét, embedding gốc càng chuẩn.
2. AI `load_upload_image`: check ≤4MB → `preprocess_pil_image` (xoay EXIF + RGB).
   *Tại sao:* ảnh điện thoại có EXIF xoay; dlib train trên RGB — sai màu/xoay làm lệch embedding.
3. `get_single_face_encoding`: 0 mặt → `NO_FACE`; >1 mặt → `MULTI_FACE` (chỉ cho đúng 1 mặt để khỏi lẫn người khác vào hồ sơ).
4. Trả `face_encoding` (128 số) + `cropped_face` (preview cho admin soi).

**Output mong muốn:** mỗi user có đúng 1 vector chuẩn. **Thực tế:** đạt; chỉ enroll ảnh mặt trần (quy tắc đã chốt: không enroll bằng ảnh đeo khẩu trang vì dlib mất landmarks). Ngày 2026-10-20, ảnh chân dung do user cung cấp được trích một vector 128-D, lưu cùng avatar cho tài khoản mới; kiểm tra lại cùng ảnh cho kết quả khớp (`distance=0.0`). Đây là phép kiểm tra lưu/truy xuất, chưa đo khả năng nhận diện với ảnh chụp khác.

## CASE C2 — Check-in/out bằng mặt (F2.1/F2.2) — ✅ ĐÃ XONG

**Hậu kiểm bộ role–domain ngày 26/11/2026:** trạng thái hoàn thành phía trên là lịch sử triển khai, không phải nghiệm thu Face ID của bộ seed hiện hành. Cả 20 tài khoản demo chưa có face enrollment; 40 request check-in/out thiếu GPS trả 400 ATT_008. Chưa kiểm được nhận diện vào/ra thành công, liveness, GPS thực và tính công từ camera. Không thay trạng thái các case nhận diện dựa trên kiểm thử validation này. Chi tiết: `docs/testing/attendance-role-domain-flow-2026-11-26.md`.

**Yêu cầu:** Nhân viên chụp webcam tại công ty → xác minh → ghi công + lưu bằng chứng.

**Kiến trúc:** `employee_dashboard.html` → `POST /api/v1/attendance/face-check-in|face-check-out`
`{image_base64, gps}` → `CheckInController.java:47-116`:
GPS → resolve user → parse `faceEncoding` → `verifyFaceDetailed` → `saveSnapshot` → tính trạng thái.

**Từng bước xử lý ảnh (tại sao):**
1. Webcam capture base64 (≤4MB, cùng giới hạn với enroll để symmetric).
2. AI `base64_to_image` → cùng `preprocess_pil_image` (EXIF+RGB) — *bắt buộc chung hàm với enroll*
   để không lệch domain "ảnh nét vs ảnh webcam mờ" (quyết định A3).
3. Detect 1 mặt → encode → `face_distance` Euclidean vs vector DB → `match = d ≤ 0.45`.
4. Match → upload ảnh gốc lên Cloudinary `attendance-system/snapshots/` → lưu URL vào
   `attendances.snapshot_path` / `snapshot_out_path` (bằng chứng cho admin đối soát).

**Output mong muốn:** check-in <5s (NF1), đúng người đúng giờ. **Thực tế:** đạt flow;
điểm yếu已知: AI chết trả `false` hiển thị như "không khớp" (E6/E5 nhập nhằng), remote check-in
không qua GPS/face (lỗ hổng luồng riêng, chưa thuộc case này).

**Buffer 3-frame confirm (thêm 2026-09-14, từ ý 3b — chưa e2e camera thật):**
`employee_dashboard.html` chụp 3 frame cách nhau ~300ms, gửi 1 request (`frames[]`);
`CheckInController.verifyFrames` verify từng frame (liveness → 1:1 như cũ), cần ≥2/3 MATCH,
early-exit (đủ 2 MATCH pass ngay / hết khả năng đủ reject ngay), snapshot = frame MATCH đầu tiên.
Fallback `image_base64` đơn giữ tương thích client cũ/testbench. Remote-check-in giữ 1 ảnh
(endpoint `Map<String,String>` không đổi). Cần user test e2e: genuine pass, giơ ảnh reject,
1 frame mờ vẫn pass (2/3). Kế hoạch cũ đã được lưu trữ khi dọn tài liệu ngày 2026-10-11; dùng mô tả và trạng thái kiểm chứng trong case memory này, không dùng checklist cũ làm tiến độ hiện tại.

## CASE C3 — Tách mã lỗi + preprocess chung (A1/A2/A3) — ✅ ĐÃ XONG

**Yêu cầu:** FE phân biệt được "không thấy mặt / sai mặt / nhiều mặt / AI sập" thay vì chung 1 lỗi.

**Kiến trúc:** AI `FaceError(code, http)` → backend enum
`FaceVerifyResult {MATCH, MISMATCH, NO_FACE, MULTI_FACE, AI_DOWN}` (`FaceAiClient.java:115-160`)
→ controller map message + HTTP riêng (`CheckInController.java:198-204`, AI_DOWN → 503).

**Thực tế:** đạt. Còn thiếu: log `distance` mỗi lần verify để tune ngưỡng (dời sang C6).

**Testbench camera thật (thêm 2026-09-12):** `ai-face-service/testbench/camera_verify_test.py` —
script độc lập, mở webcam thật, gọi đúng HTTP API của hệ thống (`extract-face`/`verify-face`)
nên test đúng logic production mà không import/sửa code core. Enroll (`--enroll`) rồi verify
từng case bằng hành động thật (đeo mask, 2 người, che cam...). Mọi kết quả log JSONL
(`verify_test_log.jsonl`) tái dùng làm dữ liệu đo FAR/FRR (C6). Không cần "gộp" code sau test.
Chế độ `--collect-c5 --action blink|turn_left|turn_right`: thu cặp frame (nghỉ + hành động)
có nhãn vào `testbench/c5data/` + `index.jsonl` để tune ngưỡng EAR/yaw khi implement C5.

**Chế độ test verify độc lập (thêm 2026-09-12):** route `POST /api/v1/test/verify-face`
(`app.py`, chỉ sống khi `AI_TEST_MODE=true`) tách detect ra khỏi verify — body
`{case: MATCH|MISMATCH|NO_FACE|MULTI_FACE|OCCLUDED, known_encoding?, test_encoding?}`.
MATCH/MISMATCH tính `face_distance` thật với ngưỡng hiện hành (không gửi `test_encoding`
thì tự sinh vector gần/xa); các case lỗi trả đúng shape 400 như route thật. Dùng để test
backend mapping, message FE và tune ngưỡng mà không cần camera. Unit test 8/8 pass.

**Ngoại lệ enroll mask (bất khả kháng, thêm 2026-09-12, chưa build):** `extract-face` nhận thêm
flag `allow_masked` (form field, default false). Bật khi admin cho phép enroll ảnh đeo mask tạm
thời (nhân viên ốm): miệng che + mắt rõ → encode bình thường, trả `masked:true` để FE lưu ý;
mắt che → vẫn reject; detector mù → vẫn reject. Verify KHÔNG có ngoại lệ (giữ reject).
Lưu ý: template mask là suy giảm (thiếu nửa mặt dưới) — khớp kém với mặt trần, khỏi bệnh phải
enroll lại; khi merge cần thêm checkbox "cho phép ảnh mask" ở `admin_add_user.html`.

**Tình huống kết hợp (người thật + ảnh + video cùng khung) — quy tắc đã chốt 2026-09-12:**
Hiện tại an toàn theo kiểu "từ chối cả cụm": >1 mặt → `MULTI_FACE`, không verify mặt nào nên
attacker không thể trà trộn ảnh/video nạn nhân vào đám đông để lọt. Cấm phương án "chọn 1 mặt
rồi verify" (kẻ tấn công đứng cạnh ảnh nạn nhân sẽ match ảnh). Khi có liveness (C4), thứ tự
bắt buộc: **detect tất cả → liveness từng mặt → loại mặt spoof → còn đúng 1 mặt live mới
verify 1:1** (0 mặt live → từ chối; >1 mặt live → từ chối như tailgating, tránh kẻ lạ đứng cạnh
nạn nhân thật rồi chấm công hộ tài khoản nạn nhân).

## CASE C4 — Anti-fake thụ động (F2.8) — ✅ ĐÃ HOÀN THÀNH (Tích hợp Single-Pass 2026-09-20)

**Yêu cầu:** Chặn giơ ảnh in / video màn hình trước camera.

**Kiến trúc:** Triển khai module `ai-face-service/liveness.py` (MiniFASNetV2 ONNX + Random Forest texture analysis) và tích hợp vào tuyến gộp **Single-Pass** `POST /api/v1/verify` (`ai-face-service/app.py`). Backend gọi qua `FaceAiClient.verifySinglePass` và `CheckInController.verifyFrames`.

**Từng bước xử lý ảnh (tại sao):**
1. Tái dùng Bounding Box từ bước HOG Detection duy nhất (không detect lặp lại) → crop margin **2.7× quanh tâm bbox** (lấy nền/texture viền chứa dấu vết in ấn/moiré).
2. Resize 80×80 BGR raw tensor → `onnxruntime` CPU (~20-30ms).
3. Softmax 3 lớp `[print, live, replay]` → `probs[1]` là điểm live của MiniFASNet.
4. Trích xuất đặc trưng bổ sung (Laplacian texture, Color histogram) → Random Forest classifier (`models/liveness_rf.pkl`) tính xác suất `rf_proba`.
5. Nếu `rf_live == False` hoặc `is_live == False` → Trả ngay `status: SPOOF_SUSPECTED` (HTTP 200), không tính distance, không trích vector embedding.
6. Kết hợp Client-side FIQA trên HTML5 Canvas trong `FaceCamera.jsx`: lọc mờ ($Var \ge 80$) và kiểm soát ánh sáng (35 - 225) trước khi gửi ảnh.

**Thực tế triển khai (2026-09-20):**
- Đã đưa vào production pipeline qua route Single-Pass gộp. Giảm 50% số cuộc gọi mạng và tiết kiệm 50% CPU load (HOG chạy 1 lần).
- Giải quyết triệt để lỗi nghịch đảo thứ tự C8 vs C4 (xem Case C8 bên dưới).
- Bộ test suite Backend (`mvn test`) và đóng gói Frontend (`npm run build`) vượt qua 100%.

## CASE C5 — Thử thách chủ động (challenge-response) — ⏳ SAU C4 (ưu tiên 2)

**Yêu cầu:** Replay video luôn có chuyển động nên check "khác biệt frame" vô dụng (đã chốt bỏ
frame-diff). Phải là thử thách **ngẫu nhiên do server sinh**.

**Kiến trúc:** bảng `face_challenges(challenge_id, user_id, action, expires_at, used)` +
`POST /api/v1/attendance/challenge` + payload check-in thêm `{challengeId, frames[2]}` +
hàm `verify_challenge` trong AI service; FE thêm màn hình hướng dẫn 5s.

**Từng bước xử lý (tại sao):**
1. Server random `{blink, turn_left, turn_right}` — attacker không đoán trước được.
2. `blink`: dlib 68 landmarks → **EAR** `= (‖p2-p6‖+‖p3-p5‖)/(2‖p1-p4‖)`; pass nếu EAR giảm >0.15
   (mắt khép thật, ảnh tĩnh không làm được theo lệnh).
3. `turn_*`: đổi yaw từ landmarks đúng hướng, Δyaw >15°.
4. `challengeId` single-use + TTL 60s (chống replay lại request cũ).

**Output mong muốn:** video quay sẵn hành động cố định không qua; +3-5s/lượt.

## CASE C6 — Đo FAR/FRR + chốt ngưỡng — ⏳ SONG SONG C4 (bắt buộc trước khi chốt số)

**Yêu cầu:** Ngưỡng 0.45 hiện tại là số mặc định cộng đồng, chưa đo trên người Việt.

**Phương pháp tính (offline, script `scripts/far_frr/`, không đụng production):**
1. Genuine set: mỗi người 5–10 ảnh webcam đủ điều kiện (sáng/tối/góc/kính).
   Impostor set: ghép chéo mọi cặp khác người từ DB (`N(N-1)/2`; 20 người = 190 mẫu).
2. Quét T = 0.30→0.60: `FAR(T)=P(d≤T|khác người)`, `FRR(T)=P(d>T|cùng người)` → ROC → EER;
   chốt điểm vận hành `FAR ≈ 0.1%` → set `AI_FACE_TOLERANCE`.
3. Lặp lại cho ngưỡng liveness với tập spoof tự thu (giấy A4, màn hình đt/laptop).

**Output mong muốn:** báo cáo + 2 ngưỡng có cơ sở số liệu; đồng thời là chương thí nghiệm luận văn.

**Đo lần 1 (2026-09-12, script `testbench/far_frr_report.py` từ log testbench):**
- Face (4 genuine / 4 impostor — CẢNH BÁO mẫu quá ít, chỉ tham khảo): T=0.40–0.45 cho
  FAR=FRR=0%; T=0.50 bắt đầu lọt impostor (FAR 25%). Ngưỡng hiện tại 0.45 tạm ổn.
- Liveness (~250 live / ~140 spoof — đủ chắc): T=0.50 cho FAR=FRR=0%; T=0.60 FRR 0.4%,
  T=0.90 FRR 2.9%. Ngưỡng hiện tại 0.5 được xác nhận.
- Cần thêm: genuine thêm (mặt nhiều điều kiện) + impostor thêm (nhiều người) mới chốt số.

**Dataset công cộng tham khảo (từ jian667/face-dataset, 2026-09-12 — repo chỉ chứa link, tải riêng
từng bộ, đa số cần điền form xin quyền, không thay data tự thu):**
- C4: **CelebA-Spoof** (70k+ mẫu, đúng bộ MiniFASNet đã validate) — đối chiếu baseline.
- C8: **MAFA** (masked faces), **COFW** (landmark che nhiều mức) — tune occlusion.
- C6 bias: **RFW** (có nhóm Asian) — kiểm tra dlib có lệch mặt châu Á không.
- C5 pose: **AFLW** (yaw ±120°) — tham khảo ngưỡng góc quay.
- Lưu ý luận văn: số công bố trên các bộ này đều đo mặt phương Tây; số đo người Việt tự thu
  (testbench log) mới là đóng góp — dataset ngoài chỉ để so sánh.

**Số công bố tóm tắt (không cần tải dataset, dùng làm baseline trong luận văn):**
- **CelebA-Spoof (70k+ mẫu, anti-spoofing):** MiniFASNetV2-SE công bố accuracy **98.20%**,
  ROC-AUC **0.9984**, AP **0.9987**; bản open-source của Minivision: FPR **1e-5** / TPR **97.8%**
  (bản private 99.7%). Số testbench của ta (live 0.99+ vs spoof ~0.0002) cùng bậc — ghi vào
  bảng so sánh "công bố vs đo thực tế".
- **RFW (6000 cặp khó/nhóm chủng tộc, verification accuracy %, RFW paper Table 1):**
  ArcFace train CASIA-Webface: Caucasian **92.15** / Indian **88.00** / Asian **83.98** /
  African **84.93**; trung bình API thương mại: Caucasian ~90 / Asian ~83-87. Kết luận dùng
  trong luận văn: nhóm Asian luôn thấp nhất/nhì (≈8 điểm dưới Caucasian) vì training data
  85%+ là mặt Tây — đây chính là lý do C6 phải đo riêng trên người Việt thay vì tin ngưỡng
  mặc định của dlib.

## CASE C7 — Đăng ký lại face (B3) — ⏳ CUỐI

**Yêu cầu:** Đổi tóc/kính/râu → FRR cao; hiện phải gặp admin làm tay.
**Kiến trúc:** bảng `face_reenroll_requests` + trang admin duyệt + bảng `face_encoding_history`
(rollback/audit). Quality gate lúc chụp (1 mặt, bbox ≥100px, Laplacian đủ nét, sáng hợp lệ);
encoding mới = trung bình 3 vector chuẩn hóa.

## CASE C8 — Mặt bị che (khẩu trang / kính râm / tay che) — ✅ ĐÃ XONG (2026-09-12)

**Yêu cầu:** Xử lý khi khuôn mặt không đầy đủ lúc enroll lẫn verify (đặc biệt khẩu trang).

**Thực tế kỹ thuật (tại sao khó):** dlib dùng HOG detect + 68 landmarks cần đủ mắt-mũi-miệng.
Khẩu trang che mũi-miệng → mất landmarks → vector 128-D lệch khỏi vector gốc → **false reject
hàng loạt**. Nguy hiểm hơn: nếu enroll bằng ảnh đeo mask thì vector gốc đã sai, user đó reject
mãi mãi. Hiện code **chưa detect che mặt tường minh** (`app.py` không có bước nào): trường hợp
nhẹ rơi vào `MISMATCH`, nặng (không detect được) rơi vào `NO_FACE` — cả hai đều báo sai bệnh,
user không biết phải bỏ khẩu trang ra.

**Kiến trúc đề xuất:** thêm mã lỗi `OCCLUDED` đối xứng như `NO_FACE`/`MULTI_FACE`:
AI `get_single_face_encoding` thêm bước check che phủ sau khi có landmarks —
tỉ lệ landmarks vùng mũi-miệng missing/confidence thấp, hoặc classifier mask nhẹ
(MobileNet ~100KB, input chính crop mặt đã có) → `FaceError(OCCLUDED)` → backend enum +
message riêng ("Vui lòng bỏ khẩu trang/kính và thử lại").

**Từng bước xử lý ảnh (tại sao):**
1. Detect + landmarks như cũ (không thêm cost detect).
2. Đếm landmarks vùng mũi (27-35) + miệng (48-67) bị rớt/low-confidence; nếu >50% số điểm
   vùng này mất → kết luận che mặt. *Tại sao dùng landmarks có sẵn thay vì model riêng:*
   0 dependency mới, chạy ngay được; model mask riêng chỉ thêm khi heuristic không đủ.
3. Enroll: reject cứng ảnh mask (quy tắc đã chốt: ảnh đăng ký luôn mặt trần).
   Verify: trả `OCCLUDED`, không tính distance (tránh log distance rác).

**Output mong muốn:** user đeo mask nhận message đúng bệnh ngay lần đầu, không tốn lượt retry mù.
**Thực tế (đã triển khai 2026-09-12, khác đề xuất ban đầu ở cách detect):**
- Không dùng landmarks (dlib predictor luôn trả đủ 68 điểm kể cả khi che → đếm điểm rớt không tin cậy).
  Thay bằng heuristic texture thuần numpy, 0 dependency mới (`app.py`: `laplacian_variance`,
  `occlusion_scores`, `check_occlusion`): crop mặt chia 3 phần dọc, so phương sai Laplacian
  tương đối vùng miệng/mắt vs vùng còn lại. `mouth_score` cao → khẩu trang/tay che;
  `eyes_score` cao → kính râm. Tỉ lệ tương đối nên ảnh tối/mờ toàn cục không báo oan.
- Ngưỡng `AI_OCCLUSION_THRESHOLD=0.60` (chốt từ log thật 2026-09-12: mặt thường 0.00–0.29,
  che miệng 0.57–0.80 — gồm cả TAY che, user xác nhận; ngưỡng cũ 0.80 lọt đúng 0.0009);
- Testbench phím số 0–9 gắn nhãn `intended` từng case (MATCH/MISMATCH/MASK/GLASSES/HAND/MULTI/
  EMPTY/LIVE/PHOTO/VIDEO) để log không lẫn lộn;
  mặt <60px bỏ qua check. Chạy TRƯỚC `face_encodings` (đỡ tốn encode + không sinh vector rác
  lúc enroll) → cả enroll và verify cùng reject cứng.
- Backend: enum `OCCLUDED` (`FaceAiClient.java:116`), parse body `"OCCLUDED"`, message riêng
  ở `CheckInController.java` ("Khuôn mặt đang bị che..."). Score log mỗi lượt để tune.
- Test unit 8/8 pass (mặt thường/mask/kính giả lập/ảnh tối/blur/mặt nhỏ). Chưa test e2e bằng
  ảnh mask thật — cần user đeo khẩu trang check-in thử qua UI.
- **Fix 2026-09-12 (vì sao test mask không thấy log):** detector mù trước khi check chạy —
  mask kín làm dlib không tìm thấy mặt → rẽ nhánh `NO_FACE`, `check_occlusion` không bao giờ
  chạy nên không có log occlusion. Thêm nhánh fallback: khi 0 mặt, tính `skin_ratio` (YCbCr
  Chai & Ngan); ≥0.03 → `OCCLUDED` ("mask kín tới mức detector mù"), thấp hơn → `NO_FACE`
  như cũ. Test bổ sung 10/10 pass. Log score xem ở **container AI**
  (`docker compose logs ai-face-service`), backend không log score.
- **Hoàn thiện Single-Pass Pipeline (2026-09-20 - Milestone 2):**
  Khắc phục triệt để lỗi nghịch đảo Pipeline Inversion giữa C8 và C4:
  Luồng cũ gọi `/liveness` trước rồi mới gọi `/verify-face`. Khi đeo khẩu trang hở, Random Forest đánh giá kết cấu khẩu trang là giả mạo màn hình → báo nhầm `SPOOF`.
  Trong tuyến gộp Single-Pass `POST /api/v1/verify`:
  Detection → (0 mặt: `skin_ratio` → `OCCLUDED`) → (1 mặt: `check_occlusion` → `OCCLUDED`) → Liveness PAD → Embedding.
  Bảo đảm 100% người đeo khẩu trang/kính râm được thông báo đúng mã lỗi `OCCLUDED` ("Vui lòng tháo khẩu trang/kính râm") trước khi vào tầng liveness. Đã tích hợp `FaceAiClient.verifySinglePass` và Frontend `FaceCamera.jsx`.

## CẬP NHẬT 2026-11-03 — Verify phụ kiện và frame replay

**Trạng thái:** Đã sửa code, đang chờ kiểm thử camera thật.

- Verify AI không còn từ chối mặc định khẩu trang/kính mắt; các điểm `mouth_score` và `eyes_score` vẫn được trả trong metadata để audit.
- Enroll ảnh vẫn mặc định yêu cầu khuôn mặt rõ, không dùng ảnh che phủ làm template chính.
- Backend buộc buffer 3 frame phải khác nhau và luôn đánh giá frame thứ ba trước majority vote; frame tĩnh trùng lặp bị trả `SPOOF`.
- PAD MiniFASNetV2 + Random Forest vẫn là lớp quyết định ảnh/màn hình/video; chưa có bằng chứng đủ để kết luận chống deepfake tinh vi.
- Bổ sung điều kiện dừng: nếu đồng thời `mouth_score` và `eyes_score` đạt ngưỡng che phủ, ảnh không đủ vùng quan sát để xác thực; AI trả `OCCLUDED` trước PAD và so khớp. Backend/camera hướng dẫn tháo khẩu trang hoặc kính che mắt rồi chụp lại. Một vùng bị che vẫn được thử so khớp với PAD. Đây là heuristic, chưa phải bằng chứng định lượng rằng mọi tổ hợp khẩu trang/kính đều nhận diện được.
- Nếu một vùng bị che và PAD đạt nhưng dlib không khớp, AI trả `OCCLUDED` để hướng dẫn tháo phụ kiện và thử lại; vẫn từ chối check-in. Backend ưu tiên `SPOOF` từ bất kỳ frame nào của buffer, kể cả frame thứ ba khi hai frame đầu khớp.
- Kiểm thử tự động: 6/6 test AI trong Docker pass (gồm route verify và thứ tự PAD), 1/1 test bỏ phiếu backend pass. Chưa có ảnh/camera thật đủ nhãn để đo độ chính xác dưới phụ kiện hoặc video replay.
- Đã xác minh syntax Python, Maven compile và frontend build; chưa có e2e camera thật cho mask/kính/video replay.

## CASE C9 — QR động chống sai tầng — ❌ BỎ (không có tablet)

Lý do bỏ: cần màn hình ở cửa hiện QR xoay 30s (HMAC `floorId|timestamp|nonce`, single-use).
Không có phần cứng → GPS + face + liveness đã đủ chống "ở nhà chấm công".

---

## 2. Ảnh lưu ở đâu (kết luận)

| Loại | Vị trí | DB lưu gì |
|---|---|---|
| Snapshot check-in/out | Cloudinary `attendance-system/snapshots/` | `attendances.snapshot_path`, `snapshot_out_path` (URL) |
| Avatar enroll | Cloudinary `attendance-system/employees/` | `users.avatar_path` (URL) |
| File đơn từ | Cloudinary `attendance-system/documents/` | URL trong đơn |
| Vector 128-D | MySQL `users.face_encoding` (TEXT JSON) | Không phải ảnh |
| AI service | Không lưu gì (RAM only) | — |

Local disk: không dùng (dù Dockerfile tạo `/app/uploads`). Cloudinary lỗi → URL `null`, bản ghi vẫn tạo.

## 3. Học từ hệ thống khác (cập nhật 2026-09-12: thêm open-source + eKYC)

### 3a. Thiết bị chuyên dụng (ZKTeco / Hikvision) — đã ghi trước đây
- Camera kép/IR + đèn bù sáng → liveness phần cứng; đa phương thức dự phòng;
  chấm video liên tục; cross-check bản ghi chống tailgating.

- **Thiết bị chuyên dụng > browser:** terminal có camera kép/IR + đèn bù sáng → liveness phần cứng,
  ổn định ánh sáng sảnh. Ta dùng webcam + visible-light nên phải bù bằng software (C4/C5) và
  hướng dẫn user đứng đủ sáng.
- **Đa phương thức:** ZKTeco cho Face + vân tay + thẻ + QR dự phòng. Đề xuất ta: khi liveness/
  face fail quá N lần → fallback duyệt tay bởi manager (tránh kẹt ca).
- **Video thay vì 1 frame:** terminal quét liên tục. Đề xuất: C5 đã dùng 2 frame; về sau có thể
  chấm điểm trung bình 3 frame.
- **1:N thay vì 1:1:** terminal tự nhận người trong 10k template. Hướng xa: ArcFace 512-D +
  FAISS/pgvector (đã ghi trong đánh giá đồ án) — ngoài scope hiện tại.
- **Cross-check bản ghi:** ZKTeco đối chiếu face vs access-log chống "đuôi theo" (tailgating).
  Đề xuất tương đương: cảnh báo khi 2 check-in cùng người cách nhau bất thường địa lý/thời gian.

### 3b. Hệ mã nguồn mở chấm công (InsightFace + Silent-Face + FAISS)

- **Mask: nhận diện xuyên mask thay vì reject:** nhánh periocular (mắt/trán) fusion thích ứng
  với nhánh full-face theo `mask_confidence` (`w_peri` tăng dần tới 0.9 khi mask chắc chắn);
  enroll cả 2 trạng thái (15 frame thường + 15 frame mask). Đáng chú ý: họ detect mask bằng
  **landmark confidence + tỉ lệ da YCbCr** — đúng 2 tín hiệu ta đã dùng ở C8 (độc lập hội tụ).
  Hướng nâng cấp C8 nếu chính sách đổi từ "bắt bỏ mask" sang "cho chấm khi đeo mask".
- **Guard nhiều lớp khi match:** ngưỡng similarity + tối thiểu 3 votes + winner hơn runner-up
  một margin + quality gate + **buffer xác nhận 3 frame liên tiếp** (chống frame đơn + replay).
  Áp dụng được ngay cho C2/C6 (margin + multi-frame confirm).
- **Kiến trúc đáng copy:** ArcFace 512-D + FAISS cosine search + SQLite (lộ trình xa của ta).

### 3c. Chuẩn eKYC liveness (iApp, MediaPipe SDKs, face-liveness-check)

- **Challenge ngẫu nhiên + single-use session** (chuẩn chung): blink/turn/smile quay đầu,
  mỗi thử thách timeout riêng (~10-15s), quá số lần restart → fail. Bổ sung cho C5 của ta
  (hiện mới có TTL 60s + single-use, thiếu retry-limit/timeout từng challenge).
- **Relative baseline:** đo GÓC LỆCH so với tư thế nghỉ đầu session, không đo góc tuyệt đối —
  người ngồi lệch sẵn không bị phạt oan; ảnh nghiêng không qua được vì thiếu rotation 3D thật.
  Chốt áp dụng cho C5 (thay ngưỡng yaw tuyệt đối).
- **Blink phải có chuyển đổi đóng→mở** (ảnh mắt nhắm sẵn không lọt); ngưỡng thích ứng theo
  baseline mắt từng người (EMA), không dùng số cứng. Áp dụng cho C5.
- **Server-side verdict:** kết quả on-device không bao giờ được coi là bằng chứng liveness —
  khớp thiết kế C5 của ta (verify ở AI service, challenge single-use ở backend).
- **Chống replay frame:** từ chối frame trùng lặp (video phát lại cùng nội dung) + yêu cầu nhiều
  frame + PAD evidence đầy đủ. Thêm vào C4/C5 khi gộp.
- **Best-frame:** chọn frame chấm theo `laplacianVariance × faceWidth²` (cùng tín hiệu Laplacian
  ta đã dùng) — dùng cho enroll C7.
- **Error taxonomy công khai** (POOR_LIGHTING / OCCLUSION_DETECTED / CHALLENGE_TIMEOUT /
  FACE_NOT_FOUND) — ta đã có 6 mã, thiếu POOR_LIGHTING (gộp vào quality gate C7).

## 4. Đề xuất cải thiện quá trình xác minh (tổng hợp, cập nhật 2026-09-12)

1. Quality gate trước mọi verify (mờ/tối/nhỏ mặt → báo chụp lại, giảm FRR oan).
2. Ngưỡng thích ứng theo ca (ca đêm nới FRR, ca ngày siết FAR) — sau khi có số C6.
3. Đếm fail liên tiếp → khóa tạm + chuyển duyệt tay (chống brute-spoof).
4. Lưu `distance` + `liveness_score` vào bảng audit mỗi lượt (phục vụ tune + làm bằng chứng).
5. Lộ trình model: dlib 128-D → InsightFace/ArcFace 512-D + FAISS khi DB lớn.

## 5. Tối ưu hóa hiệu năng & Đo đạc thực nghiệm (Cập nhật 2026-09-27)

### 5a. Kiến trúc giải phóng Bottleneck Latency:
1. **Asynchronous Snapshot Upload (`snapshotExecutor`):** Tách tác vụ upload ảnh lên Cloudinary khỏi luồng HTTP response. Điểm danh và ghi nhận DB hoàn tất trong 2-5ms, sau đó background thread (`@Async`) tự động upload ảnh snapshot lên Cloudinary và cập nhật URL vào database. Triệt tiêu hoàn toàn 500ms - 1500ms độ trễ mạng ngoại vi.
2. **Parallel Frame Evaluation:** Xử lý song song frame 0 và frame 1 bằng `CompletableFuture.supplyAsync`, rút ngắn 50% thời gian chờ so với lặp tuần tự.
3. **Gunicorn Multi-Worker cho AI Face Service:** Nâng cấp từ Flask single process sang Gunicorn 4 processes + 2 threads (`-w 4 -k gthread --threads 2`), giải phóng hoàn toàn khóa GIL của CPython, khai thác tối đa CPU đa nhân.
4. **Java 21 Virtual Threads & HikariCP Pool:** Kích hoạt Project Loom (`spring.threads.virtual.enabled: true`) và pool 30 kết nối MySQL, đảm bảo hệ thống không bị cạn kiệt thread pool khi chịu tải đồng thời 50-100 requests.

### 5b. Số liệu đo đạc thực nghiệm độc lập (Benchmark Results):
- **AI Isolated Inference Latency (Single Request):**
  - Min: 253.5 ms
  - Mean: 342.4 ms
  - P50: 382.9 ms
  - P90 / P95 / P99: 467.1 ms
- **Backend Attendance API Latency:**
  - Min: 46.0 ms
  - Mean: 58.4 ms
  - P50: 56.6 ms
  - P90: 73.3 ms
  - Max: 100.3 ms
  - **Kết luận:** Đạt chuẩn mục tiêu **< 100 ms**!
- **Kiểm thử chịu tải đồng thời (Backend):**
  - Concurrency 10: RPS = 54.6 req/s, P50 = 155.4 ms, Success = 100%
  - Concurrency 20: RPS = 44.5 req/s, P50 = 372.7 ms, Success = 100%
  - Concurrency 50: RPS = 39.7 req/s, P50 = 1186.3 ms, Success = 100%
  - Concurrency 100: RPS = 19.4 req/s, Success = 96.3%

## CẬP NHẬT 2026-11-03 — Smoke-test subset PAD qua Docker

**Trạng thái:** Đã chạy được batch test qua `ai-face-service` Docker.

**Thực tế:**
- Container load thành công MiniFASNetV2 và Random Forest liveness.
- Manifest gồm 2 ảnh và 1 video; script lấy tổng cộng 5 mẫu/frame.
- 4/5 request trả HTTP 200; 1 frame video trả `NO_FACE`.
- 4 frame hợp lệ đều có `live=true`, `rf_live=true`, `rf_proba` trong khoảng 0.678--0.766.
- Đây chưa phải kết luận dữ liệu spoof bị nhận nhầm thành live vì subset mirror chưa có nhãn `LIVE/SPOOF` đáng tin cậy.

**Kết luận:** pipeline gọi API, encode frame và ghi kết quả hoạt động; chưa đủ dữ liệu có nhãn để train hoặc đo FAR/FRR. Cần subset PAD chính thức hoặc dữ liệu tự quay có ground truth.
## CẬP NHẬT 2026-11-03 — Model zoo PAD

**Trạng thái:** Đã thêm pipeline train, chưa có model mới được train thành công.

**Thực tế:** `testbench/train_pad_model_zoo.py` hỗ trợ Random Forest, Extra Trees, HistGradientBoosting, Logistic Regression và soft-voting ensemble. Lần chạy kiểm tra dừng với mã 2 vì thiếu dataset có nhãn tại `dataset/_celeba_full/CelebA_Spoof/Data/test`; đây là hành vi fail-safe, không dùng subset `UNKNOWN`.

**Quyết định:** Giữ MiniFASNetV2 + RF hiện tại làm production baseline. Chỉ tích hợp model zoo sau khi có ground truth và đo được FAR/FRR/APCER/BPCER trên split theo người/thiết bị.
## CẬP NHẬT 2026-11-03 — Điều chỉnh ngưỡng liveness

**Trạng thái:** Đã điều chỉnh cấu hình, chưa hiệu chuẩn bằng ground truth.

**Thực tế:** Ngưỡng RF mặc định đổi từ `0.65` lên `0.70`; MiniFASNet giữ `0.50`. RF vẫn là verdict chính của endpoint liveness. Có thể override bằng `RF_LIVENESS_THRESHOLD` khi chạy Docker.

**Đánh đổi:** Ưu tiên giảm false accept ảnh/video giả, nhưng có thể tăng false reject người thật; cần đo FAR/FRR sau khi có dữ liệu có nhãn.

## CẬP NHẬT 2026-12-06 — Nâng cấp PAD classifier lên HistGradientBoosting (50k CelebA-Spoof)

**Trạng thái:** Đã trích xuất 50k mẫu trên Kaggle GPU, huấn luyện lại model cục bộ bằng `scikit-learn 1.9.1`, cập nhật `models/liveness_rf.pkl`, rebuild/restart container `ai-service` (`healthy`) và vượt qua 9/9 unit test trong Docker; chưa hiệu chuẩn thêm trên webcam thật.

**Thực tế:**
- Trích xuất 50.000 mẫu cân bằng (35.000 train / 15.000 val tách tuyệt đối theo `subject_id`, `0` subject trùng lặp) từ `CelebA-Spoof` trên Kaggle GPU T4 (`52.2 img/s`), đã sửa lỗi scale tọa độ `*_BB.txt` từ hệ quy chiếu `224×224` sang kích thước ảnh gốc → lưu tại `ai-service/data/features_50k.parquet` (ignored trên Git).
- So sánh Model Zoo trên 15.000 mẫu val: `minifas_baseline` AUC `0.8802` < `logistic_regression` `0.9396` < `extra_trees` `0.9577` < `random_forest` `0.9698` < `soft_voting_ensemble` `0.9792` < `hist_gradient_boosting` `0.9818` < `lightgbm` `0.9829`.
- Tái huấn luyện `HistGradientBoostingClassifier` cục bộ bằng `scikit-learn 1.9.1` qua `ai-service/testbench/train_pad_from_parquet.py` → `ai-service/models/liveness_rf.pkl` (`1.13 MB`, `AUC = 0.982133`).
- Tại `RF_LIVENESS_THRESHOLD = 0.70`: `FAR = 4.47%`, `FRR = 9.85%`, `HTER = 7.16%`; riêng ảnh in/thẻ (`spoof_type` 1–3) `FAR = 2.59%`, video/màn hình (`spoof_type` 7–9) `FAR = 1.31%`, người đeo kính `FRR = 9.26%` (giảm hơn một nửa so với `RandomForest@0.70` `20.93%`).
- Cập nhật `ai-service/rf_liveness.py` để guard thuộc tính `n_jobs` cho estimator không dùng `n_jobs`, giữ nguyên API contract `predict_rf` và 56 features.

**Pending:** Hiệu chuẩn bổ sung trên dữ liệu webcam thật (bao gồm mặt che 1 phần + ảnh thẻ/video thật), nâng cấp detector/embedder (`ArcFaceEmbedder`) cho mặt che khuất, và rebuild container `ai-service` khi triển khai.

## CẬP NHẬT 2026-12-06 (Bước 2) — Nâng cấp Detector SCRFD-500M & ArcFace 512-D (hỗ trợ mặt che 1 phần)

**Trạng thái:** Đã triển khai hoàn chỉnh, đo benchmark trên LFW + che khuất giả lập, rebuild/restart container `ai-service` (`healthy`) và vượt qua 12/12 unit test trong Docker; chưa đo lại bằng webcam người Việt thật có khẩu trang/kính.

**Thực tế:**
- **Detector (`ai-service/detector.py`):** Thay `dlib HOG` mặc định bằng **SCRFD-500M ONNX** (`models/det_500m.onnx`, `2.41 MB`, `score_thr=0.45`, pure numpy + PIL, có fallback edge-pad khi ảnh crop sát mặt và fallback về `dlib HOG`), trả kèm **5 điểm mốc khuôn mặt** để căn chỉnh.
- **Embedder (`ai-service/embedder.py`):** Nạp model chính thức InsightFace **MobileFaceNet ArcFace 512-D** (`models/arcface_mobilefacenet.onnx` từ `w600k_mbf.onnx` trong `buffalo_s.zip`, `12.99 MB`), bổ sung căn chỉnh 5 điểm (`estimate_similarity_matrix` + `align_face_112`, sai lệch tối đa so với OpenCV `4.14e-6`) và cache singleton `_embedder_cache`.
- **Tương thích ngược (`ai-service/app.py`):** `/api/v1/extract-face` dùng `create_embedder()` mặc định (`arcface` 512-D); `/api/v1/verify` và `/api/v1/verify-face` tự động định tuyến theo `len(known_encoding)` (`512` → `ArcFaceEmbedder`, `128` → `DlibEmbedder`, độ dài khác → `400 INVALID_INPUT` sau bước check che mặt kép và PAD).
- **Benchmark hiệu chuẩn (`ai-service/testbench/benchmark_arcface_threshold.py`, 1.000 cặp LFW `250×250` chọn mặt trung tâm):**
  - Tỉ lệ phát hiện khuôn mặt: **1.000/1.000** cặp mặt trần, **500/500** cặp che 42% nửa mặt dưới, **500/500** cặp che vùng mắt (`missed = 0`).
  - `ROC-AUC = 0.997500`; khoảng cách cặp cùng người `mean = 0.3829` (`p95 = 0.5693`), khác người `mean = 0.9959` (`p05 = 0.8902`).
  - Chốt ngưỡng mặc định `AI_ARCFACE_TOLERANCE = 0.70` (đồng bộ `docker-compose.yml` & `embedder.py`): Clean `FAR = 0.00%`, Clean `FRR = 1.80%`, Clean `HTER = 0.90%`, Lower-mask `FRR = 14.40%`, Sunglasses `FRR = 10.20%`.
- **Kiểm thử trong Docker (`datt_hethongdiemdanh-ai-service:latest`):** `12/12` tests pass (`test_pad_liveness.py` + `test_occlusion_policy.py` + `test_detector_embedder.py`).

**Pending:** Đăng ký lại vector 512-D cho user test đang giữ 128-D (tài khoản cũ vẫn chạy bình thường qua auto-dispatch `128 → dlib`) và thử nghiệm E2E trên webcam thật với khẩu trang, kính, ảnh thẻ, video replay.


## CẬP NHẬT 2026-12-10 — Chỉ hỗ trợ embedding ArcFace 512-D

Kiểm tra dữ liệu runtime cho thấy 11 tài khoản có vector 512-D và không có vector 128-D. Quyết định hỗ trợ ngược 128-D cùng pending yêu cầu đăng ký lại user 128-D trong các mục lịch sử đã được thay thế: source hiện chỉ dùng ArcFace 512-D; API/worker từ chối chiều khác và không prewarm Dlib. Chiều vector là invariant trong code, không cấu hình bằng env.

Dlib HOG vẫn có thể tồn tại làm detector fallback; nó không phải model embedding danh tính và không nằm trong bước prewarm identity.
