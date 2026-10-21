# ADR-005: Một doanh nghiệp vận hành, phân quyền theo đơn vị

## Context

Hệ thống được triển khai cho một doanh nghiệp. Nhu cầu thực tế là tách dữ liệu theo nhân viên, phòng trực tiếp và cây đơn vị quản lý; không có nhu cầu vận hành nhiều doanh nghiệp, chọn doanh nghiệp khi đăng nhập hoặc tạo tenant mới. Bản thiết kế đa tenant làm tăng số bảng trung gian, context đăng nhập và khóa ngoại mà không tạo giá trị nghiệp vụ hiện tại.

## Options

1. Giữ kiến trúc đa tenant và chỉ cấu hình một tenant.
2. Xóa ngay mọi cột và bảng có `tenant`.
3. Khóa hệ thống ở một doanh nghiệp, giữ khóa kỹ thuật hiện hữu để tương thích dữ liệu và chuyển phân quyền sang phạm vi đơn vị.

## Decision

Chọn phương án 3.

- V27 từng giữ một bản ghi `tenants` để tương thích. V31 là migration độc lập xóa bảng này cùng các cột `tenant_id` sau khi kiểm kê phụ thuộc và rehearsal.
- Không nhận hoặc công bố mã tenant qua API/UI/JWT.
- Không phát triển tiếp P2–P7 theo `accounts` + `tenant_memberships`. V26 chỉ là expand migration và provenance đã áp; không phải writer hay nguồn phân quyền mới.
- Gỡ vai trò Super Admin và API/UI quản lý tenant khỏi sản phẩm; chức năng giám sát hệ thống thuộc Admin doanh nghiệp với quyền `system:config`. Tài khoản nền tảng lịch sử được vô hiệu hóa; bản ghi user được giữ, còn bảng tenant do V31 xóa.
- Scope dữ liệu dùng quan hệ người dùng – phòng ban – chi nhánh/cây đơn vị. Trưởng phòng chỉ phạm vi phòng trực tiếp; lãnh đạo có phạm vi cây đơn vị khi được gán permission/scope tương ứng.
- Giữ các file migration lịch sử V1–V30; V31 xóa vật lý bảng/cột multi tenant trên database được áp migration. Database hiện hữu chỉ chuyển trạng thái sau khi Flyway áp V31.

## Consequences

- Đăng nhập không mang tenant selector; mọi request thuộc doanh nghiệp vận hành duy nhất.
- Cần đổi tên hiển thị và tài liệu từ “tenant” sang “doanh nghiệp vận hành” hoặc “đơn vị” theo đúng ngữ cảnh.
- Query hiện hành không dùng cột `tenant_id`; vẫn bắt buộc kiểm tra scope đơn vị để chống lộ dữ liệu ngang cấp.
- Không được thêm endpoint, màn hình, luồng onboarding hoặc schema mới phục vụ nhiều tenant.

## Revisit

Chỉ xem xét lại ADR này nếu có yêu cầu sản phẩm đã được phê duyệt về nhiều pháp nhân độc lập, dữ liệu cách ly và chọn doanh nghiệp khi đăng nhập.
