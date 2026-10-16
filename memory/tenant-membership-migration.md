# Chuyển đổi danh tính sang Account và Tenant Membership (đã thay thế)

> Quyết định này đã bị thay thế bởi [mô hình một doanh nghiệp vận hành, nhiều đơn vị](single-organization-unit-scope.md) và [ADR-005](../docs/adr/ADR-005-single-organization-unit-scope.md). V26 vẫn là lịch sử migration đã áp; không dùng tài liệu này làm định hướng triển khai mới.

## Context

Schema legacy dùng `users` đồng thời cho đăng nhập và tư cách nhân sự trong tenant. Điều này không biểu diễn được một account có nhiều tư cách tenant và không ép được ranh giới tenant bằng các khóa ngoại tổ hợp.

## Decision

Phase P1 dùng migration mở rộng V26:

- `accounts` là danh tính đăng nhập toàn cục, email được chuẩn hóa khi backfill.
- `tenant_memberships` là danh tính tác nghiệp trong một tenant và mang `current_department_id` cùng tenant.
- `legacy_identity_mappings` lưu provenance từ `users` legacy đến account/membership trong thời gian chuyển đổi.
- `users` vẫn là writer/runtime legacy cho tới phase cutover code. Không xóa, đổi khóa chính hoặc dual-write không đối soát trong V26.

## Rules

- Mọi bảng nghiệp vụ mới hoặc được chuyển đổi phải tham chiếu `(tenant_id, membership_id)`; không dùng `account_id` để đại diện nhân sự trong tenant.
- Account vận hành lịch sử không có membership. Không tự tạo membership cho tài khoản vận hành.
- Chuyển tenant kết thúc membership cũ và tạo membership mới; không cập nhật tenant của membership hiện hữu.
- Backfill chỉ chạy sau kiểm kê email trùng, tenant/department/branch lệch. Bản ghi không đủ bằng chứng phải được cách ly, không gán tenant suy đoán.

## Impact

V26 tạo nền dữ liệu mà không đổi API hoặc luồng đăng nhập ngay lập tức. Phase kế tiếp phải chuyển identity context/JWT, entity/repository và writer theo từng aggregate; chỉ khi đối soát hoàn tất mới dừng đường ghi legacy `users`.
