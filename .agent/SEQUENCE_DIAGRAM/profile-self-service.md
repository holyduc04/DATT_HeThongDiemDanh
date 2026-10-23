# Hồ sơ cá nhân và ngân hàng tự phục vụ

```mermaid
sequenceDiagram
    actor User as Người dùng
    participant UI as EmployeeProfile
    participant API as ProfileController
    participant Auth as AuthenticatedUserService
    participant DB as UserRepository
    User->>UI: Mở Thông tin cá nhân từ sidebar
    UI->>API: GET /api/v1/profile
    API->>Auth: Lấy người đăng nhập (user:read_own)
    Auth->>DB: Tải user theo ID trong token
    DB-->>API: User hiện tại
    API-->>UI: UserResponseDTO, che số tài khoản và không trả lương
    opt Có user:update_bank_own
        User->>UI: Nhập đầy đủ tài khoản ngân hàng mới
        UI->>API: PUT /api/v1/profile/bank-account
        API->>Auth: Lấy người đăng nhập
        API->>DB: Lưu riêng trường ngân hàng của user đó
        API-->>UI: Hồ sơ mới với số tài khoản đã che
    end
```
