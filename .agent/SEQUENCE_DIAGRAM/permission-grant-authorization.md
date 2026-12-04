# Cấp và kiểm tra quyền theo permission grant

## Chuỗi lương theo role và domain

```mermaid
sequenceDiagram
    actor M as Quản lý đúng phạm vi
    actor H as HR manager
    actor P as Payroll staff
    actor C as Payroll manager
    actor D as CEO
    participant API as API và DataScope
    participant DB as Database
    M->>API: Xác nhận công phòng được giao
    API->>DB: Kiểm scope và lưu xác nhận
    H->>API: Khóa công toàn công ty
    API->>API: Scope đủ mọi phòng, hết kỳ, không đơn chờ
    API->>DB: Snapshot công đã khóa
    P->>API: Tính bảng lương
    API->>DB: CALCULATED
    C->>API: Kiểm tra độc lập
    API->>DB: VERIFIED
    H->>API: Xác nhận dữ liệu nhân sự
    API->>DB: HR_CONFIRMED và hash
    D->>API: Phê duyệt
    API->>DB: APPROVED
    P->>API: Lập lệnh chi
    API->>API: Kiểm grant, toàn revision, số tiền VND nguyên
    Note over API,DB: IL-110: fixture còn phần lẻ, chưa tạo lệnh hoặc PAID
```

## Xử lý đơn từ theo role và domain

```mermaid
sequenceDiagram
    actor E as Nhân viên
    actor H as HR hoặc Payroll
    actor D as Người duyệt đúng phạm vi
    participant UI as Workspace và roleUiMap
    participant API as Security và Controller
    participant S as DataScopeService
    participant DB as Database
    E->>UI: Gửi đơn của mình
    UI->>API: Request đúng OpenAPI
    API->>S: Kiểm grant và chủ dữ liệu
    API->>DB: Lưu đơn chờ xử lý
    H->>API: Đọc hoặc lập hồ sơ tạm ứng
    API->>S: Kiểm grant xử lý hồ sơ
    D->>API: Duyệt hoặc từ chối
    API->>S: Kiểm quyền theo action và phạm vi đích
    Note over S,DB: Nghỉ/OT/giải trình theo phòng, chi nhánh hoặc tenant của bổ nhiệm
    Note over D,S: Tạm ứng chỉ giám đốc duyệt
    API->>API: Chặn tự duyệt, kiểm trạng thái và điều kiện nghiệp vụ
    API->>DB: Cập nhật và ghi dấu vết trong giao dịch
    API-->>UI: Trạng thái kết quả
    Note over UI,S: Quyền cấu hình chính sách không mở danh sách đơn
```

Đơn sau kỳ lương cần grant timesheet:unlock của HR manager và bảng lương PAID hợp lệ; việc cấp quyền không thay thế điều kiện dữ liệu này.

```mermaid
sequenceDiagram
    actor A as Quản trị viên có quyền role:manage
    participant BE as RbacService
    participant DB as MySQL
    actor U as Người dùng
    A->>BE: Gán một role và roleLevel
    BE->>BE: Kiểm role thuộc 4 nghiệp vụ hoặc ADMIN IT
    BE->>BE: Kiểm level hợp lệ với role và domain
    BE->>DB: Thu hồi grant ROLE_APPOINTMENT cũ
    BE->>DB: Lưu user_roles và user_role_levels
    BE->>DB: Đọc mapping role-permission-scope nền
    BE->>DB: Đọc domain_permissions và job_title_permissions
    BE->>BE: RoleDomainPermissionPolicy cấp quyền lõi theo role/domain/level rồi xét title overlay được phép
    BE->>BE: Materialize quyền quản lý công theo role/domain/level với scope được giao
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

`job_titles.level` và `job_titles.default_role` không được dùng để quyết định role hoặc cấp bổ nhiệm. Khi đổi phòng ban, chi nhánh, chức danh hoặc quyền mở rộng của chức danh, backend thu hồi grant bổ nhiệm cũ và cấp lại trong giao dịch. CEO thuộc GENERAL với `ROLE_DIRECTOR` level 2; giám đốc chi nhánh BUSINESS có cùng role level 1. `ROLE_ADMIN` chỉ giữ quyền kỹ thuật của role, không nhận quyền domain nghiệp vụ.

Nhân viên HR/PAYROLL nhận quyền chuyên môn cần thiết từ `ROLE_STAFF` + domain dù cùng dùng chức danh `OFFICIAL_STAFF`; quyền không phụ thuộc các chức danh chuyên viên đã xóa.

## Đọc công và duyệt chấm công từ xa

```mermaid
sequenceDiagram
    actor E as Nhân viên
    actor M as Người duyệt
    participant API as Attendance / Report API
    participant Scope as DataScopeService
    participant DB as MySQL
    E->>API: Gửi remote theo ca đã phân
    API->>DB: Kiểm lịch, trạng thái, kỳ công và lưu PENDING_REMOTE
    API-->>E: DTO hữu hạn, không trả graph User–Department
    M->>API: Đọc bảng công hoặc queue remote
    API->>Scope: Tập user theo grant đọc / approve_remote hiệu lực
    Scope-->>API: Phòng trực tiếp / chi nhánh được giao / tenant
    API->>DB: Lấy bản công trong scope, filter chỉ thu hẹp
    API-->>M: Danh sách hữu hạn
    M->>API: Duyệt hoặc từ chối remote
    API->>Scope: Kiểm quyền, scope người gửi và cấm tự duyệt
    alt Thiếu quyền, ngoài scope hoặc tự duyệt
        API-->>M: 403
    else Hợp lệ và đang chờ xử lý
        API->>DB: Ghi trạng thái và audit trong giao dịch
        API-->>M: DTO bản công đã cập nhật
    end
```

Trưởng phòng HR đọc tenant nhưng duyệt remote chỉ phòng trực tiếp; các trưởng phòng khác đọc/duyệt phòng trực tiếp. Giám đốc BUSINESS cấp 1 đọc/duyệt chi nhánh được giao; GENERAL cấp 2 đọc/duyệt tenant. Không thay catalog domain/permission và không cấp thêm quyền quản lý cho Admin IT, nhân viên hoặc thực tập sinh.

## Đọc danh sách nhân sự và thành viên phòng ban

```mermaid
sequenceDiagram
    actor U as Người dùng
    participant UI as WorkspaceLayout
    participant API as AdminController hoặc DepartmentController
    participant Scope as DataScopeService
    participant DB as MySQL
    U->>UI: Mở hồ sơ nhân sự hoặc thành viên phòng ban
    UI->>UI: Kiểm role baseline và grant hiệu lực
    UI->>API: GET danh sách theo OpenAPI
    API->>Scope: Kiểm permission và scope của grant
    alt Không có grant hoặc ngoài phạm vi
        API-->>UI: 403
    else Có user:onboard hoặc user:read_core
        API->>DB: Chỉ lấy người trong scope
        API-->>UI: DTO công việc cơ bản, không có PII
    else Có user:read
        API->>DB: Chỉ lấy người trong scope
        API-->>UI: Projection theo quyền dữ liệu hiệu lực
    end
```

`GET /api/v1/departments/{id}/members` còn kiểm grant tổ chức/nhân sự có scope tới phòng đích và luôn dùng DTO thành viên tối thiểu. Sau khi tạo hồ sơ bằng `user:onboard`, frontend chuyển về `/hr/users`; grant này cho phép đọc danh sách cơ bản nhưng không nâng thành `user:read`.
## Lịch và đổi ca sau chuẩn hóa role/domain (27/11/2026)

```mermaid
sequenceDiagram
    actor NV as Nhân viên
    participant API as API đổi ca
    participant Gate as Khóa tháng DB
    participant DB as Database
    actor Peer as Đồng nghiệp
    actor QL as Quản lý đúng scope
    participant Schedule as DepartmentScheduleService
    NV->>API: Gửi ngày, ca gốc, ca đích, đồng nghiệp
    API->>API: Kiểm grant gửi đơn trước cache
    API->>Gate: Giữ khóa tháng tới commit
    API->>DB: Kiểm lịch gốc và PENDING của cả hai phía
    alt Lịch đang có đơn chờ
        API-->>NV: 400, không tạo đơn
    else Hợp lệ
        API->>DB: Lưu PENDING
        Peer->>API: Xác nhận lời mời đúng người
        API->>Gate: Giữ khóa tháng, đọc lại trạng thái
        API->>DB: peerAccepted
        QL->>API: Duyệt với grant role/domain/level
        API->>API: Scope cả hai người, cấm người tham gia tự duyệt
        API->>Gate: Giữ khóa tháng, đọc lại trạng thái
        API->>Schedule: Đổi ca trong giao dịch hiện tại
        Schedule->>DB: Kiểm schedule:assign, khóa phòng, đổi hai lịch, kiểm định biên
        API->>DB: APPROVED và quyết định duyệt cùng giao dịch
        Note over API,DB: Lỗi ca gốc/định biên thì rollback trạng thái và lịch
        API-->>QL: Thành công
    end
```
## Hậu kiểm hồ sơ và báo cáo (03/12/2026)

```mermaid
sequenceDiagram
    actor HR as HR manager
    participant API as API hồ sơ
    participant Scope as Permission grant + scope
    participant DB as Database
    HR->>API: Cập nhật hoặc ngừng hoạt động hồ sơ
    API->>Scope: user:update / user:delete trên nhân viên đích
    Scope-->>API: Cho phép hoặc từ chối
    alt Được phép
      API->>DB: Cập nhật hồ sơ hoặc INACTIVE
      API->>DB: Ghi audit, giữ lịch sử công/đơn/lương
    else Ngoài phạm vi
      API-->>HR: 403
    end
```

