# 05. State machine theo Module

## Quy ước

Đây là **state machine đích đề xuất**, không phải tập enum hiện có. Mỗi transition dưới đây còn phải qua tenant, permission, scope và invariant của [03](03-authorization-design.md). Một transition không có trong bảng mặc định bị từ chối; không nhận status tùy ý từ client. Actor hệ thống chỉ thực thi side effect của quyết định hợp lệ, không tự có quyền phê duyệt.

Mã enum BE là canonical; mapping tiếng Việt qua `frontend/src/utils/displayLabels.js`. Tách trạng thái nghiệp vụ với nhãn; unknown input trả lỗi, unknown read label là `Chưa xác định` và không cho thao tác. Việc thu hồi/hủy cần quyền chưa có trong matrix được ghi D01/D03, không mở API mới bằng quyền suy đoán.

## 1. Account, việc làm và ESS

Ba trục độc lập:

| Trục | Trạng thái đích | Chủ thể / điều kiện |
| --- | --- | --- |
| Account | ACTIVE, LOCKED, LIMITED_ACCESS, DISABLED | HR/IT có user:lock trong scope; việc mở khóa không hồi sinh grant đã hết hạn/thu hồi |
| Membership | INVITED, ACTIVE, SUSPENDED, ENDED | Account và membership tách biệt; ENDED giữ lịch sử assignment read-only nhưng không cấp scope tác nghiệp |
| Employment spell | PROBATION, ACTIVE, ENDED | Payroll xét spell phủ kỳ lương; không dùng trạng thái hiện tại để bỏ khoản cuối kỳ |
| ESS | OPERATIONS, READ_ONLY, NONE (chỉ là kết quả tính) | Không có cột `ess_access_until` hoặc status ESS thứ tư; suy ra từ spell, policy version, account/membership và grant |

```mermaid
stateDiagram-v2
  [*] --> INVITED
  INVITED --> ACTIVE: onboarding + spell/assignment hợp lệ
  INVITED --> ENDED: hủy lời mời
  ACTIVE --> SUSPENDED: tạm ngưng quyền vào tenant
  SUSPENDED --> ACTIVE: khôi phục + kiểm lại spell/assignment/grant
  ACTIVE --> ENDED: kết thúc membership
  SUSPENDED --> ENDED: kết thúc membership
```

Account `LOCKED/DISABLED` chặn đăng nhập trước khi xét membership; account `ACTIVE` không tự cấp quyền tenant. Membership `SUSPENDED` không tạo thao tác mới dù spell còn hiệu lực. Spell phủ một phần kỳ vẫn đủ điều kiện xét lương sau khi membership ENDED, qua Payroll Module; ESS chỉ còn READ_ONLY trong grace nếu policy và grant cho phép. Không dùng pointer phòng lịch sử để mở scope.

Khi spell kết thúc, đóng assignment. Membership ENDED giữ current_department_id/current_assignment_id trỏ assignment cuối đã đóng để tra lịch sử; authorization không dùng con trỏ đó làm scope hiện hành. INVITED chưa có assignment tác nghiệp; SUSPENDED chặn tác nghiệp mới.

| Trạng thái/điều kiện | Module sở hữu ghi | Không được suy ra |
| --- | --- | --- |
| `accounts.account_status` | Identity | ACTIVE không đồng nghĩa có membership/ESS |
| `tenant_memberships.membership_status` | Membership/Onboarding | ENDED không xóa công/lương lịch sử; pointer phòng chỉ để tra cứu |
| `employment_spells.employment_status`, ngày hiệu lực | Personnel | Lương cuối kỳ không phụ thuộc membership hiện còn ACTIVE |
| ESS OPERATIONS/READ_ONLY/NONE | Kết quả tính từ spell + policy version + account/membership + grant | Không có cột `ess_access_until` persisted hay trạng thái thứ tư |

D13 còn mở cho quy trình invitation/tái kích hoạt và thời hạn ESS grace chi tiết; trước khi chốt không mở quyền ESS dựa riêng vào pointer lịch sử. D10 còn mở cho phòng chưa xác nhận; hiện vẫn chặn khóa kỳ/REGULAR tenant.

`must_change_password` là gate đăng nhập riêng, không status việc làm. Account platform hoặc membership không có employment profile hợp lệ thì không cấp ESS. React không chỉ dựa vào employment_status để bỏ qua account/permission.

## 2. Cấp quyền và ủy quyền

```mermaid
stateDiagram-v2
  [*] --> DRAFT
  DRAFT --> SUBMITTED: gửi đề xuất
  SUBMITTED --> APPROVED: privileged_approve
  SUBMITTED --> REJECTED: từ chối theo quyền duyệt
  APPROVED --> PROVISIONED: áp đúng nội dung đã duyệt
  PROVISIONED --> [*]
  REJECTED --> [*]
```

| Sự kiện | Guard / tác động |
| --- | --- |
| Gửi ticket đặc quyền | privileged_propose, beneficiary cùng tenant, scope hợp lệ, revision payload cố định khi gửi |
| Duyệt | privileged_approve, actor khác beneficiary; audit quyết định; không sửa scope lúc thi hành |
| Provision | Tạo sources/grants đúng nội dung APPROVED; đây là thực thi quyết định không là quyền cấp rộng mới |
| Cấp standard | assign_standard + văn bản bổ nhiệm; không tự bổ nhiệm quản lý; mở rộng TENANT/UNIT_TREE phải chuyển luồng privileged |
| Ủy quyền | approval:delegate; allowlist 5 action matrix; target scope là tập con nguồn, thời hạn không vượt nguồn |

Grant có vòng đời riêng `SCHEDULED → ACTIVE → EXPIRED/REVOKED`, `ACTIVE ↔ SUSPENDED`. ACTIVE yêu cầu đến valid_from, chưa đến valid_until, nguồn còn hiệu lực. Resume phải kiểm lại các điều kiện. REVOKED terminal; cấp lại tạo nguồn mới. Quyền ai được revoke/suspend grant thủ công cần chốt D01, không mặc định assign_standard bao hàm mọi quyền này.

## 3. Đề xuất tổ chức, ca, hồ sơ, hợp đồng và cấu hình ngân hàng

Mẫu trạng thái dùng lại về khái niệm, nhưng mỗi Module giữ typed payload và kiểm tra riêng:

`DRAFT → SUBMITTED → APPROVED → EFFECTIVE`; `SUBMITTED → REJECTED`. Tới effective_at hệ thống áp revision đã duyệt. Sửa proposal đã gửi cần bản revision mới, quyết định cũ không áp cho payload mới.

| Loại | Đề xuất | Quyết định | Hạn chế |
| --- | --- | --- | --- |
| Cơ cấu | org:structure_propose | org:structure_approve | Không sửa grant khi thay chức danh; di chuyển cây có review ảnh hưởng scope |
| Quy chế ca | shift:policy_propose | shift:policy_approve | Lịch đã chốt không tự thay khi policy mới hiệu lực |
| Hồ sơ cá nhân | user:request_info_change | user:profile_update | CCCD/email; không tài chính/quyền |
| Lương hợp đồng | contract:salary_propose | salary:change_approve | Beneficiary guard, effective date, owner resolution khi hợp lệ |
| Ngân hàng nguồn | bank:config_propose | bank:config_approve | 4 mắt; bí mật chỉ dùng reference/version |

`user:onboard` tạo hồ sơ theo phạm vi HR, không tạo ADMIN/EXECUTIVE qua form. Phê duyệt/từ chối hồ sơ dùng cùng quyền quyết định tương ứng; rule này không tự cho phép delete hồ sơ lịch sử.

## 4. Face enrollment và chấm công

### Enrollment

`NONE → PENDING_VERIFICATION → ACTIVE`; bản bị từ chối `REJECTED`. Đăng ký lại tạo revision `PENDING_VERIFICATION` trong khi mẫu ACTIVE cũ vẫn dùng; HR `face:verify_manage` kích hoạt mẫu mới và supersede mẫu cũ. Matrix mô tả rõ reregister nhưng first enrollment verification cần chốt D07; không tự bật mẫu upload từ bất kỳ user. Không thay đổi case AI đã ghi nhận trong task tài liệu này.

### Attendance lifecycle

Giữ 5 trạng thái [enum hiện tại](../core-backend/src/main/java/com/attendance/enums/AttendanceLifecycleState.java), tách khỏi ApprovalStatus và AttendanceStatus:

```mermaid
stateDiagram-v2
  [*] --> AWAITING_CHECK_IN
  AWAITING_CHECK_IN --> IN_SHIFT: checkin hợp lệ
  IN_SHIFT --> SHIFT_COMPLETED: checkout hợp lệ
  AWAITING_CHECK_IN --> REMOTE_PENDING: gửi yêu cầu từ xa
  REMOTE_PENDING --> REMOTE_IN_SHIFT: approve_remote
  REMOTE_PENDING --> AWAITING_CHECK_IN: reject_remote
  REMOTE_IN_SHIFT --> SHIFT_COMPLETED: checkout hợp lệ
```

- Check-in/out cần attendance:checkin SELF, lịch/ca hợp lệ, account/employment hợp lệ, AI/GPS theo policy; không tin userId từ camera.
- REMOTE_PENDING không cho ghi nhận công như đã duyệt; từ chối lưu decision/evidence riêng dù lifecycle quay về chờ.
- SHIFT_COMPLETED là kết thúc **ca/schedule**, không là kết thúc vĩnh viễn ngày nếu user có ca khác.
- `ON_TIME/LATE/EARLY_LEAVE/...` là kết quả tính công; `AI_DOWN`, timeout, ảnh sai là lỗi xác minh, không gán ABSENT/REJECTED vào bản công chỉ vì gọi AI lỗi.
- Manual checkout cũ thiếu permission tương ứng matrix: D02; chưa thiết kế đường bypass.

## 5. Đơn nghỉ phép, OT và giải trình

| Từ | Event / permission | Sang | Guard / side effect |
| --- | --- | --- | --- |
| Chưa lưu | submit / leave:submit_own | PENDING | owner SELF; validate loại, thời gian, evidence, hạn mức theo policy phiên bản |
| PENDING | withdraw / leave:cancel_own | CANCELLED | Chính người nộp, chưa có quyết định duyệt; không dùng cho hủy đơn đã duyệt |
| PENDING | approve / leave:approve hoặc leave:approve_ot hoặc correction:approve | APPROVED | Đúng loại action/scope; actor khác applicant; đủ các bước policy yêu cầu |
| PENDING | reject / cùng quyền quyết định | REJECTED | Lý do bắt buộc; không tự duyệt/từ chối đơn mình |

Leave/correction đã APPROVED chỉ tạo tác động lên công còn mở. Nếu công đã LOCKED: trả conflict và yêu cầu luồng timesheet:unlock hợp lệ hoặc adjustment, không sửa lén bản chốt. Phê duyệt nhiều cấp nếu leave policy đang dùng cần `approval_decisions` theo stage; không hardcode ngưỡng ngày từ SQL seed cũ thành chính sách mới. Hủy đã APPROVED chưa được matrix cho: D03.

## 6. Đổi ca hai người

```mermaid
stateDiagram-v2
  [*] --> PENDING_PEER_ACCEPT: swap_propose
  PENDING_PEER_ACCEPT --> PENDING_MANAGER_APPROVE: B chấp thuận
  PENDING_PEER_ACCEPT --> PEER_REJECTED: B từ chối
  PENDING_MANAGER_APPROVE --> APPROVED: đủ quyết định quản lý
  PENDING_MANAGER_APPROVE --> REJECTED: quản lý từ chối
```

- A có swap_propose SELF; B được chỉ định có swap_accept SELF; A không chấp thuận thay B.
- Manager có swap_approve bao phủ các participant liên quan. Nếu khác phòng, đề xuất hai quyết định quản lý tương ứng hoặc HR có scope bao phủ cả hai; chi tiết chọn tuyến phải chốt D03, không một trưởng phòng duyệt thay phòng khác.
- Approve cuối kiểm lại revision hai lịch, nghỉ phép, slot/quota/overlap, thời gian nghỉ theo shift policy; đổi cả hai hoặc không đổi ai. Lỗi conflict giữ trạng thái chờ, không đánh dấu APPROVED.
- Rút/hủy/hết hạn đơn swap chưa được matrix mô tả rõ, giữ chờ D03; không tái dùng leave:cancel_own ngầm.

## 7. Bảng công

Department confirmation: `PENDING → CONFIRMED` bằng timesheet:confirm_dept; `CONFIRMED → RETURNED` bằng timesheet:reject_dept; sửa và xác nhận lại `RETURNED → CONFIRMED`.

```mermaid
stateDiagram-v2
  [*] --> OPEN
  OPEN --> LOCKED: lock_company và đủ phòng xác nhận
  LOCKED --> REOPENED: unlock được phép
  REOPENED --> OPEN: revision công mới
  LOCKED --> ARCHIVED: toàn bộ nghĩa vụ lương đã hoàn tất
```

Kỳ công là cấp tenant; phòng chỉ xác nhận phần assignment segment của mình. List phòng bắt buộc của revision phải đầy đủ; không để số 0 phòng khiến khóa nhầm kỳ chưa thiết lập. D10 chưa chốt cách xử lý phòng thiếu xác nhận; mặc định an toàn hiện tại là chặn khóa kỳ và phát hành REGULAR toàn tenant. Không triển khai nhánh chuyển phần thiếu sang ADJUSTMENT khi chưa có policy được duyệt. Khi mở lại, ghi lý do, reset confirmation cần thiết, invalidate payroll revision phụ thuộc nếu chưa APPROVED/obligation. Kỳ ARCHIVED không mở để sửa lùi; dùng kỳ điều chỉnh. Matrix chỉ cho unlock TENANT, HR chi nhánh không tự unlock tenant.

## 8. Payroll run

```mermaid
stateDiagram-v2
  [*] --> DRAFT
  DRAFT --> CALCULATED: calculate
  CALCULATED --> CALCULATED: tính lại và tăng revision
  CALCULATED --> VERIFIED: verify
  CALCULATED --> DRAFT: Checker reject
  VERIFIED --> APPROVED: approve
  VERIFIED --> DRAFT: Approver reject
  CALCULATED --> INVALIDATED: công mở lại
  VERIFIED --> INVALIDATED: công mở lại
  APPROVED --> INVALIDATED: công mở lại; chưa có obligation
  INVALIDATED --> CALCULATED: khóa công lại và tính lại
  APPROVED --> PAID: mọi nghĩa vụ hoàn tất
```

| Transition | Actor / guard |
| --- | --- |
| Calculate | payroll:calculate; timesheet LOCKED và contract/policy phiên bản đúng; tạo participant PREPARE/MAKER |
| Verify | payroll:verify; participant REVIEW được gán stage CHECKER; kiểm revision/hash chưa đổi |
| Approve | payroll:approve; chỉ từ VERIFIED; STRICT_3 dùng participant APPROVER khác Maker/Checker, TWO_EYES dùng cùng reviewer sau CHECKER; xử lý lương bản thân tập thể theo matrix |
| Reject | payroll:reject; Checker chỉ CALCULATED, Approver VERIFIED; đề xuất đích DRAFT để buộc tính lại, là một lựa chọn được matrix cho phép |
| Invalidate | Hệ quả mở công có quyền; chỉ khi revision chưa có payment obligation. Đã tạo obligation thì cấm INVALIDATED/VOID run; giữ revision gốc, phần thay đổi tiền qua ADJUSTMENT |
| Paid | Kết quả đối soát được phép, không phải click tùy ý đổi status; tổng nghĩa vụ hoàn tất |

APPROVED/PAID là các trạng thái giữ generated approved_key, nên một run không thể có hai revision được duyệt cùng lúc. Chỉ Payroll Module được chuyển state; tạo obligation phải kiểm revision APPROVED đang là current_revision trong cùng transaction. PAID terminal. Adjustment là run mới có parent_run_id; mỗi line có adjusts_line_id trỏ line gốc cùng tenant/người/kỳ. Điều chỉnh âm cần policy D04, không tự trừ tiền nhân viên.

## 9. Lệnh chi, xuất UNC và đối soát

Baseline chính là xuất UNC; giao tiếp ngân hàng tự động là tùy chọn sau. Các trạng thái đề xuất:

```mermaid
stateDiagram-v2
  [*] --> DRAFT: create trên run APPROVED
  DRAFT --> SIGNED: sign_approve
  DRAFT --> CANCELLED: hủy do mở công hợp lệ
  DRAFT --> CANCELLED_BEFORE_SEND: sửa tài khoản nhận, chứng minh chưa gửi
  SIGNED --> BUSINESS_INVALIDATED: chưa xuất hoặc gửi
  SIGNED --> CANCELLED_BEFORE_SEND: sửa tài khoản nhận, hủy hiệu lực nghiệp vụ chữ ký
  SIGNED --> EXPORTED_PENDING_RECONCILIATION: xuất UNC đã ký
  SIGNED --> IN_FLIGHT: Adapter ngân hàng tùy chọn
  EXPORTED_PENDING_RECONCILIATION --> SUCCESS: đối soát đủ
  EXPORTED_PENDING_RECONCILIATION --> PARTIALLY_PAID: đối soát một phần
  EXPORTED_PENDING_RECONCILIATION --> FAILED: xác nhận thất bại toàn bộ
  IN_FLIGHT --> SUCCESS
  IN_FLIGHT --> PARTIALLY_PAID
  IN_FLIGHT --> FAILED
  IN_FLIGHT --> UNKNOWN_TIMEOUT
  UNKNOWN_TIMEOUT --> SUCCESS: kết quả xác minh
  UNKNOWN_TIMEOUT --> FAILED: thất bại dứt khoát
  UNKNOWN_TIMEOUT --> PARTIALLY_PAID: xác minh từng dòng
  PARTIALLY_PAID --> SUCCESS: các dòng còn lại trong lệnh đã hoàn tất
  SUCCESS --> RETURN_PENDING_EVIDENCE: ngân hàng báo hoàn tiền
  RETURN_PENDING_EVIDENCE --> RETURNED: evidence hoàn tiền hợp lệ
```

Order có dòng lỗi được trả bằng order thay thế có thể giữ PARTIALLY_PAID lịch sử; obligation tổng hợp mới xác định run PAID. Không đổi order cũ thành SUCCESS nếu nó thực tế không chi hết.

| Trạng thái khi mở công | Quy tắc |
| --- | --- |
| DRAFT | Hủy nháp + nhả hold của item cùng thao tác hợp lệ |
| SIGNED chưa xuất/gửi | Hủy hiệu lực nghiệp vụ, giữ chữ ký và history; không revoke chứng thư |
| EXPORTED_PENDING_RECONCILIATION / IN_FLIGHT / UNKNOWN_TIMEOUT | Chặn mở công, giữ item hold cho tới khi đối soát rõ kết quả |
| PARTIALLY_PAID / SUCCESS | Không sửa lương đã trả; tạo adjustment cho phần chênh lệch |
| FAILED toàn bộ, chưa khoản nào paid/held ở item khác | Có thể mở công theo quyền hiện hành; không suy FAILED từ timeout |

Chỉ create/sign quyền trong matrix được export UNC đã ký và scope bao phủ order. File chưa ký nếu cho preview phải ghi rõ không phục vụ thanh toán. Reconcile cần payroll:reconcile_paid và chứng từ; callback xác thực chỉ là bằng chứng, không là tài khoản có quyền rộng.

Dòng thanh toán: `DRAFT_HOLD → IN_FLIGHT/EXPORTED → SETTLED | FAILED_CONFIRMED | UNKNOWN`; trước gửi, DRAFT/SIGNED có thể sang `CANCELLED_BEFORE_SEND` **chỉ** khi command khóa order/item và chứng minh chưa phát hành UNC/chưa dispatch attempt. Signed order giữ chữ ký lịch sử nhưng vô hiệu hiệu lực nghiệp vụ, nội dung mới phải ở order mới. UNKNOWN và RETURN_PENDING_EVIDENCE giữ hold; đã xuất UNC hoặc không rõ tình trạng không được giả là chưa gửi. Replacement chỉ lấy item FAILED_CONFIRMED, RETURNED/REVERSED có evidence hoặc CANCELLED_BEFORE_SEND có proof; dùng cùng obligation, cùng membership, revision tài khoản VERIFIED lúc tạo **và lúc ký**, reviewer khác người lập item. Không đổi người hưởng lương. Kết quả mâu thuẫn cần REVIEW_REQUIRED, không tự đảo giao dịch đã xác nhận.

## 10. Tenant và audit

- Mô tả trạng thái tenant trước đây là lịch sử của phương án đa tenant đã bị thay thế. Mô hình hiện tại chỉ có một doanh nghiệp vận hành và không triển khai vòng đời tenant mới.
- Audit append-only theo sự kiện, không tạo status CRUD để user tùy chỉnh. Audit platform và tenant là hai miền dữ liệu tách biệt.
- Chưa có quyền xóa doanh nghiệp trong matrix: không thêm transition DELETED hoặc xóa cascade.
