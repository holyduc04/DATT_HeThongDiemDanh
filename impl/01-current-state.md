# 01. Hiện trạng và khoảng cách với thiết kế đích

## 1. Phương pháp và độ tin cậy

Khảo sát tĩnh ngày 2026-10-11, working tree có nhiều thay đổi của người dùng. `.codegraph/` không tồn tại, codebase-memory MCP không khả dụng; dùng file nguồn và tìm kiếm có giới hạn thay thế. Không coi các issue từng ghi Resolved là chứng minh code hiện tại đúng. Khảo sát phụ bị giới hạn sử dụng nên không có kết quả review độc lập; báo cáo dựa trên đọc trực tiếp của agent chính.

Không truy vấn DB đang chạy, không chạy ứng dụng/test nghiệp vụ, không đọc `.env`, không đưa credential/ảnh khuôn mặt/fixture cá nhân vào tài liệu. Các nhận định thiếu chức năng bên dưới chỉ áp dụng các file được dẫn, không phải chứng minh toàn repo không có implementation khác.

## 2. Nền tảng có trong repository

| Thành phần | Bằng chứng | Ý nghĩa cho thiết kế |
| --- | --- | --- |
| Spring Boot 3.5.16, Java 25 LTS, JPA, Security, Flyway, MySQL, JWT, WebSocket, POI | [pom.xml](../core-backend/pom.xml) | Giữ backend hiện có, chia Module trước khi cân nhắc dịch vụ mới |
| React, Vite, Ant Design, Axios, STOMP, Tailwind | [package.json](../frontend/package.json) | Giữ React, không tạo frontend thay thế |
| MySQL 8, Flask/Gunicorn, backend, MinIO, frontend | [docker-compose.yml](../docker-compose.yml) | Đây là topology cấu hình repo, không xác nhận container đang chạy |
| Model AI 1:1, liveness, embedding qua Flask | [app.py](../ai-face-service/app.py), [FaceAiClient](../core-backend/src/main/java/com/attendance/service/FaceAiClient.java) | AI cung cấp kết quả xác minh, không là nơi cấp quyền nhân sự |
| Storage chọn MinIO/Cloudinary, trả URL file | [FileStorageService](../core-backend/src/main/java/com/attendance/service/FileStorageService.java) | Cần kiểm quyền tải bằng chứng, không chỉ kiểm quyền đọc JSON |
| OpenAPI hiện hành | [core-backend/openapi.json](../core-backend/openapi.json) | Nguồn contract, không suy ra contract bằng controller |
| HTML tĩnh legacy bên cạnh React | [static](../core-backend/src/main/resources/static) | Cần kiểm kê và ngừng đường legacy sau chuyển tiếp, tránh bề mặt quyền khác nhau |

## 3. Bằng chứng thực thi cần xử lý

| ID | Quan sát trong source | Khoảng cách / hướng xử lý |
| --- | --- | --- |
| E01 | [RbacService.getPermissionsForUser](../core-backend/src/main/java/com/attendance/service/RbacService.java) hợp quyền từ chức danh, systemRoles, fallback role legacy thành tập mã phẳng | Không biểu diễn permission đi với scope riêng. Chức danh chỉ còn gợi ý template; cấp quyền phải có nguồn bổ nhiệm rõ |
| E02 | [UserRole](../core-backend/src/main/java/com/attendance/enums/UserRole.java) có `MANAGER("ROLE_MANAGER")`; V11 seed `ROLE_LINE_MANAGER` | Chuẩn hóa canonical bằng migration có mapping và audit; không dùng fallback EMPLOYEE để che mã lạ |
| E03 | [DataScopeService](../core-backend/src/main/java/com/attendance/service/DataScopeService.java) dùng role để trả cả tenant; `canAccessUser` trả true cho ADMIN/EXECUTIVE/HR/PAYROLL mà không đọc tenant target | Thay bằng đánh giá action + tenant + scope đúng target. Đây là quan sát code, chưa tuyên bố khai thác runtime |
| E04 | [SecurityConfig](../core-backend/src/main/java/com/attendance/config/SecurityConfig.java) còn cho role ADMIN đi cùng permission cũ; `/uploads/**` công khai | Policy route và policy đối tượng phải thống nhất. Không giữ role bypass khi cutover |
| E05 | [JwtAuthenticationFilter](../core-backend/src/main/java/com/attendance/security/JwtAuthenticationFilter.java) lấy role/permission/status từ token; [AuthenticatedUserService](../core-backend/src/main/java/com/attendance/service/AuthenticatedUserService.java) tải lại User | Tách principal khỏi quyền hiện hành; không để mỗi Module hiểu khác nhau về hiệu lực quyền |
| E06 | [UserResponseDTO.fromEntity](../core-backend/src/main/java/com/attendance/dto/UserResponseDTO.java) đưa baseSalary/insuranceSalary/phụ cấp vào DTO chung | Projection theo trường tại backend; che UI không đủ |
| E07 | [AuthContext](../frontend/src/context/AuthContext.jsx) lưu permission/token vào localStorage, `hasPermission` kiểm tập mã; [ProtectedRoute](../frontend/src/components/common/ProtectedRoute.jsx) còn điều hướng theo role | Giữ bước login tương thích, chuyển capability/route map và action cụ thể sang permission–scope |
| E08 | [ReportService](../core-backend/src/main/java/com/attendance/service/ReportService.java) tính động khi chưa LOCKED, khóa snapshot; overload tenant null dùng query rộng, có lọc bỏ ADMIN | Không cho nghiệp vụ mới dùng đường unscoped. IT là nhân sự vẫn có lương; role không xác định đối tượng được trả lương |
| E09 | [DigitalSignatureService](../core-backend/src/main/java/com/attendance/service/DigitalSignatureService.java) ký kỳ LOCKED, upsert một order/period thành SIGNED | Ký số hiện có không chứng minh tiền đã gửi/đã trả; bổ sung trạng thái lương, lệnh và nghĩa vụ riêng |
| E10 | [ShiftChangeRequest](../core-backend/src/main/java/com/attendance/model/ShiftChangeRequest.java) biểu diễn người xin đổi ca và requestedShift, chưa có peer trong model đã đọc | Dữ liệu DDL cũ có target_user, phải hòa giải schema/model trước khi bật peer swap |
| E11 | [AttendanceStateFactory](../core-backend/src/main/java/com/attendance/statemachine/AttendanceStateFactory.java) dựng lifecycle từ AttendanceStatus/check-in/out | Giữ phân biệt lifecycle và kết quả tính công; không dùng ApprovalStatus thay AttendanceStatus |
| E12 | [IdempotencyService](../core-backend/src/main/java/com/attendance/service/IdempotencyService.java) dùng ConcurrentHashMap có TTL | Có ích chống double click trong một process, không thay ledger nghĩa vụ thanh toán bền vững |
| E13 | [WebSocketConfig](../core-backend/src/main/java/com/attendance/config/WebSocketConfig.java) broker `/topic`; [LeaveController](../core-backend/src/main/java/com/attendance/controller/LeaveController.java) gửi `/topic/leaves` | Thiết kế thông báo phải lọc tenant/người nhận; chưa kiểm chứng phân quyền subscription runtime |

## 4. Schema khai báo chưa phải schema thực tế

- V1 đã có `payroll_periods`, `payroll_snapshots`, CHECK trạng thái lương `OPEN/PROCESSING/FROZEN/ARCHIVED`; V13 dùng `CREATE TABLE IF NOT EXISTS` cùng tên nhưng cột/status `DRAFT/LOCKED` khác. Không thể giả định V13 đã thay bảng V1.
- V1 khai báo đơn `PENDING_TIER_1/PENDING_TIER_2`; model [LeaveRequest](../core-backend/src/main/java/com/attendance/model/LeaveRequest.java), [AttendanceCorrection](../core-backend/src/main/java/com/attendance/model/AttendanceCorrection.java) dùng `ApprovalStatus.PENDING` dưới dạng String. Phải kiểm CHECK constraint và dữ liệu trước khi chuẩn hóa.
- [V7](../core-backend/src/main/resources/db/migration/V7__add_tenant_scope_and_demo_data.sql) thêm tenant vào dữ liệu vận hành; migration quyền nền tảng lịch sử vẫn cho users/system_roles/audit có tenant NULL. Đây là hiện trạng legacy cần đối chiếu; mô hình mục tiêu một doanh nghiệp không dùng user legacy làm ranh giới dữ liệu.
- [V11](../core-backend/src/main/resources/db/migration/V11__implement_rbac_and_fine_grained_permissions.sql) có permissions/system_roles/role_permissions/user_roles; [V12](../core-backend/src/main/resources/db/migration/V12__create_job_title_permissions_and_seed_matrix.sql) cấp quyền theo chức danh; [V19](../core-backend/src/main/resources/db/migration/V19__implement_hr_officer_and_sync_rbac_matrix_v6.sql) vẫn theo matrix V6.
- [V17](../core-backend/src/main/resources/db/migration/V17__create_digital_signature_and_disbursement_tables.sql) có unique `(tenant_id,period_id)` cho order, thông tin ký NOT NULL; chưa phù hợp nhiều lệnh/nháp trong thiết kế mới.
- [application.yml](../core-backend/src/main/resources/application.yml) mặc định `ddl-auto:update`; prod mặc định validate. DDL sinh bởi Hibernate có thể làm DB lệch lịch sử migration.

## 5. Phần chưa chốt quyền trong matrix

Repo còn nghiệp vụ tạm ứng lương, công tác, checkout thủ công, sửa role definition, chỉnh tenant; không tự gán permission gần giống để giữ chúng hoạt động. Đưa vào danh sách quyết định D01/D02 ở tài liệu 09. Thiết kế ngân hàng tự động chỉ là phần mở rộng có điều kiện; mặc định đầu tiên phục vụ lập/ký/xuất UNC theo matrix.
