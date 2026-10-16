# Migration account và tenant membership

```mermaid
sequenceDiagram
    participant B as Backup
    participant R as Rehearsal schema
    participant F as Flyway
    participant U as users legacy
    participant A as accounts
    participant M as tenant_memberships

    B->>R: Sao chép schema V19 và dữ liệu
    R->>R: Chạy V20–V26, kiểm tra lỗi
    F->>U: Đọc email/tenant/phòng ban legacy
    F->>A: Tạo account theo email chuẩn hóa
    alt User thuộc tenant
        F->>M: Tạo membership cùng tenant/phòng ban
    else Account platform
        F->>F: Chỉ ghi mapping platform, không tạo membership
    end
    F->>F: Lưu legacy_identity_mappings
    Note over U,M: users vẫn là writer runtime cho tới cutover từng module
```

## Bất biến

- Membership phải cùng tenant với department qua FK tổ hợp.
- Một account có tối đa một membership trong một tenant.
- Account platform không bị ép vào tenant membership.
- Mapping legacy chỉ là provenance chuyển đổi, không là nguồn quyền mới.
