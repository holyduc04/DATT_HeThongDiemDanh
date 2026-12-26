2026-12-26 ; Perf - Loại bỏ ONNX fork-stall trên `ai-service` (`-w 1 --threads 4`, bỏ `--preload`), tắt spin-wait và chuyển 3 model Face sang Lazy Load (`IL-134`)

#### Mô tả:
- `docker-compose.yml`: chuyển `ai-service` từ `gunicorn --preload -w 2` sang `gunicorn -w 1 -k gthread --threads 2` (triệt tiêu lỗi ONNXRuntime không fork-safe, khớp đúng 2 core CPU) và cấu hình `AI_WARMUP_FACE_MODELS=false`, `AI_EMBEDDING_THREADS=1`, `OMP_NUM_THREADS=1`, `OMP_WAIT_POLICY=PASSIVE` (đo thực chứng: `threads=1` đạt `48,5 ms` nhanh gấp 2,37× `threads=4` = `114,8 ms`).
- `ai-service/text_embedder.py`: truyền rõ `threads=EMBEDDING_THREADS` và `providers=["CPUExecutionProvider"]` khi tạo `TextEmbedding`.
- `ai-service/app.py`: `warmup_models()` mặc định chỉ pre-warm `text_embedder` (vì luồng điểm danh async đã do `ai-verify-worker` xử lý); 3 model Face (`SCRFD`, `MiniFASNetV2`, `ArcFace`) tự lazy-load khi có request `/extract-face` hoặc `/verify-face`.

---

2026-12-17 ; Perf - Áp dụng Thread Pooling dùng chung cho tác vụ tải ảnh MinIO trong `worker.py`

#### Mô tả:
- `ai-service/worker.py`: tái sử dụng `_DOWNLOAD_POOL = ThreadPoolExecutor(max_workers=3, thread_name_prefix="minio-dl")` suốt vòng đời worker thay vì khởi tạo và hủy mới pool ở từng lượt xác thực khuôn mặt.

---

2026-12-15 ; Refactor - Tách Static Config sang `config.json` và Constants sang `config.py`

#### Mô tả:
- Bổ sung `ai-service/config.json` lưu tập trung các Static Config không phải secret (`onnx_intra_threads`, `onnx_inter_threads`, `log_level`, `arcface_tolerance`, `liveness_threshold`, `rf_liveness_threshold`, `occlusion_threshold`).
- Bổ sung `ai-service/config.py` cố định các Constants hợp đồng (`DETECTOR_TYPE`, `DETECTOR_INPUT_SIZE=320`, `MAX_IMAGE_BYTES`, `LOCAL_EMBEDDING_MODEL`, `QUEUE_REQUEST/RESULT/DLQ`, `MINIO_BUCKET_NAME`), cập nhật `ai-service/Dockerfile` sao chép thêm `config.py` & `config.json`, và nối 8 tệp (`app.py`, `worker.py`, `detector.py`, `embedder.py`, `liveness.py`, `rf_liveness.py`, `text_embedder.py`, `verify_pipeline.py`) đọc thống nhất từ `config.py`.
- Kiểm chứng `py_compile` 9/9 tệp đạt 100% và xác minh giá trị nạp đúng từ `config.json`.

---

2026-12-11 ; Fix - Trả `cropped_face` dạng Data-URL và đồng bộ image Docker `arcface_mobilefacenet.onnx` (IL-125)

#### Mô tả:
- Cập nhật [app.py](ai-service/app.py): trả `cropped_face` với tiền tố `data:image/jpeg;base64,` ở `/api/v1/extract-face`.
- Rebuild `ai-service` và `ai-verify-worker` để đồng bộ bản model `/app/models/arcface_mobilefacenet.onnx` hợp lệ (khắc phục lỗi `INVALID_PROTOBUF` trên container cũ).
- Kiểm thử `python -m unittest discover -s . -p "test_*.py" -v` đạt **20/20 pass**.

---

2026-12-10 ; Perf/Breaking - Bỏ Dlib 128-D, chỉ hỗ trợ ArcFace 512-D

#### Mô tả:
- Chốt chiều vector 512 ngay trong code; bỏ `AI_FACE_ALLOWED_DIMENSIONS` khỏi `.env`, Compose và backend config. Các API/worker từ chối vector khác 512.
- Xóa `DlibEmbedder` và prewarm Dlib khỏi API service và worker; extraction/verification chỉ dùng ArcFace. Gỡ lựa chọn model và tolerance Dlib đã không còn dùng.
- Cập nhật kiểm thử contract để khẳng định vector 128-D bị từ chối; chưa chạy test theo yêu cầu hiện tại.

---

# AI Face Service Changelog

2026-12-10 ; Fix - Chốt thời gian chờ queue tại lúc worker nhận job

#### Mô tả:
- Tính `queue_wait_ms` tại đầu xử lý message, tránh cộng nhầm thời gian tải frame và chạy AI vào thời gian chờ queue.

---

2026-12-10 ; Chore - Đo thời gian tải frame và các bước pipeline verify async

#### Mô tả:
- Worker log `[PIPELINE_TIMING]` cho thời gian chờ queue, tải frame MinIO, tổng verify, từng frame (detect/occlusion/PAD), face embedding/so khớp và publish kết quả.
- Truyền `jobUuid` nội bộ vào pipeline để đối chiếu log; không ghi dữ liệu ảnh hoặc face encoding.

---

2026-12-07 ; Perf/Fix - Tinh gọn pipeline PAD thuần `MiniFASNetV2`, chuẩn hóa sáng cục bộ chip `112×112` & tải MinIO song song

#### Mô tả:
- Loại bỏ `predict_rf` / `liveness_rf.pkl` (dính shortcut histogram hậu cảnh & domain CelebA-Spoof) và bỏ `normalize_photometric_gamma` toàn khung khỏi [verify_pipeline.py](ai-service/verify_pipeline.py), [app.py](ai-service/app.py), [worker.py](ai-service/worker.py); chuyển sang chống giả mạo thuần `MiniFASNetV2` (`2.7×` quanh mặt, giữ nguyên ngưỡng `LIVENESS_THRESHOLD=0.50`).
- Bổ sung chuẩn hóa sáng cục bộ theo dải trong `occlusion_scores` ([liveness.py](ai-service/liveness.py)) để giảm báo nhầm che mắt khi ngược sáng, và chuẩn hóa ánh sáng riêng trên chip `112×112` sau căn chỉnh 5 điểm mốc trong `align_face_112` ([embedder.py](ai-service/embedder.py)).
- Tải song song `frame_keys` từ MinIO trong [worker.py](ai-service/worker.py) (`ThreadPoolExecutor`) và ưu tiên chọn `best_frame_index` theo không che, thẳng mặt (`|yaw_ratio|`), `distance` thấp và sắc nét nhất trong [verify_pipeline.py](ai-service/verify_pipeline.py).
- Thêm script huấn luyện tham khảo [train_pad_cnn_kaggle.py](ai-service/testbench/train_pad_cnn_kaggle.py) và cập nhật unit tests [test_occlusion_policy.py](ai-service/test_occlusion_policy.py), [test_detector_embedder.py](ai-service/test_detector_embedder.py), [test_verify_batch.py](ai-service/test_verify_batch.py).

---

2026-12-06 ; Feat - Worker RabbitMQ `worker.py` và pipeline 2 tầng có Early Breaker (`verify_pipeline.py`)

#### Mô tả:
- Tách pipeline xử lý khuôn mặt 2 tầng kèm cơ chế ngắt sớm (`Early Breaker`) vào [verify_pipeline.py](ai-service/verify_pipeline.py) (`verify_frames_batch`, `compute_yaw_ratio`, `parse_allowed_dimensions`) và endpoint HTTP `/api/v1/verify-batch` trên [app.py](ai-service/app.py): giả mạo (`SPOOF`) dừng ngay với 0ms ArcFace; >=2 frame lỗi Stage-1 dừng trước frame 3; ưu tiên Top-2 frame không che khuất & ít nghiêng mặt (`|yaw_ratio|`), chỉ đánh giá frame 3 khi 1/2 frame khớp.
- Ghim thread ONNXRuntime CPU (`AI_ONNX_INTRA_THREADS=2`, `AI_ONNX_INTER_THREADS=1`, `ORT_ENABLE_ALL`) trên [liveness.py](ai-service/liveness.py), [detector.py](ai-service/detector.py) (`AI_DETECTOR_INPUT_SIZE=320`) và [embedder.py](ai-service/embedder.py) (bổ sung `embed_batch`).
- Bổ sung consumer hàng đợi độc lập [worker.py](ai-service/worker.py) (`pika==1.3.2`, `minio==7.2.7` trong `requirements.txt`, `Dockerfile`): `prefetch_count=1`, tải frame từ MinIO theo Claim-Check, chạy pipeline 2 tầng và publish sang `verify.result.q` trước khi ACK (hoặc đẩy DLQ `verify.dlq.q` khi message hỏng).
- Thêm bộ unit test [test_verify_batch.py](ai-service/test_verify_batch.py); chạy trong Docker pass **18/18 tests** (`test_pad_liveness.py`, `test_occlusion_policy.py`, `test_detector_embedder.py`, `test_verify_batch.py`).

---

2026-12-06 ; Config - Đọc `AI_FACE_ALLOWED_DIMENSIONS` (mặc định `128,512`) thống nhất cho các endpoint verify

#### Mô tả:
- Bổ sung `_parse_allowed_dimensions` và `ALLOWED_FACE_DIMENSIONS` trong `app.py` đọc từ biến môi trường `AI_FACE_ALLOWED_DIMENSIONS`.
- Áp dụng `ALLOWED_FACE_DIMENSIONS` đồng nhất trên `/api/v1/verify-face`, `/api/v1/verify` và `/api/v1/test/verify-face` (hỗ trợ động theo độ dài vector đã lưu).

---

2026-12-06 ; Feat - Nâng cấp Detector SCRFD-500M và ArcFace 512-D căn chỉnh 5 điểm mốc (Bước 2 — nhận diện mặt che 1 phần)

#### Mô tả:
- Bổ sung `detector.py` dùng `SCRFD-500M` ONNX (`models/det_500m.onnx`, `2.41 MB`, pure numpy/PIL, fallback edge-pad + `dlib HOG`) trả bounding box kèm 5 điểm mốc khuôn mặt.
- Nạp weights chính thức `models/arcface_mobilefacenet.onnx` (`12.99 MB`, `w600k_mbf.onnx`), nâng cấp `embedder.py` với biến đổi tương đồng 5 điểm mốc (`112×112`), chuẩn hóa RGB InsightFace và cache singleton `_embedder_cache`.
- Cập nhật `app.py`, `Dockerfile` và `docker-compose.yml`: `/api/v1/extract-face` sinh vector `512-D` khi bật `AI_EMBEDDER_TYPE=arcface`; `/api/v1/verify` và `/api/v1/verify-face` tự động chọn `ArcFaceEmbedder (512-D)` hoặc `DlibEmbedder (128-D)` theo `len(known_encoding)`, giữ nguyên tương thích ngược cho tài khoản cũ và pre-warm cả 2 engine.
- Tạo `testbench/benchmark_arcface_threshold.py` đo trên 1.000 cặp LFW: `ROC-AUC = 0.997500`, `100%` detect trên mặt trần / che nửa dưới / che mắt; chốt `AI_ARCFACE_TOLERANCE = 0.70` (Clean `FAR = 0.00%`, Clean `FRR = 1.80%`, `HTER = 0.90%`, Mask `FRR = 14.40%`, Glasses `FRR = 10.20%`).
- Thêm `test_detector_embedder.py`; rebuild `attendance-ai-service` (`healthy`) và xác nhận **12/12 unit test PASS** trong image Docker (`test_pad_liveness.py`, `test_occlusion_policy.py`, `test_detector_embedder.py`).

#### Pending:
- Thử nghiệm E2E trên webcam thật (khẩu trang, kính râm, ảnh thẻ, video replay) và cập nhật mẫu 512-D cho tài khoản test.

---

2026-12-06 ; Feat - Nâng cấp PAD liveness classifier lên HistGradientBoostingClassifier (50k CelebA-Spoof)

#### Mô tả:
- Bổ sung `testbench/train_pad_from_parquet.py` để tái huấn luyện mô hình PAD 56 đặc trưng trên 50.000 mẫu CelebA-Spoof (`35.000 train / 15.000 val` tách theo `subject_id` từ `data/features_50k.parquet`, đã sửa scale `_BB.txt` từ hệ `224×224`) bằng đúng `scikit-learn 1.9.1`.
- Xuất `models/liveness_rf.pkl` dùng `HistGradientBoostingClassifier` (`1.13 MB`, `AUC = 0.982133`; tại ngưỡng `0.70`: `FAR = 4.47%`, `FRR = 9.85%`, `HTER = 7.16%`, Print `FAR = 2.59%`, Video `FAR = 1.31%`, Eyeglasses `FRR = 9.26%`).
- Cập nhật `rf_liveness.py` để guard `hasattr(clf, "n_jobs")`, ép vector đầu vào `float32` và giữ nguyên 100% contract `predict_rf`; bổ sung `test_pad_liveness.py` kiểm chứng load bundle và 56 features.

#### Pending:
- Kiểm thử hiệu chuẩn bổ sung trên webcam thật (mặt che 1 phần, ảnh thẻ, video replay) và triển khai Bước 2 (`ArcFaceEmbedder`/detector).
- Đã kiểm chứng sau build: container `attendance-ai-service` nạp thành công `HistGradientBoostingClassifier (56 features, sklearn=1.9.1)` và vượt qua 9/9 unit test (`test_pad_liveness.py` + `test_occlusion_policy.py`) trong image Docker.

---

2026-11-25 ; Feat - Gộp Local ONNX Text Embedding (`text_embedder.py`, `GET /embed/health`, `POST /embed`) vào Dịch Vụ AI Hợp Nhất (`ai-service`)

#### Mô tả:
- Tận dụng sẵn `onnxruntime`, `numpy`, `flask`, `gunicorn` của dịch vụ nhận diện khuôn mặt, cài thêm duy nhất `fastembed==0.4.2` ở layer cuối `Dockerfile` (giữ nguyên cache `dlib`) và bổ sung `text_embedder.py` dùng model `sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2` (384 chiều, tiếng Việt, ~15–40ms/câu).
- Bổ sung 2 route `GET /embed/health` và `POST /embed` trên `app.py`, pre-warm trong `warmup_models()` với `gunicorn --preload` và volume `embedding-cache:/app/model-cache`.
- Đổi tên service/container trong `docker-compose.yml` thành `ai-service` (`attendance-ai-service`), giữ nguyên toàn bộ API nhận diện khuôn mặt trên port `5000`.

---

2026-11-03 ; Fix - Yêu cầu tháo phụ kiện khi không đủ vùng mặt để xác thực

#### Mô tả:
- Verify vẫn cho phép thử nhận diện khi chỉ một vùng mắt hoặc miệng bị che; nếu cả hai vùng đạt ngưỡng che phủ thì trả `OCCLUDED` trước PAD và so khớp.
- Nếu một vùng bị che, PAD đạt nhưng so khớp thất bại, trả `OCCLUDED` để gợi ý tháo phụ kiện; không cho check-in.
- Thêm test hồi quy cho một vùng che, hai vùng che và enrollment mặt rõ.

#### Notes:
- Quyết định dựa trên heuristic texture hiện có; không khẳng định đo chính xác phần khuôn mặt nhìn thấy.
- 6/6 test quy tắc che mặt và route verify chạy thành công trong Docker.
- Đã build và cập nhật container AI; trạng thái `healthy` sau triển khai.

#### Pending:
- Cần kiểm thử camera thật với khẩu trang, kính râm, đồng thời đo FAR/FRR và lỗi giả mạo.

2026-11-03 ; Removed - Bỏ theo dõi môi trường Python cục bộ trên Git

#### Mô tả:
- Bỏ `.venv/` khỏi chỉ mục Git và thêm quy tắc ignore chung, giữ môi trường đang có trên máy.
- Giữ nguyên requirements, source và model trong `models/` để cài đặt/build lại bằng Docker.
- Bỏ theo dõi token JWT được lưu trong `testbench/token_user4.txt`; ignore các file token đầu ra tiếp theo, giữ bản cục bộ.

#### Notes:
- Không thay đổi pipeline nhận diện hoặc chống giả mạo.
- Dependency trong lịch sử Git cũ không được xóa bằng thao tác này.

#### Pending:
- Chưa nghiệm thu camera/liveness thật; không coi việc push GitHub là bằng chứng kiểm thử AI.

2026-11-03 ; Changed - Cho phép xác thực có khẩu trang/kính và giữ anti-spoof theo single-pass
