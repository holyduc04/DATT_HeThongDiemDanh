# Sequence Diagram Base

- [Phạm vi dữ liệu một doanh nghiệp, nhiều đơn vị](single-organization-unit-scope.md) — kiến trúc hiện hành sau khi dừng mô hình đa tenant.
- [Cấp và kiểm tra quyền theo permission grant](permission-grant-authorization.md).
- [Chatbot phân tích câu hỏi đa model](chatbot-multimodel-query.md).

Hồ sơ **luồng mục tiêu, chưa triển khai**: [impl/06-sequence-diagrams.md](../../impl/06-sequence-diagrams.md) và [bộ sơ đồ PlantUML](../../impl/diagrams/README.md). Không dùng các sơ đồ đề xuất này làm bằng chứng runtime; khi triển khai module phải đối chiếu và cập nhật sơ đồ tương ứng theo quy định bên dưới.

Luồng settlement lương cấp tenant và xử lý hoàn tiền: [payroll-tenant-settlement.md](payroll-tenant-settlement.md).

Sử dụng Mermaid trong Markdown. Mỗi luồng quan trọng phải mô tả actor, frontend, backend, database và AI service nếu có.

## 1. Quy ước

- Tên participant là tên module/service, không dùng tên class quá chi tiết nếu không cần.
- Có nhánh success, validation failure, authorization failure và external failure.
- Ghi rõ boundary transaction và dữ liệu nhạy cảm.
- Diagram phải khớp implementation hiện tại; thay đổi flow phải cập nhật diagram cùng task.

## 1.1. Quy định bắt buộc khi hoàn thành module lớn

Khi hoàn thành một module lớn, **bắt buộc phải cập nhật sequence diagram tương ứng trước khi báo hoàn thành task**.

Module lớn bao gồm nhưng không giới hạn:

- Xác thực, đăng nhập, đổi mật khẩu và phân quyền.
- Đăng ký/xác minh khuôn mặt, anti-spoof/liveness và điểm danh.
- Quản lý nhân sự, chi nhánh, phòng ban, chức danh và ca làm việc.
- Nghỉ phép, đổi ca, giải trình công và quy trình phê duyệt.
- Payroll, báo cáo, metadata cấu hình và audit log.
- Bất kỳ module nào có từ hai service/component trở lên hoặc có thay đổi API/database/external service.

Checklist bắt buộc:

- [ ] Xác định module và diagram tương ứng.
- [ ] Cập nhật actor, frontend, backend, database và external service liên quan.
- [ ] Mô tả main flow và các nhánh validation/authentication/authorization/error.
- [ ] Kiểm tra diagram khớp với API contract và implementation thực tế.
- [ ] Cập nhật file tài liệu module nếu flow có quyết định kiến trúc mới.
- [ ] Ghi nhận thay đổi trong changelog của module và root changelog nếu là quy định chung.

Không được đánh dấu module là “Done/Completed” nếu sequence diagram tương ứng còn thiếu hoặc không phản ánh flow hiện tại.

## 2. Template

```mermaid
sequenceDiagram
    actor U as Người dùng
    participant FE as Frontend
    participant BE as Core Backend
    participant DB as MySQL
    participant AI as AI Face Service

    U->>FE: Thực hiện thao tác
    FE->>BE: Request theo OpenAPI
    BE->>BE: AuthN/AuthZ + validate
    BE->>DB: Đọc/ghi dữ liệu
    BE->>AI: Gửi dữ liệu tối thiểu (nếu cần)
    AI-->>BE: Kết quả + mã lỗi chuẩn
    BE-->>FE: Response
    FE-->>U: Nhãn tiếng Việt + trạng thái
```

## 3. Hồ sơ luồng

```markdown
### Tên luồng
- Actor:
- Trigger:
- Preconditions:
- Main flow:
- Alternative/error flows:
- Data classification:
- Authorization:
- Related API:
- Related code:
```
# Sequence diagrams

- [Migration account và tenant membership](account-membership-migration.md)
