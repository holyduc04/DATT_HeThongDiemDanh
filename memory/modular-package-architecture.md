# Kiến trúc Module hóa Package Backend (Modular Monolith)

## Bối cảnh

Trước đây, `core-backend` tổ chức theo cấu trúc tầng phẳng (Package-by-Layer): mọi controller nằm chung trong `com.attendance.controller`, service trong `com.attendance.service`, entity trong `com.attendance.model`... Với hơn 260 files, cấu trúc này gây khó khăn trong việc theo dõi luồng nghiệp vụ, bảo trì và cô lập trách nhiệm.

## Quyết định kiến trúc

Toàn bộ mã nguồn `core-backend` được tổ chức lại theo kiến trúc **Modular Monolith (Package-by-Feature)**:

1. **Thư mục Module (`com.attendance.module.<domain>`)**:
   Mỗi phân hệ nghiệp vụ là một module độc lập sở hữu đầy đủ các tầng con của nó (`controller`, `service`, `model`, `repository`, `dto`):
   - **`module.auth`**: Quản lý tài khoản, phân quyền RBAC, dữ liệu scope, xác thực, cơ cấu tổ chức (Department, Branch, JobTitle).
   - **`module.attendance`**: Chấm công quét mặt/GPS, camera, giải trình quẹt thẻ, bảng công, chốt công, snapshot ngày, statemachine và scheduler.
   - **`module.schedule`**: Ca làm việc, phân ca phòng ban, đổi ca.
   - **`module.leave`**: Đơn nghỉ phép, nghỉ chế độ, quỹ phép năm, tăng ca OT, ngày lễ, ngày công.
   - **`module.payroll`**: Tính lương, hợp đồng, chính sách phụ cấp, bảo hiểm, tạm ứng, giải ngân ngân hàng và đối soát.
   - **`module.adjustment`**: Điều chỉnh lương sau chi trả V61–V65 (Intake, Case, Run, Settlement, Proof Verifier).
   - **`module.system`**: Giám sát hệ thống, đo lường traffic, chữ ký số, báo cáo thống kê, audit log, file storage.

2. **Các thành phần dùng chung cốt lõi (Shared / Core)**:
   - `com.attendance.enums`: Toàn bộ enum dùng chung tập trung tại đây theo quy ước `memory/backend-enum-convention.md`.
   - `com.attendance.config`: Cấu hình Spring, Security, OpenApi, MinIO, WebSocket, Flyway.
   - `com.attendance.exception`: Xử lý ngoại lệ toàn cục (`AppException`, `GlobalExceptionHandler`).
   - `com.attendance.security`: Bộ lọc JWT, ngữ cảnh bảo mật (`ActorContext`, `ResourceContext`).

## Tác động & Quy tắc

- Khi bổ sung tính năng hoặc file mới, phải đặt vào đúng `module.<domain>` tương ứng. Không tạo lại các thư mục phẳng cũ ở root package `com.attendance`.
- Enum mới vẫn phải đặt tại `com.attendance.enums`.
- Cả `mvn compile` và `mvn test-compile` phải pass 100%.
