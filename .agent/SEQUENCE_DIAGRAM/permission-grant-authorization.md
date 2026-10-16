# Cấp và kiểm tra quyền theo permission grant

```mermaid
sequenceDiagram
    actor A as Quản trị viên có quyền role:manage
    participant BE as RbacService
    participant DB as MySQL
    actor U as Người dùng
    A->>BE: Gán role bundle
    BE->>DB: Thu hồi grant ROLE_APPOINTMENT cũ
    BE->>DB: Đọc mapping role-permission-scope
    BE->>DB: Tạo authority source và permission grants
    U->>BE: Gọi chức năng
    BE->>DB: Đọc grant ACTIVE kèm scope
    BE->>BE: Kiểm permission và scope dữ liệu
    alt Hợp lệ
        BE-->>U: Cho phép
    else Thiếu quyền hoặc sai scope
        BE-->>U: 403
    end
```
