# Chuyển đổi và thứ tự triển khai

> **Thay thế kiến trúc:** các phase P1–P7 tenant-aware bên dưới không được triển khai tiếp. Sau V26, kiến trúc đích là một doanh nghiệp vận hành và phân quyền theo đơn vị; xem ADR-005. V27 đã rehearsal và áp thành công để khóa DB ở một doanh nghiệp, không rollback migration đã áp.

## Nhật ký thực thi P0/P1 — 2026-10-11

- Database Docker được kiểm kê tại Flyway V19. Rehearsal trên schema sao chép đã chạy V20–V26; phát hiện V21 giả định sai về `users.created_at` và đã sửa trước khi áp dụng.
- Spike MySQL 8.0.46 đạt 23/23 case âm/dương cho tập FK/CHECK/generated key đang kiểm chứng.
- Database `attendance_sys` đã được sao lưu trước V20 và V26; Flyway history đã success đến V26. V26 chỉ mở rộng `accounts`, `tenant_memberships` và mapping legacy, không cắt writer `users`.
- P2–P7 và cutover aggregate vẫn phải theo gate phía dưới; không diễn giải V26 là hoàn tất migration toàn bộ baseline đích.

## 1. Nguyên tắc

Đây là kế hoạch, chưa có migration được thực thi. Giữ modular monolith và các Module ở [02](02-system-architecture.md). Trưởng phòng chỉ có phòng trực tiếp; chỉ grant UNIT_TREE rõ ràng mới mở cây con. Không chuyển role legacy thành toàn quyền vì tên role tương tự.

## 2. Các gói công việc và gate

| Gói | Thành phần và trách nhiệm | Lý do / phụ thuộc | Điều kiện chuyển bước |
| --- | --- | --- | --- |
| P0: Đối chiếu thực tế | Migration history, schema vật lý, entity, OpenAPI, permission seed; spike MySQL 8 schema tạm | V1/V13 có cùng tên bảng khác cấu trúc; FK rộng/generated/CHECK cần bằng chứng thực thi trên phiên bản MySQL đích | Có báo cáo diff, backup/restore và test âm FK/CHECK trên DB thử; chốt D01–D07 và D15 liên quan trước migration |
| P1: Identity và nền authorization | accounts, tenant_memberships, scope registry, authority sources/grants, identity context | Chốt tenant boundary bằng membership/composite FK trước mở workflow mới | Test account đa membership/cross-tenant/direct-dept/tree/field/expiry đạt; dữ liệu legacy không rõ scope bị cách ly |
| P2: Tổ chức và nhân sự | Membership profile PII, employment spell, assignment history/pointer, đề xuất cơ cấu/hợp đồng, DTO projection | Cung cấp đầu vào tenant-aware có phiên bản và quyền đọc tối thiểu | Không sửa lương/gán role qua profile update; transfer membership giữ assignment/pointer đúng; PII mã hóa/key/blind index đúng; nhân viên thử việc/đã nghỉ đúng ESS |
| P3: Ca, công và đơn | Scheduling, Attendance, Requests, AI Adapter hiện có | Hoàn thiện đổi ca và guard trước khóa bảng công | Double-submit/race/cross-dept/self-approval và API/file scope đạt |
| P4: Bảng công | Pay period, timesheet period/revision/lines/department confirmations | Tách công đã chốt khỏi trạng thái bản ghi chấm công | Đủ 100% phòng thuộc kỳ mới khóa; reopen vô hiệu hóa phụ thuộc đúng |
| P5: Lương | Tenant-level REGULAR run, payroll revisions/lines/allocations, dữ liệu hợp đồng hiệu lực | Không kế thừa LOCKED cũ thành APPROVED; không dùng run chi nhánh | Tính từ công khóa, Maker/Checker/Approver đúng, snapshot đối chiếu số tiền |
| P6: Thanh toán | Obligation, snapshot order/items, mandate, ký/xuất UNC, reconcile | Chống trùng chi; UNC thủ công trước, bank API là tùy chọn | UNKNOWN/đã xuất UNC chặn mở công; failed replacement đúng dòng và nghĩa vụ |
| P7: Cắt chuyển | Routes/capabilities, audit/files/notification, tắt legacy writes | Không để endpoint/HTML cũ đi vòng quyền mới | Negative tests và E2E đạt; có biên bản đối soát và phương án phục hồi |

Mỗi gói triển khai phải có hồ sơ milestone 5 phần theo AGENTS, cập nhật changelog module và sequence diagram. Bảng này không thay thế bằng chứng nghiệm thu milestone.

## 3. Quy trình dữ liệu

1. Trên bản sao được bảo vệ, kiểm `flyway_schema_history`, SHOW CREATE TABLE, khóa ngoại, CHECK, index và orphan records; không chỉ tin migration text.
   Trước khi viết migration thật, chạy [spike MySQL tạm](spikes/mysql-invariants/README.md) trên cùng major/minor với đích để đo FK composite 5–7 cột, NULL bypass, generated STORED/UNIQUE, CHECK và chi phí index. Kết quả spike chỉ chứng minh subset DDL thử; phải đối chiếu lại DDL đầy đủ trên bản sao schema vật lý.
2. Kiểm legacy user, email trùng **giữa các tenant**, user không có department/không suy được tenant, department chuyển tenant, lịch sử nghỉ rồi tuyển lại, employee_code trùng, PII cần đưa về membership_profiles, tenant/domain role và toàn bộ bảng nghiệp vụ. **Đếm theo tenant/module** quyết định tự duyệt, approver NULL, quyết định thiếu participant/stage, status request lệch decision; không sửa ngầm để qua SoD mới. Kiểm thêm bank_ref dòng lương thiếu/sai membership và tài khoản nguồn V17 cần version hóa. Backfill account/membership sau phân loại; email trùng/cross-tenant không tự hợp nhất. Không gán tenant đoán cho user thiếu department.
3. Thêm bảng/khóa theo chiến lược expand: departments tenant-aware, accounts, memberships/invitations, membership profile, employment spells/assignment pointer, pay period/timesheet revisions, policy/formula versions, approval subjects/participants, source/grant scope tables, payroll approved_key, obligations/items và payment evidence. Backfill PII có mã hóa/key ID; tách các đợt tái tuyển dụng trước unique open key. Backfill `tenant_bank_account_revisions` từ V17: mỗi tài khoản nguồn legacy tạo revision đầu tiên có provenance/đối soát, set con trỏ hai bước; order lịch sử giữ snapshot hoặc cách ly nếu không thể chứng minh source revision tại thời điểm ký, không trỏ mù vào dữ liệu hiện hành. Sau đối soát mới thêm composite FK `(tenant_id,membership_id)` và người nhận tiền; `tenant_bank_accounts.tenant_id` luôn FK trực tiếp.
4. Sinh scope/grant từ nguồn có bằng chứng. `ROLE_MANAGER` phải phân loại direct department hoặc UNIT_TREE được duyệt; không tự mở rộng. Job title permission cũ không chuyển tự động thành quyền đã được duyệt.
5. Approval legacy vi phạm SELF_EXCLUDED/STRICT_3 hoặc thiếu approver/participant đi vào `legacy_approval_imports` read-only cùng anomaly codes và source hash; không nới CHECK trên bảng mới, không tạo decision giả hoặc cấp grant từ đó. Payroll legacy chỉ nhập với provenance/mức tin cậy: tạo kỳ canonical và REGULAR tenant-level run sau đối chiếu nhiều revision/obligation/lệnh đã chi. LOCKED/signature cũ không chứng minh Checker/mandate; thiếu bằng chứng thì giữ read-only, không tự nâng APPROVED/PAID. Policy/formula/leave balance không có nguồn thì phân loại chờ đối soát, không bịa version hay số dư.
6. Backfill theo batch có checkpoint, kiểm số lượng, tenant, tổng tiền và checksum nghiệp vụ. Chạy shadow authorization không tiết lộ kết quả rộng hơn; diff phải được xử lý trước cutover.
7. Chuyển read/write theo từng Module, chỉ một writer có thẩm quyền cho cùng aggregate. Tắt endpoint legacy ghi trực tiếp và kiểm cả frontend tĩnh; không giữ dual-write không có đối soát.
8. Giữ dữ liệu legacy read-only theo retention được chốt; chưa drop bảng trong đợt cutover đầu.

## 4. Gate bảo mật và rollback

- So sánh permission grant thực tế với matrix; không chỉ test role happy-path. Default deny khi thiếu scope, nguồn grant hoặc enum không hợp lệ.
- Rollback giao diện không được bật lại backend bỏ scope. Khi chính sách mới lỗi: ngừng thao tác rủi ro, sửa tiến tới hoặc khôi phục phiên bản an toàn có cùng tenant boundary.
- Với dữ liệu chưa gửi bank: khôi phục ứng dụng/schema theo runbook đã thử trên bản sao. Không xóa audit và snapshot đã ký.
- Với UNC đã xuất hoặc lệnh đang xử lý: không restore DB mù để mất lịch sử chi; dừng gửi mới, đối soát từng nghĩa vụ, xử lý bằng adjustment/replacement được phê duyệt.
- Không chạy seed sản xuất bằng tài khoản/mật khẩu demo. Dữ liệu kiểm thử dùng danh tính tổng hợp và không có ảnh mặt thật.

```mermaid
flowchart LR
    P0[Đối chiếu schema và matrix] --> P1[Authorization và tenant boundary]
    P1 --> P2[Nhân sự và tổ chức]
    P2 --> P3[Ca - công - đơn]
    P3 --> P4[Khóa bảng công]
    P4 --> P5[Kiểm tra và duyệt lương]
    P5 --> P6[Ký - xuất UNC - đối soát]
    P6 --> P7[Nghiệm thu và cắt chuyển]
```
