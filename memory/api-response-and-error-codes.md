# Chuẩn Hóa API Response & Mã Lỗi Toàn Hệ Thống

## Context
Trước đây, các REST controller trong `core-backend` trả về dữ liệu tự do với `ResponseEntity<?>` (chuỗi văn bản thuần, Map, DTO rời rạc, hoặc ném exception không đồng nhất), khiến client/frontend khó xử lý lỗi theo dạng cấu trúc và tài liệu OpenAPI không thể hiển thị rõ ràng schema phản hồi.

## Decision
Toàn bộ API trả về từ Core Backend phải tuân thủ chuẩn cấu trúc bao gói thống nhất `ApiResponse<T>` kết hợp với bộ mã lỗi phân loại theo nghiệp vụ `ErrorCode` và cơ chế xử lý ngoại lệ tập trung `GlobalExceptionHandler`.

## Rules
- Media type không được endpoint hỗ trợ phải trả HTTP 415 với envelope `success=false`, `code=VAL_001`, thông báo tiếng Việt; không để HttpMediaTypeNotSupportedException rơi vào generic 500. Client phải tuân thủ multipart theo OpenAPI của submit đơn nghỉ.
1. **Cấu trúc ApiResponse<T>**:
   - `success` (boolean): `true` khi xử lý thành công, `false` khi có lỗi.
   - `code` (String): Mã kết quả chuẩn (`SUCCESS`, hoặc mã lỗi thuộc enum `ErrorCode` như `AUTH_001`, `ATT_003`,...).
   - `message` (String): Thông điệp mô tả dễ hiểu cho người dùng/lập trình viên.
   - `data` (T): Payload dữ liệu trả về (null nếu là lỗi hoặc void action).
   - `errors` (Object): Thông tin chi tiết lỗi (ví dụ map lỗi validation từng field).
   - `timestamp` (Instant): Thời điểm phản hồi theo chuẩn ISO-8601.

2. **Quy ước mã lỗi (ErrorCode)**:
   - `SYS_xxx`: Lỗi hệ thống, máy chủ, cơ sở dữ liệu (`SYS_001` đến `SYS_006`).
   - `AUTH_xxx`: Lỗi xác thực, phân quyền, mật khẩu, JWT (`AUTH_001` đến `AUTH_009`).
   - `VAL_xxx`: Lỗi validation dữ liệu đầu vào (`VAL_001`, `VAL_002`).
   - `ATT_xxx`: Lỗi nghiệp vụ điểm danh, GPS và nhận diện khuôn mặt AI (`ATT_001` đến `ATT_013`).
   - `SHIFT_xxx`: Lỗi quản lý ca làm việc và lịch trình (`SHIFT_001` đến `SHIFT_005`).
   - `REQ_xxx`: Lỗi đơn từ, nghỉ phép, giải trình (`REQ_001` đến `REQ_006`).
   - `USER_xxx`: Lỗi quản lý người dùng, nhân viên (`USER_001` đến `USER_004`).

3. **Xử lý ngoại lệ**:
   - Nghiệp vụ khi gặp lỗi phải ném `AppException(ErrorCode, ...)` thay vì trả về `ResponseEntity` thủ công với mã lỗi tự định nghĩa.
   - `GlobalExceptionHandler` (`@RestControllerAdvice`) tự động bắt `AppException`, lỗi validation `MethodArgumentNotValidException`, `AccessDeniedException` và ném về định dạng `ApiResponse<Object>` với HTTP Status tương ứng.
   - Tham số ngày/kiểu request sai phải trả HTTP 400 `VAL_001`; phương thức HTTP không được endpoint hỗ trợ phải trả HTTP 405 `SYS_004`. Hai trường hợp này không đi vào handler tổng quát HTTP 500.

4. **Tích hợp OpenAPI**:
   - Khi chỉnh sửa hoặc viết mới controller/DTO, luôn chạy `.\scripts\generate-openapi.ps1` để cập nhật `openapi.json` và `openapi.yaml`.
   - Nested DTO tên chung `Request`/`Response` phải có `@Schema(name=...)` duy nhất theo miền. Sau khi generate, kiểm đường dẫn endpoint tham chiếu đúng schema và các thuộc tính nghiệp vụ; chỉ test compile không phát hiện schema trùng tên.

## Impact
- Frontend và các client tích hợp có một hợp đồng API đồng nhất, dễ dàng bắt mã lỗi `code` để hiển thị thông báo đa ngôn ngữ hoặc điều hướng logic (ví dụ `AUTH_006` buộc đổi mật khẩu).
- OpenAPI tài liệu hóa chính xác schema phản hồi chuẩn của toàn hệ thống.
