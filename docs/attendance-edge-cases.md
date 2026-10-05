# Edge Cases Core — Hệ Thống Điểm Danh

> Tài liệu sống: gom toàn bộ case đặc biệt của core chấm công để 2 người fix dần.
> Trọng tâm: **detect face, anti-fake, multi-face, khẩu trang, GPS + tầng lầu, ca kíp, remote/phép/OT, payroll**.
> Không làm ngay — mỗi mục có checklist riêng. Tích `[x]` khi xong.
>
> Ngày tạo: 2026-09-06 | Cập nhật: 2026-09-06 (gộp kết quả kiểm chứng + phản biện đã chốt)
> Nguồn rà soát: `core-backend/src/main/java/com/attendance`, `ai-face-service/app.py`, `static/*.html`

## Mục lục

- [Quy ước mức độ](#quy-ước-mức-độ)
- [A. Detect face](#a-detect-face--nhận-diện-khuôn-mặt)
- [B. Anti-fake](#b-anti-fake--chống-chấm-hộ--ảnh--video)
- [C. Vị trí GPS + tầng lầu](#c-vị-trí-gps--tầng-lầu)
- [D. Thời gian & ca kíp](#d-thời-gian--ca-kíp)
- [E. Remote / phép / OT / payroll](#e-remote--phép--ot--payroll)
- [F. Khẩu trang & kính râm](#f-khẩu-trang--kính-râm)
- [G. Gốc rễ status String (đọc trước khi vá E)](#g-gốc-rễ-status-string-đọc-trước-khi-vá-e)
- [Thứ tự triển khai](#thứ-tự-triển-khai)
- [Phụ lục: kết quả kiểm chứng đã chốt](#phụ-lục-kết-quả-kiểm-chứng-đã-chốt)

## Quy ước mức độ

- **Critical:** sai tiền / kẹt luồng / bảo mật thủng — fix trước demo.
- **High:** false-reject/false-accept hàng loạt khi triển khai thật.
- **Medium:** UX gây cãi nhau, đối soát khó.
- Chữ **(đã kiểm chứng)** = đã đọc code đối chiếu, không phải phỏng đoán.

---

## A. Detect face — nhận diện khuôn mặt

### A1. Không tìm thấy mặt — báo nhầm thành "không khớp" [High] (đã kiểm chứng)
- Hiện tại: `ai-face-service/app.py:153-155` trả `match: False + "No face found"` (HTTP 400); backend `FaceAiClient.java:114-138` catch-all `return false` → FE báo "Khuôn mặt không khớp!".
- Case: camera mờ, ngược sáng, đứng xa/gần, ảnh tối ca đêm.
- Fix:
  - [x] Tách mã lỗi end-to-end: `NO_FACE` / `MISMATCH` / `MULTI_FACE` / `AI_DOWN` (AI: `FaceError` + `error` code; backend: `FaceVerifyResult`; check-in/out map message riêng, AI_DOWN → 503).
  - [x] FE hiện đúng message + gợi ý + nút thử lại (message từ backend, FE hiển thị body).
  - [ ] Log `distance` của `face_distance` mỗi lần verify để tune ngưỡng.

### A2. Nhiều người trong 1 camera — verify không chặn [Critical] (đã kiểm chứng)
- Hiện tại: `extract-face` reject `>1` mặt (`app.py:113-114`) nhưng `verify-face` **không reject**, lấy luôn `encodings[0]` (`app.py:157`). Bất đối xứng thật.
- Case: xếp hàng lọt mặt người sau; giơ điện thoại mở ảnh người khác cạnh mặt thật.
- Fix:
  - [x] `verify-face` reject `len(locations) > 1`, trả `MULTI_FACE` (hàm chung `get_single_face_encoding`, đối xứng với extract).
  - [ ] FE vẽ bounding box, báo "chỉ 1 khuôn mặt trong khung".
  - [ ] Test: 2 mặt thật + 1 mặt qua màn hình điện thoại.

### A3. Tiền xử lý ảnh — bắt buộc đối xứng 2 đầu [High]
- Hiện tại: giới hạn 4MB cả 2 đầu nhưng không chuẩn hóa gì; `extract-face` và `verify-face` là 2 hàm tách rời trong `app.py`.
- Lệch domain gốc: ảnh **đăng ký từ upload file (nét)** vs ảnh **verify từ webcam (mờ)** — đây là mismatch lớn nhất, không phải EXIF.
- Fix (ràng buộc bắt buộc):
  - [x] Viết **1 hàm `preprocess()` dùng chung** (`preprocess_pil_image` + `get_single_face_encoding`): EXIF transpose + RGB xong; cả 2 route cùng gọi, cấm sửa 1 bên.
  - [ ] Client compress < 1MB (canvas resize) trước khi gửi, giữ tỉ lệ mặt.
  - [ ] Quy định enroll: ít nhất 1/3 ảnh enroll chụp bằng chính webcam chấm công.
  - [ ] Check mờ Laplacian khi bổ sung opencv (đã để TODO trong code).

### A4. Ngưỡng tolerance — phương pháp luận đúng [High]
- Hiện tại: `AI_FACE_TOLERANCE=0.45` (ngặt hơn default 0.6 của dlib) → false-reject cao, chọn theo cảm tính.
- Cách đúng (đã chốt sau phản biện):
  - [ ] **FAR:** ghép chéo mọi cặp khác người từ encoding đã có trong DB → `N(N-1)/2` mẫu impostor (20 người = 190 cặp), không cần ai diễn.
  - [ ] **FRR:** mỗi người chụp thêm 5–10 ảnh webcam khác điều kiện (sáng/tối/góc) → phân bố genuine. DB hiện mỗi người 1 encoding nên bắt buộc phải thu thêm, cross-pair không thay thế được nửa này.
  - [ ] Vẽ 2 phân bố giao nhau → chọn ngưỡng có số liệu cho báo cáo.
- Dashboard chỉnh tolerance (nếu làm):
  - [ ] Kẹp dải cho phép `0.35–0.55`; ngoài dải từ chối.
  - [ ] Mỗi lần đổi ghi `AuditLog` (ai, cũ→mới, khi nào). Không có audit thì admin bị chiếm = mở toang hệ thống không dấu vết.

---

## B. Anti-fake — chống chấm hộ / ảnh / video

> Kết luận đã chốt: **bỏ mức "2 frame so sánh khác biệt"** — ảnh in rung tay vẫn khác nhau (lọt), replay vốn có chuyển động (lọt hoàn toàn). Mức tối thiểu là challenge ngẫu nhiên.

### B1. Mức tối thiểu: randomized challenge-response [Critical]
- Vì sao blink EAR thụ động cũng chưa đủ: video người thật chớp mắt thì EAR vẫn nhảy đúng → replay vẫn qua. Phải **random** mới có ý nghĩa.
- Fix:
  - [ ] Server sinh lệnh ngẫu nhiên mỗi lần chấm ("quay trái", "quay phải", "chớp mắt 2 lần"), FE hướng dẫn, AI check landmark đổi theo đúng lệnh.
  - [ ] Dùng đúng bộ landmark dlib sẵn có (không thêm model nặng).
  - [ ] Mỗi challenge có nonce + hết hạn ~15s; từ chối frame cũ (chống replay).

### B2. Ảnh tĩnh / màn hình điện thoại [Critical]
- Hiện tại: không có liveness — qua được nếu encoding khớp.
- Chặn bằng B1 + từ chối ảnh quá phẳng/tái chụp ở bước preprocess (để tương lai, không ưu tiên).

### B3. Face chưa đăng ký / đổi ngoại hình [Medium]
- Hiện tại: `CheckInController.java:56-58` báo "chưa đăng ký khuôn mặt", phải gặp admin.
- Case: nhân viên mới ngày đầu chưa có face; đổi tóc/kính/râu bị reject liên tục.
- Fix:
  - [ ] Luồng "check-in thủ công ngày đầu": manager bảo lãnh + audit log (hiện chỉ có `manualCheckout`, thiếu `manualCheckin` — cần thêm).
  - [ ] Luồng "đăng ký lại face": chụp 3 góc, admin duyệt.

### B4. Mượn máy + đứng tại công ty [High]
- Chặn bằng B1 (liveness) + C (GPS/QR tầng) kết hợp: đúng chỗ nhưng mặt giả vẫn rớt ở challenge.

---

## C. Vị trí GPS + tầng lầu

### C1. Ngồi nhà bấm check-in (7h45 ở nhà, ca 8h) [Critical] (đã kiểm chứng)
- Hiện tại: `CheckInController.java:49` → `LocationService.validateGps` tin `lat/lng` client gửi. Fake GPS / sửa DevTools là qua.
- Kết luận đã chốt về accuracy: **`accuracy` cùng payload với `lat/lng`, cùng sửa được → chỉ log để đối soát, không dùng để chặn.** Chặn `accuracy > 100m` chỉ phạt đúng người thật bị drift.
- Fix:
  - [ ] Log `accuracy + distance` vào `attendance.note` để đối soát (giữ).
  - [ ] Bỏ chặn theo accuracy (đã chốt).
  - [ ] Check phụ: cảnh báo IP lạ; WiFi BSSID chỉ khi có app native (browser không đọc được).
  - [ ] Mock-location detection để dành khi làm app native.

### C2. GPS trôi trong tòa nhà [High]
- Ngồi đúng công ty nhưng drift 150m → từ chối oan.
- Fix:
  - [ ] Retry 3 lần cách nhau 10s, lấy vị trí tốt nhất.
  - [ ] Đưa tọa độ + radius ra config (hiện hardcode `LocationService.java:10-12`: `21.0183, 105.8095, 100m`).
  - [ ] Nới radius theo thực tế mặt bằng.

### C3. Đồng hồ client sai [Medium]
- Máy user 7h59, server 8h06 → tính `LATE` theo server, user cãi.
- Fix: mọi status tính theo giờ server (đã đúng); FE hiển thị **giờ server** + countdown.

### C4. Công ty tầng 8, chấm ở tầng 1 [Critical]
- Gốc vật lý: GPS chỉ có 2D, sai số đứng ±15m, 1 tầng ~3m → **không bao giờ phân biệt tầng bằng GPS**. `coords.altitude` trong nhà gần như luôn `null`; barometer lệch theo máy → loại.
- Fix theo thứ tự rẻ → đắt:
  1. [ ] **QR động tại tầng 8 (khuyến nghị):** tablet ở cửa hiện QR xoay 30s, JWT server ký gồm `floorId + timestamp + nonce`, dùng 1 lần. Luồng chấm = quét QR + face + GPS trong 1 flow. QR tĩnh in giấy **cấm** (chụp gửi Zalo là xong).
  2. [ ] WiFi BSSID — chỉ app native, web bỏ qua.
  3. [ ] BLE beacon — tốt nhất UX nhưng tốn phần cứng, để slide tương lai.
- Combo bảo vệ: GPS (chống ở nhà) + QR động (chống sai tầng) + Face (định danh) + challenge (chống ảnh).

---

## D. Thời gian & ca kíp

### D1. Check-in sớm 7h45 (ca 8h) [Medium]
- Hiện `ON_TIME`, giờ clamp từ 8h (`calculateActualWorkingMinutes`) — đúng nhưng FE không giải thích → user tưởng được cộng giờ.
- Fix: báo "bạn check sớm, giờ tính từ 8h00".

### D2. Ranh giới trễ 8h05'59" vs 8h06'01" [Medium]
- Grace 5p. Fix: hiện giờ server + log đến giây.

### D3. Check-in ngoài giờ `OUT_TIME` [High]
- Payroll hiện **bỏ rơi `OUT_TIME`**: 0 công, 0 vắng, im lặng (xem thêm mục E).
- Fix: định nghĩa explicit — 0 công + cảnh báo + bucket riêng, không được rơi qua khe.

### D4. Quên check-out / double check-in [Critical] (đã kiểm chứng)
- Scheduler 23h chốt `QUÊN CHECK-OUT` nhưng `AttendanceRepository.java:24` chỉ tìm `IN ('ON_TIME','LATE','OUT_TIME')` → bản `LÀM TỪ XA / CHỜ DUYỆT` kẹt vĩnh viễn.
- `saveCheckIn` không unique `(user_id,date)`, không transaction → F5 dính 2 bản ghi.
- Hôm qua quên checkout, hôm nay vẫn cho check-in → 2 ca mở song song.
- Fix: mở rộng whitelist query + unique constraint + `@Transactional` + chặn check-in khi còn ca mở hôm trước.

### D5. Ca đêm 22h–06h [Critical]
- `saveCheckOut` lấy shift theo ngày check-out (sai ca); check-in 05h sáng bị `LATE` oan; scheduler skip `VẮNG MẶT` cho ca đêm (nghỉ không phép mà không bị ghi vắng); OT check nhầm ngày.
- Fix: mọi tính toán ca đêm neo theo **ngày bắt đầu ca**, không phải ngày hiện tại.

---

## E. Remote / phép / OT / payroll

### E1. Remote bypass toàn bộ kiểm soát [Critical]
- `RemoteCheckInController.java:37-65`: không GPS, không face, chỉ cần `reason`. Duyệt xong (`LÀM TỪ XA`) không có giờ checkout nhưng payroll vẫn +1 công.
- Fix: deadline gửi (vd trước 8h30) + quota (vd 2 ngày/tuần) + cho phép hủy khi đang `CHỜ DUYỆT` để đi làm trực tiếp + giờ giấc remote explicit.

### E2. Payroll nuốt status im lặng [Critical] (đã kiểm chứng + mở rộng)
- `ReportService.java:83-93`: `OUT_TIME`, `CHỜ DUYỆT TỪ XA`, `TỪ CHỐI` rơi qua **mọi** nhánh — không công, không vắng, không cảnh báo.
- Dead-branch: `"LATE_AND_EARLY_LEAVE".contains("LATE") == true` nên nhánh `LATE` nuốt trước, nhánh `LATE_AND_EARLY_LEAVE` không bao giờ chạy → thiếu 50k/người/lần vi phạm kép.
- Fix: nhánh `else` cuối quăng vào bucket `UNKNOWN` + log warn (fail-loud); sắp lại thứ tự check từ cụ thể đến chung.

### E3. `QUÊN CHECK-OUT` phạt 3 lần sai tên [High]
- Hiện: `paidDays += 0.5` + `lateDays++` → mất nửa công + phạt 50k + đẩy vào cột "đi muộn" (sai bản chất).
- Fix: tách cột riêng `forgotCheckoutDays`. Mức 0.5/1.0/0 là quyết định sản phẩm — ghi lý do vào báo cáo, đừng chốt ngầm trong code.

### E4. Status ma + ngày lễ [Medium]
- `NỬA NGÀY` có trong payroll nhưng không có luồng tạo. Thiếu bảng ngày lễ. OT nửa đêm chưa định nghĩa tính vào ngày nào.

---

## F. Khẩu trang & kính râm [High]

- Gốc: dlib cần đủ mắt-mũi-miệng; mask → landmarks mất → encoding lệch → false-reject hàng loạt.
- Quy tắc: **không enroll bằng ảnh mask**; ảnh đăng ký luôn mặt trần.
- Luồng: mask-detect trước verify (landmarks miệng/mũi confidence thấp → `MASKED`) → FE hướng dẫn "kéo khẩu trang ~2s để chấm" → ốm phải đeo suốt thì manager check-in thủ công + audit.
- Kính râm che mắt còn tệ hơn mask — cùng SOP. Test có/không mask log `distance` làm số liệu báo cáo.

---

## G. Gốc rễ status String (đọc trước khi vá E)

> Kết luận sau kiểm chứng: vá từng chỗ ở E thì tháng sau lại lệch. Gốc là status String tự do + **3 whitelist rời rạc** nói 3 kết quả khác nhau:
> `findActiveCheckInForCheckOut` (`IN ON_TIME,LATE,OUT_TIME`) vs `countWorkingDays` (`IN ON_TIME,LATE,LÀM TỪ XA`) vs `generateMonthlyPayroll` (contains-tự do).
> `EARLY_LEAVE` nơi tính công nơi không; `CÓ PHÉP`/`QUÊN CHECK-OUT` vắng mặt khỏi `countWorkingDays`.

- Fix đúng tầng:
  - [ ] Bước 1: Enum `AttendanceStatus` (chống typo).
  - [ ] Bước 2 (khóa): 1 `AttendancePolicy.isPaidDay() / paidRatio()` duy nhất — payroll lẫn `countWorkingDays` cùng gọi. Enum không thay thế được bước này.
- Trình bày trong báo cáo: liệt kê 3 whitelist mâu thuẫn + dead-branch 50k làm case study, rồi đưa policy-object làm giải pháp — đẹp hơn liệt kê bản vá rời rạc.

---

## Thứ tự triển khai

1. **A1 + A2 + A3-preprocess** (tách lỗi, reject multi-face, hàm chung) — 1 người, ~1 tuần, demo được ngay.
2. **B1 challenge ngẫu nhiên + C1/C2** (log accuracy-only, retry GPS, config tọa độ) + **QR động tầng 8** — ~2–3 tuần.
3. **G policy-object + D4 + D5** (unique, transaction, ca đêm) — người 2 song song.
4. **E + F** (quota remote, bucket UNKNOWN, cột riêng quên-checkout, SOP mask) — cuối.
5. BLE beacon, model liveness nặng, mock-detection native — slide tương lai.

## Tiêu chí nghiệm thu
- Mỗi mục: case test tay + kết quả mong đợi + log chứng minh (distance, GPS distance/accuracy, QR nonce dùng 1 lần).
- Demo backup: video face-pass/reject khi mạng hội trường yếu.

---

## Phụ lục: kết quả kiểm chứng đã chốt

1. **A2 bất đối xứng multi-face:** đúng — extract chặn, verify lấy `[0]`.
2. **D4 kẹt remote:** đúng — whitelist `AttendanceRepository.java:24` loại `LÀM TỪ XA / CHỜ DUYỆT`.
3. **E dead-branch:** đúng — `LATE_AND_EARLY_LEAVE` bị nhánh `LATE` nuốt, thiếu phạt 50k.
4. **Whitelist thứ ba mâu thuẫn:** `countWorkingDays:37-39` vs payroll — `EARLY_LEAVE` nơi tính nơi không.
5. **B1-dễ vô dụng:** bỏ — ảnh rung tay + replay đều lọt frame-diff; blink thụ động cũng không chặn replay, phải random challenge.
6. **C1 accuracy chặn:** bỏ — cùng payload client, chỉ log.
7. **A4 phương pháp:** FAR = ghép chéo DB (`N(N-1)/2`); FRR = thu thêm 5–10 ảnh/người; tolerance dashboard (nếu làm) kẹp `0.35–0.55` + audit log.
