# Implementation Plan: Buffer 3-frame confirm cho check-in/out khuôn mặt

## Overview

Chuyển luồng verify 1:1 từ **1 frame đơn** sang **3 frame liên tiếp, majority vote (≥2/3 MATCH)** cho 2 endpoint
`POST /api/v1/attendance/face-check-in` và `face-check-out`. Mục tiêu: loại lỗi frame đơn xấu
(mờ/rung/sáng xấu) gây FRR oan và chống replay ảnh tĩnh lọt do 1 frame đẹp — đúng ý `3b` trong
`docs/face-verification-memory.md` (buffer xác nhận 3 frame liên tiếp). Verdict giữ ở **server-side**
(đúng chuẩn eKYC `3c`), FE chỉ thu frame.

## Architecture Decisions

1. **Backend-driven, 1 request:** FE chụp 3 frame cách nhau ~300ms, gửi 1 request với mảng `frames`.
   Không làm 3 request riêng (tránh verdict phía client, tránh validate GPS 3 lần).
2. **Luật vote:** `required = (N >= 3) ? 2 : N` — 3 frame cần ≥2 MATCH; fallback N=1 giữ hành vi cũ
   (tương thích client cũ/testbench).
3. **Early-exit:** đủ 2 MATCH → pass ngay (không verify frame 3); đủ 2 non-MATCH → reject ngay.
   Case genuine chỉ tốn ~2x latency thay vì 3x; case spoof reject nhanh từ frame 1-2.
4. **Thứ tự giữ nguyên:** liveness trước, verify 1:1 sau, fail thì không lưu snapshot (quy tắc C4).
   Áp dụng cho **từng frame** (frame nào liveness fail → frame đó tính non-MATCH, dừng sớm nếu đủ 2).
5. **Snapshot:** lưu frame MATCH đầu tiên (đảm bảo ảnh bằng chứng chứa mặt đã verify).
6. **Không đụng AI service** (`app.py`, `liveness.py` giữ nguyên) và không đụng `FaceAiClient`
   (tái dùng `verifyLiveness`/`verifyFaceDetailed` từng frame).
7. **Không scope-creep:** không log distance (việc C3/C6 riêng), không đụng remote-check-in,
   không thêm ngưỡng mới.

## Task List

### Phase 1: Backend (tasks tracked in todowrite)

- [ ] Task 1: `CheckInController` — thêm `verifyFrames(frames, knownEncoding)` + dùng cho check-in/out
- [ ] Task 2: Build backend (`mvn -q compile`) thành công

### Checkpoint: Backend

- [ ] Build pass, 2 endpoint vẫn nhận `image_base64` cũ (fallback N=1)

### Phase 2: Frontend

- [ ] Task 3: `employee_dashboard.html` — chụp 3 frame ~300ms, gửi `frames`, hiển thị tiến trình

### Checkpoint: Complete

- [ ] E2E tay: check-in genuine pass, giơ ảnh bị reject, ngắt 1 frame mờ vẫn pass (2/3)
- [ ] Cập nhật `docs/face-verification-memory.md` (mục C2 Thực tế + C6)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Latency genuine tăng ~2x, vượt NF1 (<5s) | Medium | Early-exit sau 2 MATCH; dlib encode CPU ~1-2s/frame → ~2-4s vẫn trong ngưỡng; đo thực tế ở checkpoint |
| Payload 3 JPEG (~1-1.5MB JSON) vượt giới hạn | Low | Mỗi ảnh ≤4MB như cũ; tổng vẫn dưới limit JSON mặc định của Spring; fallback gửi ít frame hơn nếu lỗi |
| FE chụp frame trùng nhau (camera đứng yên) | Low | Cách nhau 300ms + user giữ máy tự nhiên rung nhẹ; đây là bản buffer chống frame đơn xấu, không phải challenge chống replay (việc của C5) |

## Open Questions

- Không còn — luật vote và snapshot đã chốt ở trên. Nếu e2e thấy FRR vẫn cao do 1 frame mờ,
  sẽ nới rule hoặc giảm chất lượng JPEG frame 2/3, ghi lại vào memory.
