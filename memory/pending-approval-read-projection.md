# Projection cho danh sách phê duyệt chờ xử lý

## Context

GET pending đổi ca và giải trình từng bind `String PENDING` vào field JPA `ApprovalStatus`, làm Hibernate báo lỗi trước khi đọc dữ liệu. Correction pending còn trả trực tiếp entity có đường vòng `User.departmentEntity` → `Department.manager` → `User`, bao gồm cả đường `Attendance.user`.

## Decision

- Repository/query dùng enum typed và truyền `ApprovalStatus.PENDING` trực tiếp.
- GET `/api/v1/corrections/pending` trả `AttendanceCorrectionResponseDTO`. Giữ các field cấp cao của đơn và cấu trúc `user.id/fullName` để frontend xác định người nộp và ngăn thao tác tự phê duyệt.
- User/approver summary chỉ có ID và họ tên. Attendance summary chỉ có ID, ngày và giờ vào/ra; không mang User, phòng ban, ảnh, ngân hàng hoặc graph ORM.
- Chuyển entity sang DTO trong read-only transaction. Không thay entity hoặc thêm `JsonIgnore` toàn cục, vì cách đó tác động các API khác.
- Giữ `correction:approve` và tập `visibleUserIds` hiện tại. Đổi ca vẫn lọc từng người theo `shift:swap_approve`; không có grant không có nghĩa được trả dữ liệu toàn công ty.

## Impact / Verification

Schema correction pending được sinh lại từ backend, không sửa OpenAPI thủ công; submit và my-requests giữ contract cũ trong task này. Các API trả raw entity khác cần được đánh giá riêng, không coi sửa một endpoint là đã loại graph toàn hệ thống.

Test phải có query Hibernate thực, dữ liệu PENDING/APPROVED và ngoài scope, tập scope rỗng, graph phòng ban/người quản lý vòng, và quan hệ null. Assertion JSON xác minh cả danh tính applicant và absence của field nhạy cảm. Không dùng một repository mock để kết luận enum query đã đúng.

Khi fixture runtime không có pending trong phạm vi quản lý, response rỗng chỉ chứng minh nhánh empty/negative, không chứng minh positive scope. Tách bằng chứng integration có dữ liệu trong scope khỏi runtime empty/negative trong báo cáo; không ghi chúng thành cùng một mức kiểm chứng.
