# ADR-005: Một doanh nghiệp vận hành, phân quyền theo đơn vị

## Context

Hệ thống được triển khai cho một doanh nghiệp. Nhu cầu thực tế là tách dữ liệu theo nhân viên, phòng trực tiếp và cây đơn vị quản lý; không có nhu cầu vận hành nhiều doanh nghiệp, chọn doanh nghiệp khi đăng nhập hoặc tạo tenant mới. Bản thiết kế đa tenant làm tăng số bảng trung gian, context đăng nhập và khóa ngoại mà không tạo giá trị nghiệp vụ hiện tại.

## Options

1. Giữ kiến trúc đa tenant và chỉ cấu hình một tenant.
2. Xóa ngay mọi cột và bảng có `tenant`.
3. Khóa hệ thống ở một doanh nghiệp, giữ khóa kỹ thuật hiện hữu để tương thích dữ liệu và chuyển phân quyền sang phạm vi đơn vị.

## Decision

Chọn phương án 3.

- `tenants` được giữ như bản ghi doanh nghiệp vận hành duy nhất vì schema hiện hành đang tham chiếu nó. Migration V27 ngăn tạo bản ghi thứ hai.
- `tenant_id` còn tồn tại trong schema legacy là khóa kỹ thuật nội bộ, không phải tenant do người dùng chọn và không phải đầu vào API/UI.
- Không phát triển tiếp P2–P7 theo `accounts` + `tenant_memberships`. V26 chỉ là expand migration và provenance đã áp; không phải writer hay nguồn phân quyền mới.
- Scope dữ liệu dùng quan hệ người dùng – phòng ban – chi nhánh/cây đơn vị. Trưởng phòng chỉ phạm vi phòng trực tiếp; lãnh đạo có phạm vi cây đơn vị khi được gán permission/scope tương ứng.
- Không xóa V26 hoặc dữ liệu đã áp trong ADR này. Việc purge vật lý là migration phá hủy độc lập, chỉ thực hiện sau khi kiểm kê mọi dependency.

## Consequences

- Đăng nhập không mang tenant selector; mọi request thuộc doanh nghiệp vận hành duy nhất.
- Cần đổi tên hiển thị và tài liệu từ “tenant” sang “doanh nghiệp vận hành” hoặc “đơn vị” theo đúng ngữ cảnh.
- Các query hiện có vẫn giữ điều kiện `tenant_id` trong giai đoạn tương thích, đồng thời tiếp tục bắt buộc kiểm tra scope đơn vị để chống lộ dữ liệu ngang cấp.
- Không được thêm endpoint, màn hình, luồng onboarding hoặc schema mới phục vụ nhiều tenant.

## Revisit

Chỉ xem xét lại ADR này nếu có yêu cầu sản phẩm đã được phê duyệt về nhiều pháp nhân độc lập, dữ liệu cách ly và chọn doanh nghiệp khi đăng nhập.
