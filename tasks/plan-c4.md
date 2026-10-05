# Implementation Plan: Gộp C4 (RF liveness) vào AI service

## Overview

Route `POST /api/v1/liveness` hiện chỉ dùng MiniFASNet (`score >= 0.5`). Gộp Random Forest
vừa train (`models/liveness_rf.pkl`, accuracy 94%, ngưỡng 0.65) làm verdict chính — RF đã
fuse sẵn `liveness_score` + texture + histogram nên thay luôn ngưỡng MiniFASNet đơn.
Backend KHÔNG đổi (response giữ key `live`).

## Hiện trạng khảo sát (2026-09-14)

Đã có: route `/liveness` (`app.py:363`), `liveness.py` (inference đã fix), Dockerfile COPY
`liveness.py` + `models/`, `FaceAiClient.verifyLiveness` + enum SPOOF + wiring controller,
`models/liveness_rf.pkl` (train 2026-09-14: 4232 mẫu, FAR 0.8% / FRR 15% @0.65).
Thiếu: `requirements.txt` chưa có scikit-learn/scipy; chưa có code inference RF trong service;
chưa có env `RF_LIVENESS_THRESHOLD`.

## Architecture Decisions

1. **Verdict = RF (`rf_proba >= 0.65`)**, MiniFASNet còn vai trò feature đầu vào + log đối soát.
   Response giữ `live`, `score` (MiniFASNet, tương thích backend cũ) + thêm `rf_proba`, `rf_live`.
2. **Giữ nguyên `LIVENESS_THRESHOLD=0.5`** — feature nhị phân `liveness_live` của RF được train
   với 0.5, đổi sẽ lệch feature. Ngưỡng mới là `RF_LIVENESS_THRESHOLD=0.65` (env riêng).
3. **Không thêm opencv vào container**: tái tạo features bằng numpy/PIL thuần
   (gray `0.299/0.587/0.114` == `cv2.BGR2GRAY`; hist 16-bin == `calcHist`; Laplacian/occlusion
   tái dùng `liveness.py`). Thứ tự cột lấy từ `feature_names` lưu trong pkl.
4. **Fail-closed**: thiếu pkl → route 500 + log rõ (backend map AI_DOWN, chặn check-in)
   thay vì lặng lẽ hạ cấp về MiniFASNet.
5. Dùng bbox **dlib** của service (chuẩn hơn Haar lúc train) — chấp nhận domain-shift nhỏ,
   smoke test sẽ xác nhận.

## Task List

### Phase 1: Service

- [ ] Task 1: `requirements.txt` += `scikit-learn==1.9.1`, `scipy` (khớp env train)
- [ ] Task 2: mới `ai-face-service/rf_liveness.py` — lazy-load pkl, `predict_rf()` thuần numpy/PIL
- [ ] Task 3: `app.py` `/liveness` — gọi RF, verdict + response mới (giữ key cũ)
- [ ] Task 4: `docker-compose.yml` += `RF_LIVENESS_THRESHOLD: 0.65` (giữ `LIVENESS_THRESHOLD: 0.5`)

### Checkpoint: Service

- [ ] `docker build` image AI thành công (bắt lỗi tương thích numpy/sklearn ngay đây)
- [ ] Smoke test `/liveness`: 1 ảnh live + 1 ảnh spoof từ `dataset/_celeba_full` → live=true/false đúng
- [ ] Unit test AI hiện có vẫn pass (nếu có)

### Phase 2: Đóng

- [ ] Task 5: cập nhật `docs/face-verification-memory.md` (C4: testbench → đã gộp; ngưỡng RF 0.65)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| pkl train bằng numpy 2.x/sklearn 1.9.1, container numpy 1.26.2 | High | Pin đúng version ở Task 1; docker build + smoke test ở checkpoint; nếu lỗi thì retrain trong container hoặc nới numpy |
| Bbox dlib vs Haar lệch feature | Medium | Smoke test với ảnh thật quyết định; ngưỡng 0.65 đã có margin (FAR 0.8%) |
| 3-frame buffer × RF: latency +? | Low | RF inference ~ms (numpy), không đáng kể so với MiniFASNet + dlib |

## Open Questions

- Không còn. Nếu smoke test fail sẽ quay lại tune (ghi vào memory, không đoán mò).
