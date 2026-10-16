# Runtime phân quyền bằng permission grant

## Decision

- Quyền hiệu lực chỉ lấy từ `permission_grants` đang hoạt động và còn hiệu lực.
- Role chỉ là bundle cấp phát. Khi gán role, backend materialize grant qua `role_permission_scope_types` và `authority_sources`.
- Job Title là dữ liệu nhân sự, không được dùng để authorize.
- Route guard chỉ kiểm permission, không dùng `ROLE_*` làm bypass.

## Rules

- Không thêm fallback quyền từ enum role, `users.role` hoặc Job Title.
- Mỗi grant phải có scope concrete; scope không hợp lệ bị từ chối.
- `DEPT_DIRECT` chỉ khớp phòng trực tiếp; `UNIT_TREE` duyệt cây đơn vị.

## Impact

V28 đã backfill role assignment thành permission grant. Các controller legacy còn cần rà soát resource-level authorization theo action.
