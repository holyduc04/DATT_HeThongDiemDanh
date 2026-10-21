# Một doanh nghiệp vận hành, phân quyền theo đơn vị

## Context

Yêu cầu sản phẩm đã chốt là một doanh nghiệp duy nhất, có nhiều chi nhánh/phòng ban/đơn vị; không phải SaaS đa tenant.

## Decision

- V27 giới hạn một bản ghi doanh nghiệp trong giai đoạn tương thích; V31 xóa bảng `tenants` và các cột `tenant_id` khi được áp dụng.
- API, UI và JWT không nhận hoặc công bố mã tenant.
- Quyền truy cập dựa trên `SELF`, phòng trực tiếp và cây đơn vị được giao. Trưởng phòng không thấy phòng con mặc định.
- Bộ vai trò nghiệp vụ mục tiêu gồm sáu vai trò doanh nghiệp trong ma trận quyền; không duy trì vai trò quản trị nền tảng như một phần mô hình sản phẩm.
- Cổng Super Admin, API tạo/quản lý doanh nghiệp và vai trò nền tảng đã ngừng phục vụ. Admin của doanh nghiệp dùng `system:config` để xem giám sát hệ thống. Tài khoản nền tảng cũ bị vô hiệu hóa; token mang `ROLE_SUPER_ADMIN` bị từ chối.
- V26 (`accounts`, `tenant_memberships`, `legacy_identity_mappings`) là migration mở rộng lịch sử; V31 xóa ba bảng này. Không chuyển writer sang membership.

## Rules

- Không tạo tenant mới, không thêm luồng onboarding tenant và không viết feature nhiều doanh nghiệp.
- Tất cả tính năng mới phải lấy ranh giới dữ liệu từ người dùng và đơn vị tổ chức; không tin `departmentId` hay scope do client gửi để mở rộng quyền.
- Mọi xóa bỏ vật lý bảng/cột đa tenant phải là migration riêng có inventory dependency, backup và rehearsal.
- Giữ nguyên các migration lịch sử V1–V30; dùng V31 để chuyển schema hiện hành sang một doanh nghiệp. Không dựng lại UI hay API tạo tenant.

## Impact

V27 khóa DB ở tối đa một doanh nghiệp. V31 xóa schema multi tenant trong bản triển khai mới; database hiện hữu chỉ đạt trạng thái này sau khi Flyway áp V31. Runtime còn tên nội bộ `SCOPE_TENANT` để biểu diễn quyền toàn doanh nghiệp, không phải quyền chọn nhiều doanh nghiệp.
