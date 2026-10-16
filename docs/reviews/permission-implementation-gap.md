# Rà soát trạng thái triển khai ma trận quyền

Ngày rà soát: 2026-10-12.

## Kết luận

Nền tảng authorization runtime đã chuyển sang mô hình **permission grant kèm scope**. Role chỉ là bundle dùng khi cấp phát; Job Title không còn là nguồn quyền runtime. Đây chưa phải bằng chứng rằng mọi endpoint và mọi quy tắc cấp tài nguyên trong matrix đã được bao phủ đầy đủ.

## Bằng chứng đã triển khai

| Hạng mục matrix | Runtime hiện tại | Bằng chứng |
| --- | --- | --- |
| Permission–scope tuple | `RbacService` chỉ đọc `permission_grants` còn hiệu lực; không fallback sang enum role, `users.role` hay Job Title. | V28 materialize role assignment thành `authority_sources` và `permission_grants`. |
| Scope đơn vị | `DEPT_DIRECT` kiểm tra đúng phòng trực tiếp; `UNIT_TREE` duyệt cây phòng ban bằng `DepartmentRepository.findSubtreeIds`. | `RbacService.scopeAllows`. |
| Phạm vi dữ liệu | `DataScopeService` đánh giá từng người dùng bằng permission + `ResourceContext`, không suy luận phạm vi từ role. | `visibleUserIds(permissionCode)` và `canAccessUser`. |
| Route guard | Backend matcher/controller đã chạm chỉ kiểm permission; frontend `ProtectedRoute` chỉ dựa vào `allowedPermissions`. | `SecurityConfig`, controller workflow và `ProtectedRoute.jsx`. |
| Job Title | Quan hệ/API Job Title permission còn ở dạng legacy nhưng không được `RbacService` đọc để authorize. | `getPermissionsForUser` chỉ dùng active grant. |

## Khoảng cách còn lại

1. Rà soát toàn bộ command/query còn lại để áp permission theo action và resource cụ thể; không suy luận rằng route guard thay thế được authorization mức bản ghi.
2. Xây dựng màn hình/API cấu hình scope cho custom role trước khi cho phép thay đổi role-permission trong vận hành. V28 đã backfill role chuẩn.
3. Loại bỏ hoặc chuyển API/bảng Job Title permission sang template quản trị trong migration độc lập; hiện vẫn giữ để tương thích dữ liệu.
4. Chốt mapping permission riêng cho luồng tạm ứng lương thay vì duy trì mapping chuyển tiếp sang `payroll:adjustment_create`.

## Điều kiện để tuyên bố hoàn tất toàn bộ matrix

1. Mỗi permission có test âm: thiếu quyền, sai `SELF`, sai `DEPT_DIRECT`, sai `UNIT_TREE` và sai `TENANT`.
2. Mỗi endpoint/command có resource-level authorization đúng action trong matrix.
3. Custom role có cấu hình permission–scope được kiểm tra và provision thành grant.
4. API Job Title permission legacy được thay thế hoặc loại bỏ bằng migration tương thích.
