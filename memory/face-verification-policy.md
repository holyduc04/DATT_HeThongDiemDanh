# Chính sách xác thực khuôn mặt

## Context

Luồng điểm danh dùng webcam RGB, SCRFD với fallback HOG, ArcFace 512-D cho identity embedding và MiniFASNetV2 cho anti-spoofing. Người dùng cần được xác thực khi có khẩu trang, kính mắt hoặc thay đổi diện mạo, đồng thời phải giảm nguy cơ qua mặt bằng ảnh và video replay.

## Decision

- Verification được phép tiếp tục khi heuristic phát hiện occlusion ở vùng miệng/mắt, nhưng vẫn trả điểm occlusion để audit.
- Nếu cả vùng mắt và miệng đều vượt ngưỡng che phủ, verify trả `OCCLUDED` trước PAD/so khớp và yêu cầu tháo khẩu trang hoặc kính che mắt rồi thử lại. Trường hợp detector không tìm thấy mặt nhưng nghi có mặt bị che cũng giữ `OCCLUDED`.
- Nếu chỉ một vùng bị che, PAD và so khớp vẫn chạy; khi PAD đạt nhưng so khớp thất bại, trả `OCCLUDED` để người dùng tháo phụ kiện và chụp lại. Không bỏ qua PAD.
- Enrollment vẫn yêu cầu ảnh khuôn mặt rõ, không biến ảnh khẩu trang thành template chính.
- Attendance phải dùng buffer nhiều frame; tối thiểu 3 frame phải khác nhau ở tầng request và majority vote phải đánh giá toàn bộ frame.
- PAD model là verdict server-side cho ảnh/màn hình/video; frontend không được tự quyết định liveness.
- Bất kỳ frame nào bị PAD kết luận `SPOOF` phải chặn toàn bộ buffer 3 frame, kể cả hai frame khác `MATCH`.

## Rationale

Heuristic texture không đủ tin cậy để phân biệt kính/khẩu trang hợp lệ với che phủ xấu trong mọi điều kiện. Từ chối mọi occlusion gây false reject; bỏ hoàn toàn quality/PAD lại làm yếu anti-spoof. Vì vậy chỉ nới lỏng occlusion ở verify, giữ detector, single-face gate, PAD và nhiều frame.

## Constraints

- Ngưỡng FAR/FRR và liveness phải được đo lại bằng dữ liệu thật trước khi chốt vận hành.
- Webcam RGB không cung cấp bảo đảm tuyệt đối trước deepfake tinh vi hoặc tấn công có thiết bị chuyên dụng.
- Thay đổi API public phải bắt đầu từ backend source rồi regenerate OpenAPI; không sửa OpenAPI thủ công.


## Quyết định model embedding hiện hành (2026-12-10)

- **Decision:** Chỉ dùng ArcFace 512-D cho enrollment và verification. Vector khác 512 bị từ chối; không còn Dlib 128-D identity embedder hoặc prewarm. Chiều 512 là invariant của contract trong source code, không phải danh sách cấu hình env.
- **Reason:** Kiểm tra DB runtime chỉ ghi nhận 11 account có vector 512-D và không có account 128-D. Bỏ nhánh Dlib tránh nạp thêm model khi khởi động.
- **Impact:** Account cần enrollment mới phải dùng endpoint extraction ArcFace hiện hành. Detector vẫn có thể dùng fallback HOG độc lập; quyết định này chỉ gỡ Dlib khỏi identity embedding.
