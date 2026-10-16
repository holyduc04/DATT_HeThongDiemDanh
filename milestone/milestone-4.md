# Milestone 4 — Migration P0/P1: Identity tenant-aware (đã thay thế)

> Mô hình đích của milestone này đã được thay thế bởi ADR-005: một doanh nghiệp vận hành, nhiều đơn vị. V20–V27 đã áp; không chuyển writer sang membership.

## 1. Kiến trúc triển khai

Migration dùng chiến lược expand-and-migrate. `accounts` giữ danh tính đăng nhập toàn cục; `tenant_memberships` giữ tư cách tác nghiệp theo tenant; `legacy_identity_mappings` tạo đường truy vết từ `users` legacy. Database chưa cắt sang writer mới trong milestone này.

## 2. Thành phần

- Flyway V20–V25: đồng bộ schema đang có với source backend.
- Flyway V26: `accounts`, `tenant_memberships`, mapping legacy và FK tổ hợp tenant–branch/department.
- MySQL spike: chứng minh generated key, composite FK, CHECK và UNIQUE cho các invariant lõi.
- Backend Docker: chạy Flyway, ghi history và giữ runtime legacy tương thích.

## 3. Trách nhiệm

- Flyway áp migration đúng thứ tự và lưu history bất biến.
- Account tách xác thực khỏi tư cách nhân sự.
- Membership là ranh giới tenant cho phase nghiệp vụ sau.
- Mapping legacy cung cấp provenance, không tự suy diễn hay xóa dữ liệu cũ.

## 4. Lý do thiết kế

Tách account/membership giải quyết việc một danh tính có thể thuộc nhiều tenant và cho phép FK tenant-aware. Giữ `users` trong phase chuyển tiếp tránh gãy API/runtime hiện hữu; cắt writer chỉ sau khi từng module được chuyển đổi và đối soát.

## 5. Sơ đồ tuần tự

```mermaid
sequenceDiagram
    participant F as Flyway
    participant DB as MySQL
    participant U as users legacy
    participant A as accounts
    participant M as tenant_memberships
    F->>DB: Apply V26
    DB->>U: Read normalized legacy identity
    DB->>A: Create global account
    DB->>M: Create tenant membership when tenant exists
    DB->>DB: Record legacy_identity_mapping
    DB-->>F: Commit or reject atomically
```

## Verification

- MySQL 8.0.46 spike: 23/23 invariant cases passed.
- V20–V25 rehearsal from V19 passed after V21 compatibility repair.
- V26 rehearsal and production: 1,227 accounts, 1,226 memberships, 1 platform mapping, 0 unmapped users.

## Pending

- Chuyển identity context, entity/repository và writer từ `users` sang membership theo từng module.
- P2 employment profile/spell/assignment và P3–P6 workflow migrations chưa thực hiện.
