# Một doanh nghiệp vận hành, phân quyền theo đơn vị

## Context

Yêu cầu sản phẩm đã chốt là một doanh nghiệp duy nhất, có nhiều chi nhánh/phòng ban/đơn vị; không phải SaaS đa tenant.

## Decision

- `tenants` là bản ghi doanh nghiệp vận hành duy nhất trong giai đoạn tương thích schema.
- `tenant_id` chỉ còn là khóa kỹ thuật nội bộ để không phá vỡ dữ liệu, FK và repository hiện hữu; không được đưa vào UI, JWT selector hay API input.
- Quyền truy cập dựa trên `SELF`, phòng trực tiếp và cây đơn vị được giao. Trưởng phòng không thấy phòng con mặc định.
- Bộ vai trò nghiệp vụ mục tiêu gồm sáu vai trò doanh nghiệp trong ma trận quyền; không duy trì vai trò quản trị nền tảng như một phần mô hình sản phẩm.
- V26 (`accounts`, `tenant_memberships`, `legacy_identity_mappings`) là migration mở rộng đã áp, không phải mô hình đích. Không chuyển thêm writer sang membership.

## Rules

- Không tạo tenant mới, không thêm luồng onboarding tenant và không viết feature nhiều doanh nghiệp.
- Tất cả tính năng mới phải lấy ranh giới dữ liệu từ người dùng và đơn vị tổ chức; không tin `departmentId` hay scope do client gửi để mở rộng quyền.
- Mọi xóa bỏ vật lý bảng/cột đa tenant phải là migration riêng có inventory dependency, backup và rehearsal.

## Impact

Migration V27 khóa DB ở tối đa một doanh nghiệp. Các phase tiếp theo ưu tiên đơn giản hóa identity/runtime quanh `users` và cơ cấu đơn vị, thay vì P2–P7 của kế hoạch membership.
