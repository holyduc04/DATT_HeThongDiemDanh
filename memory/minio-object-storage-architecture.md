# MinIO Self-Hosted Object Storage Architecture

## Context
Ban đầu dự án sử dụng Cloudinary để lưu trữ ảnh chụp lúc chấm công và tài liệu. Tuy nhiên, việc upload ảnh lên Cloudinary qua đường truyền Internet quốc tế gây ra các vấn đề nghiêm trọng:
1. Độ trễ cao (300ms – 1.500ms), cản trở mục tiêu phản hồi chấm công < 100ms.
2. Dữ liệu khuôn mặt sinh trắc học và ảnh nhân viên bị đẩy ra dịch vụ Cloud bên thứ ba, tiềm ẩn rủi ro bảo mật dữ liệu riêng tư (Biometric Privacy).
3. Giới hạn quota và băng thông của gói Cloudinary miễn phí (25 credits/tháng), nhanh chóng cạn kiệt khi hệ thống vận hành hàng ngày.

## Decision
Chuyển đổi toàn bộ giải pháp lưu trữ đối tượng tĩnh sang **MinIO Self-Hosted Object Storage** chạy trực tiếp dưới dạng Docker container trong cùng cụm `docker-compose`.

## Architecture & Conventions
1. **Container MinIO**:
   - Chạy image `minio/minio:latest` trên cổng `9000` (S3 API) và `9001` (Web Console).
   - Dữ liệu lưu bền vững qua Docker volume `minio-data:/data`.
   - Kết nối nội bộ giữa Backend và MinIO qua mạng Docker bridge: `http://minio:9000` (độ trễ socket nội bộ chỉ ~2–5ms).
2. **Bucket Structure**:
   - Bucket chính: `attendance`.
   - Tiền tố phân cấp:
     + `attendance/snapshots/` (ảnh chụp lúc check-in / check-out).
     + `attendance/avatars/` (ảnh thẻ gốc đăng ký nhận diện khuôn mặt).
     + `attendance/documents/` (đơn từ xin nghỉ / công tác).
   - Policy: Thiết lập Public Read Policy cho bucket để client/browser có thể hiển thị ảnh trực tiếp qua URL.
3. **Backend Integration (`core-backend`)**:
   - Sử dụng thư viện `io.minio:minio:8.5.10`.
   - Khởi tạo bean `MinioClient` qua `MinioConfig.java`, tự động tạo bucket và gán policy lúc khởi động nếu chưa có.
   - `FileStorageService.java` xử lý upload byte stream trực tiếp sang MinIO, với khả năng fallback sang Cloudinary nếu cấu hình `storage.type: cloudinary`.
   - Tiếp tục duy trì cơ chế `@Async("snapshotExecutor")` để đẩy tác vụ upload chạy ngầm không chặn luồng response của người dùng.

## Impact
- Độ trễ upload ảnh giảm từ 500–1.500ms xuống còn 2–5ms.
- 100% dữ liệu sinh trắc học được lưu trữ On-Premise bảo mật.
- Chuẩn S3 API giúp dễ dàng di chuyển sang AWS S3 hoặc các hạ tầng đám mây khác mà không cần thay đổi mã nguồn.
