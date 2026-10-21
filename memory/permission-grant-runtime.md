# Runtime phân quyền bằng permission grant

## Decision

- Quyền hiệu lực chỉ lấy từ `permission_grants` đang hoạt động và còn hiệu lực.
- Role chỉ là bundle cấp phát. Khi gán role, backend materialize grant qua `role_permission_scope_types` và `authority_sources`.
- Job Title là dữ liệu nhân sự, không được dùng để authorize.
- Route guard chỉ kiểm permission, không dùng `ROLE_*` làm bypass.
- `ROLE_ADMIN` được cấp `user:create` trong phạm vi `SCOPE_TENANT` để quản trị viên có thể tạo tài khoản nhân sự. Đây là quyền cụ thể, không mở rộng Admin thành toàn quyền nhân sự hoặc bảng lương.
- Tạo user chỉ khởi tạo `ROLE_EMPLOYEE` và materialize permission grant của role này. `users.role` hoặc `job_titles.default_role` không được tự nâng quyền cho tài khoản mới; cấp role cao hơn qua luồng phân quyền riêng.

## Rules

- Không thêm fallback quyền từ enum role, `users.role` hoặc Job Title.
- Mỗi grant phải có scope concrete; scope không hợp lệ bị từ chối.
- `DEPT_DIRECT` chỉ khớp phòng trực tiếp; `UNIT_TREE` duyệt cây đơn vị.

## Impact

V28 đã backfill role assignment thành permission grant. Các controller legacy còn cần rà soát resource-level authorization theo action.
