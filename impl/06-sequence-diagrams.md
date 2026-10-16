# 06. Sequence diagram mục tiêu

Các lifeline Module/Interface là đề xuất của tài liệu 02. Không phải xác nhận API mới tồn tại. Dùng chung permission matrix, không phát minh quyền để làm luồng chạy thông.

## 1. Đọc hồ sơ và projection theo trường

```mermaid
sequenceDiagram
  actor U as Người dùng
  participant FE as React
  participant API as HTTP Interface
  participant AUTH as Authorization
  participant HR as Personnel
  participant DB as MySQL
  U->>FE: Xem hồ sơ
  FE->>API: Query hồ sơ theo contract
  API->>AUTH: scopeForQuery(actor, user:read_core)
  AUTH->>DB: Nguồn quyền và scope hiện hành
  DB-->>AUTH: Grant hợp lệ
  AUTH-->>HR: Predicate tenant và scope
  HR->>DB: Query có scope và pagination
  DB-->>HR: Hồ sơ được phép
  HR->>AUTH: projectFields từng người
  AUTH-->>HR: Các trường được phép, bank masked nếu cần
  HR-->>API: DTO tối thiểu và allowedActions
  API-->>FE: Response
  FE-->>U: Tên và nhãn tiếng Việt, không mã kèm tên
```

SELF đọc STK bản thân không nâng quyền đọc STK người khác; HR đọc contract không tự đọc ngân hàng. Cả API export dùng cùng projection.

## 2. Cấp đặc quyền và ủy quyền

```mermaid
sequenceDiagram
  actor R as HR hoặc IT
  actor A as Người duyệt
  participant G as Grant Module
  participant P as Authorization
  participant DB as MySQL
  R->>G: Đề xuất quyền và target scope
  G->>P: privileged_propose
  G->>DB: Lưu ticket revision
  A->>G: Phê duyệt ticket
  G->>P: privileged_approve và không tự duyệt
  alt Không hợp lệ
    P-->>G: Deny
    G-->>A: Từ chối, không tạo grant
  else Đúng quyền và nội dung
    G->>DB: Commit quyết định, nguồn cấp, grants, audit
    DB-->>G: Revision quyền mới
    G-->>A: Thành công
  end
```

Ủy quyền vận hành dùng cùng cơ chế nguồn nhưng allowlist riêng của approval:delegate, có parent_source và thời hạn; revoke một nguồn không xóa quyền đến từ nguồn khác.

## 3. Chấm công với AI

```mermaid
sequenceDiagram
  actor E as Nhân viên
  participant FE as Camera React
  participant T as Attendance
  participant P as Authorization
  participant AI as Flask AI
  participant DB as MySQL
  participant F as File Module
  E->>FE: Chấm công
  FE->>T: Ảnh và vị trí theo OpenAPI
  T->>P: attendance:checkin SELF
  T->>DB: Lịch ca, enrollment, policy hợp lệ
  T->>AI: Xác minh 1:1 và liveness
  alt AI lỗi hoặc không đạt
    AI-->>T: Kết quả không đạt hoặc unavailable
    T-->>FE: Lỗi nghiệp vụ phù hợp, không tạo công thành công
  else Đạt xác minh
    AI-->>T: Match và bằng chứng kết quả
    T->>DB: Kiểm lại trạng thái ca, ghi event và bản công
    T->>F: Lưu evidence với quyền truy cập
    T-->>FE: Lifecycle và nhãn kết quả
  end
```

Snapshot upload nền lỗi không được giả thành face mismatch; trạng thái evidence pending/failed cần theo dõi. Không lưu raw image/encoding trong audit.

## 4. Duyệt đơn và đổi ca

```mermaid
sequenceDiagram
  actor A as Nhân viên A
  actor B as Nhân viên B
  actor M as Người duyệt
  participant S as Scheduling
  participant P as Authorization
  participant DB as MySQL
  A->>S: swap_propose(A, B, hai lịch)
  S->>P: SELF và hai lịch cùng tenant
  S->>DB: Lưu yêu cầu chờ B
  B->>S: swap_accept
  S->>P: B là participant được chỉ định
  S->>DB: Chờ quản lý
  M->>S: swap_approve
  S->>P: Action, scope hai bên, không tự duyệt
  S->>DB: Kiểm revision, trùng ca, công khóa
  alt Conflict hoặc không đủ scope
    S-->>M: Từ chối, giữ nguyên cả hai lịch
  else Hợp lệ
    S->>DB: Cập nhật hai lịch, decision, audit
    S-->>M: Đã duyệt
  end
```

Đơn nghỉ/OT/correction dùng command typed tương ứng; decision ghi người duyệt thật và nguồn ủy quyền nếu có. Websocket chỉ thông báo cho các recipient đủ quyền đọc hồ sơ đó.

## 5. Khóa công, kiểm tra và phê duyệt lương

```mermaid
sequenceDiagram
  actor M as Trưởng phòng
  actor H as HR
  actor K as Maker
  actor C as Checker
  actor A as Approver
  participant T as Timesheet
  participant P as Payroll
  participant DB as MySQL
  M->>T: confirm_dept đúng scope
  T->>DB: Xác nhận phòng trên revision
  H->>T: lock_company
  T->>DB: Đủ phòng bắt buộc (D10), khóa timesheet revision cấp tenant
  K->>P: calculate
  P->>T: Lấy snapshot công cùng pay period đã khóa
  P->>DB: Kiểm unique REGULAR tenant/kỳ; lưu revision + subject/participants + allocations
  C->>P: verify
  P->>DB: Guard participant REVIEW/stage CHECKER, lưu VERIFIED
  A->>P: approve
  P->>DB: Guard stage/SoD + approved_key unique; ghi decision/source_grant_id
```

Nếu HR mở lại công: Timesheet kiểm trạng thái payment trước. APPROVED chưa có obligation có thể INVALIDATED với audit và tạo revision mới; đã có obligation thì không mở lại/sửa lương gốc, chênh lệch tạo ADJUSTMENT với adjusts_line_id. Lệnh đang gửi hoặc đã xuất không được coi như chưa chi. Phòng thiếu xác nhận xử lý theo D10 còn mở; hiện chặn khóa công và REGULAR.

## 6. Lập, ký, xuất UNC và đối soát

```mermaid
sequenceDiagram
  actor K as Kế toán
  actor S as Người ký được ủy quyền
  participant D as Disbursement
  participant P as Authorization
  participant DB as MySQL
  participant Sign as Signing Adapter
  K->>D: create từ bảng lương APPROVED
  D->>P: disbursement:create và scope
  D->>DB: FK line→obligation→item cùng membership; bank_ref VERIFIED lúc tạo
  S->>D: sign_approve
  D->>P: Quyền, mandate tài khoản nguồn revision, hạn mức; signer khác creator
  D->>Sign: Ký nội dung cố định
  Sign-->>D: Chữ ký và phiên bản key
  D->>DB: Kiểm lại beneficiary revision VERIFIED; total = SUM item và mandate; ghi SIGNED
  K->>D: Xuất UNC phục vụ thanh toán
  D->>P: create hoặc sign_approve, cùng scope
  D->>DB: Kiểm SIGNED, ghi EXPORTED_PENDING_RECONCILIATION
  D-->>K: File UNC đã ký
  K->>D: Đối soát bằng chứng ngân hàng
  D->>P: payroll:reconcile_paid
  D->>DB: Ghi từng nghĩa vụ đã trả, giữ history
  D->>DB: Chỉ đóng PAID nếu mọi nghĩa vụ hoàn tất
```

Gửi API ngân hàng là nhánh tùy chọn thay export: ghi attempt trước gửi, dùng idempotency key ổn định; timeout giữ UNKNOWN. Nếu phát hiện tài khoản nhận sai **trước khi cấp UNC hoặc dispatch**, command khóa order/item/export/attempt và ghi proof chưa gửi, chuyển CANCELLED_BEFORE_SEND để nhả hold; order SIGNED phải vô hiệu hiệu lực nghiệp vụ và tạo order mới. Replacement cùng obligation/cùng người, revision tài khoản VERIFIED khi tạo/ký, duyệt độc lập. Đã cấp UNC hoặc kết quả mơ hồ phải đối soát, không đi nhánh này. Khi hoàn tiền có evidence, replacement cũng chỉ đổi tài khoản của cùng người. Chỉ đổi amount mới tạo ADJUSTMENT.

## 7. Bootstrap nền tảng

Phương án tạo doanh nghiệp và bàn giao quản trị ban đầu là lịch sử của thiết kế đa tenant, không còn thuộc mô hình vận hành một doanh nghiệp. **Không tự phát sinh Executive có quyền tài chính**. Cách xác minh/bổ nhiệm Executive đầu tiên phải chốt D01; giữ onboarding trạng thái chờ hoàn tất thay vì tạm cấp IT quyền phê duyệt chính mình.

Cấp/thu hồi quyền vận hành hạ tầng lịch sử là quy trình ngoài approval nghiệp vụ: ticket, hai account độc lập và audit. Không tạo đơn vị giả hoặc participant membership cho tài khoản vận hành.
