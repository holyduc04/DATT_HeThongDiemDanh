# Phân ca và định biên theo phòng ban

```mermaid
sequenceDiagram
    actor Manager as Nhân sự hoặc quản lý
    participant UI as ManageSchedules
    participant API as ScheduleController
    participant Scope as DataScopeService
    participant Service as DepartmentScheduleService
    participant DB as MySQL
    Manager->>UI: Chọn phòng ban, nhân viên, ca, ngày
    UI->>API: POST /api/v1/schedules
    API->>Scope: Kiểm schedule:assign trên nhân viên
    Scope-->>API: Phạm vi hợp lệ
    API->>Service: assign(user, shift, date)
    Service->>DB: Khóa hàng phòng ban
    Service->>DB: Đếm lịch theo department_id snapshot × ca × ngày
    DB-->>Service: Số nhân viên đã xếp
    Service->>DB: Ghi lịch và phòng ban tại lúc phân công
    DB-->>Service: Lịch đã commit
    Service-->>API: Lịch phân công
    API-->>UI: Kết quả
```

Đơn đổi ca chờ duyệt không giữ suất. Khi duyệt, cùng dịch vụ khóa phòng ban, thay cả hai ca, rồi đếm số lịch thực tế sau khi ghi trong cùng giao dịch; vượt định biên sẽ rollback. Một nhân viên có thể có nhiều ca khác nhau trong một ngày; thao tác thay đổi hoặc xóa phải chỉ rõ ca gốc.
