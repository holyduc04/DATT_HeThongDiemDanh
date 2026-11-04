# Quy ước enum backend

## Bối cảnh

Enum backend từng nằm rải rác ở `model`, `exception`, `statemachine` và dưới dạng enum lồng trong service. Điều này làm khó việc tìm kiếm, tái sử dụng và kiểm soát so sánh trạng thái.

## Quyết định

- Mọi enum công khai dùng xuyên module phải đặt tại `core-backend/src/main/java/com/attendance/enums` với package `com.attendance.enums`.
- Enum trạng thái có giá trị persistence dùng `PersistedStatus`; service phải dùng enum để so sánh hoặc ghi trạng thái, không dùng literal trạng thái.
- Entity lưu trạng thái phải khai báo field bằng đúng enum và gắn `@Enumerated(EnumType.STRING)`. Giá trị trong MySQL vẫn là tên enum, nên không cần đổi dữ liệu khi chuyển kiểu Java.
- Enum chỉ phục vụ một implementation nội bộ có thể giữ cục bộ khi có lý do rõ ràng; hiện không còn enum lồng trong service.
- DTO/API giữ mã enum dạng chuỗi tại boundary; conversion chỉ diễn ra khi đi vào/ra entity, không lan vào domain service.

## Kiểm chứng

- `mvn -q -DskipTests compile` phải pass.
- Dò nguồn không được có khai báo `enum` bên ngoài `com.attendance.enums`, trừ ngoại lệ đã ghi nhận.
- Dò entity không được còn `String status`, `String state` hoặc `String employmentStatus`.
- Repository derived query theo field enum cũng phải nhận đúng enum, và caller truyền enum trực tiếp. Không dùng `.value()` để bind JPQL/derived query trên field enum; `.value()` chỉ dùng ở boundary chuỗi như response/audit/native SQL có contract phù hợp.
- Kiểm tra namespace/compile không bắt được derived query nhận nhầm `String`: cần test Hibernate thực với dữ liệu PENDING/APPROVED và điều kiện scope, gồm tập user ID rỗng (IL-001/IL-018).
