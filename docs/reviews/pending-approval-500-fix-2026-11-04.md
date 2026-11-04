# Kiểm chứng sửa lỗi tải đơn đổi ca và giải trình chờ duyệt — 04/11/2026

Kết quả QA trong phạm vi sửa lỗi đạt: năm request từng trả HTTP 500 do bind sai kiểu trạng thái nay trả HTTP 200, danh sách giải trình có dữ liệu thật hiển thị đúng người nộp và payload không còn đi qua graph entity. Quyền và bộ lọc phạm vi dữ liệu hiện có được giữ nguyên. Toàn bộ bộ kiểm thử backend chưa xanh vì còn 16 lỗi đã tái hiện tương đương trên baseline, ngoài phạm vi task này.

## Snapshot và phạm vi

- Task: `FIX-PENDING-500-20261104`.
- Baseline Git: `24442f3ab4df7c1164986cadd9cb0a072b7cc785`.
- Snapshot code/test/OpenAPI đã review: aggregate SHA-256 `01fca499bb2af4113c17485d18dac5326813af944ae6ede08069fb3d551a62c3`, manifest 12 file tại `.local-backups/pending-500-code-snapshot.json`. QA kiểm tra hash từng file trước build và sau kiểm thử.
- Image baseline: `sha256:1489bc6a1f0a395ee3b2cbeff58224010b005042420add58b29ca92852abce25`.
- Image backend sau sửa: `sha256:3e0879e7259f6e77f063aebcbf5ae5ad2c6e471bfcbf8c0d5d9f1f570e59d49d`.
- Chỉ build và recreate service `backend` bằng `docker compose build backend` và `docker compose up -d --no-deps backend`. DB, AI, frontend, MinIO và ngrok giữ nguyên container đang chạy.
- Readiness xác minh bằng HTTP 200 từ `/v3/api-docs` và log `Started AttendanceApplication`, không suy ra từ trạng thái container Up.
- Thực thi QA độc lập với coder qua CLI chính thức của Chrome DevTools MCP, các session riêng cho Manager/Executive/Employee; API được gọi trong browser context đã đăng nhập. MySQL chỉ được truy vấn đọc để đối chiếu số lượng/trạng thái/phạm vi.
- Không submit, phê duyệt, từ chối, seed/reset dữ liệu hoặc đổi role. Không tạo migration, không thêm multi-tenant, không chỉnh frontend và không commit/push trong giai đoạn QA.

Evidence chi tiết được giữ cục bộ dưới `docs/evidence/system-audit-20261103/` và `.local-backups/`, đều được ignore khỏi Git. Báo cáo này chỉ chia sẻ kết quả tổng hợp; không ghi mật khẩu, JWT, tên nhân viên hoặc raw response chứa dữ liệu cá nhân.

## Nguyên nhân và thay đổi được kiểm chứng

1. Baseline live đã được tái hiện trên từng request riêng: cả hai GET pending truyền String `PENDING` vào tham số query tương ứng entity dùng `ApprovalStatus`. Năm request HTTP 500 đều trả JSON 210 byte với mã `SYS_001`; log trong cửa sổ riêng từng request ghi `QueryArgumentException`/`InvalidDataAccessApiUsageException` về String không khớp enum.
2. Repository và caller nay truyền `ApprovalStatus.PENDING` bằng đúng kiểu enum. Integration test dùng repository/Hibernate thật kiểm tra bind và lọc PENDING, không mock mất boundary từng gây lỗi.
3. GET correction pending nay trả `AttendanceCorrectionResponseDTO`. Người nộp/người duyệt chỉ gồm `id`, `fullName`; thông tin buổi công chỉ gồm `id`, `date`, `checkInTime`, `checkOutTime`. Các trường cần cho màn hình phê duyệt vẫn được giữ; DTO không duyệt `User.departmentEntity → Department.manager → User`.
4. Serialization graph vòng là rủi ro đã thấy trong log cũ và được chứng minh bằng fixture synthetic. Không quy kết nó là nguyên nhân live của pending trước sửa: các request pending baseline mới đều dừng ở lỗi query enum trước khi serialization.
5. OpenAPI được generate từ backend, không sửa tay. Runtime Swagger sau deploy trả `#/components/schemas/ApiResponseListAttendanceCorrectionResponseDTO`, item `AttendanceCorrectionResponseDTO`, đúng response ref của file generated đã review. Schema summary người dùng chỉ có `id`, `fullName`; status vẫn gồm `PENDING`, `APPROVED`, `REJECTED`, `CANCELLED`.

## Kết quả API trước và sau sửa

| Tài khoản | GET API | Trước sửa | Sau sửa | Dữ liệu sau sửa |
| --- | --- | ---: | ---: | --- |
| Manager | `/api/v1/shift-requests/pending` | 500 | 200 | JSON hoàn chỉnh, danh sách rỗng |
| Manager | `/api/v1/corrections/pending` | 500 | 200 | JSON hoàn chỉnh, danh sách rỗng đúng phạm vi |
| Executive | `/api/v1/corrections/pending` | 500 | 200 | 3 đơn, đều PENDING, 1.403 byte |
| Executive | `/api/v1/shift-requests/pending` | 500 | 200 | Danh sách rỗng khi không có grant đổi ca |
| Employee | `/api/v1/corrections/pending` | 403 | 403 | Tiếp tục bị chặn bởi `correction:approve` |
| Employee | `/api/v1/shift-requests/pending` | 500 | 200 | Danh sách rỗng khi không có grant đổi ca |

Các response được đọc hết trước khi parse JSON, có giới hạn kích thước/thời gian. Không coi chỉ HTTP 200 hoặc request còn pending trong Network là thành công.

GET shift pending hiện chỉ yêu cầu authenticated ở URL và lọc từng đơn theo `shift:swap_approve` cùng phạm vi grant. Không có gate yêu cầu mọi actor thiếu grant phải nhận 403. Giữ kết quả 200 với `[]` cho các actor này là giữ hành vi hiện tại, không cấp thêm quyền phê duyệt POST.

## Phạm vi dữ liệu và DTO

- MySQL hiện có 0 đơn đổi ca. Vì vậy live test chứng minh query không còn lỗi enum và xử lý danh sách rỗng; không chứng minh payload đổi ca không rỗng trên dữ liệu vận hành.
- MySQL có 4 đơn giải trình: 3 PENDING và 1 APPROVED. Executive nhận đúng 3 PENDING, chứng minh filter không trộn đơn đã duyệt.
- Hai grant đọc phục vụ phê duyệt của Manager có `SCOPE_DEPT_DIRECT` tại phòng ban 5. Hai người nộp của 3 đơn PENDING thuộc phòng ban 6 và 10; Manager nhận 0 đơn, không lộ các đơn này ngoài phạm vi.
- Chưa có live pending thuộc chính phòng ban 5, nên chưa chứng minh trường hợp Manager nhận dữ liệu hợp lệ trong phòng bằng runtime thật. Integration fixture có người nộp trong/ngoài tập scope và kiểm tra lọc qua controller; DataScopeService trong fixture đó được mock để cô lập boundary query và projection, không gọi đó là kiểm thử end-to-end toàn bộ RBAC engine.
- Payload correction có dữ liệu thật: `user` chỉ có `id`, `fullName`; `attendance` chỉ có `id`, `date`, `checkInTime`, `checkOutTime`; độ sâu JSON lớn nhất đo được là 4. Scan theo các trường password/hash/reset token, face encoding, avatar base64 và thông tin tài chính nhạy cảm được kiểm tra không phát hiện trường ngoài projection trong response pending.
- Test DTO có fixture `Department.manager ↔ User.departmentEntity`, quan hệ attendance/user/approver và sentinel nhạy cảm; serialization hoàn chỉnh, không có vòng graph hoặc sentinel bị lọt. Ca quan hệ null/legacy cũng được kiểm tra.

## UI và control hồi quy

- `/manager/leaves`: tab Đổi Ca và Giải Trình Công tải được, mỗi tab thể hiện trạng thái không có đơn phù hợp; các request pending HTTP 200, không có console error.
- `/executive/leaves`: tab Giải Trình Công hiển thị đủ 3 dòng; tên người nộp trên từng dòng khớp dữ liệu API; không xuất hiện nhãn người nộp `Chưa xác định`. Không có console error; request correction pending HTTP 200.
- Control `/api/v1/leaves/all`: Manager trả 9 dòng, 5.637 byte; Executive trả 39 dòng, 24.361 byte. Cả hai HTTP 200 và JSON hoàn chỉnh như bằng chứng trước sửa.
- Trong cửa sổ QA sau deploy không có log `QueryArgumentException`, `HttpMessageNotWritableException` hoặc `Infinite recursion`.
- Helper sau sửa có 11 checkpoint cuối đều PASS: 6 API pending, 2 control, 2 nhóm tab UI và 1 kiểm tra exception runtime. Kiểm tra Swagger/manifest được ghi riêng, không cộng thành số chức năng sản phẩm.

Lần đo UI đầu có lỗi phương pháp QA: selector class cũ không khớp AntD runtime và UID được tìm bằng nhãn tab chứa số lượng đang thay đổi. DOM xác minh sản phẩm vẫn có empty state đúng và tab có 3 đơn sau tải. Sau khi orchestrator xác nhận, chỉ helper ignored được đổi sang semantic role/aria và prefix nhãn ổn định; kiểm tra lại phần UI liên quan đạt. Evidence lần đầu được giữ nguyên tại `after-summary-attempt1.json`, không xóa hoặc tính thành lỗi sản phẩm.

Poll readiness đầu dùng timeout 2 giây quá ngắn khi Swagger vừa warm up và gây client-abort/Broken pipe. Kiểm tra lại bằng timeout phù hợp nhận HTTP 200; backend không restart/OOM. Không đánh dấu lần timeout công cụ đó là lỗi khởi động ứng dụng hoặc regression của API pending.

## Kiểm thử tự động và review

| Nhóm | Số test | Kết quả |
| --- | ---: | --- |
| PendingApprovalReadIntegrationTest | 8 | PASS, không skip |
| AttendanceCorrectionResponseDTOTest | 2 | PASS, không skip |
| LeaveAndCorrectionApprovalTest | 5 | PASS, không skip; giữ regression POST/phê duyệt |
| OpenApiGeneratorTest | 1 | PASS, không skip |
| Package backend | — | PASS |
| Full Maven suite | 104 | 7 failure, 9 error, 0 skip; chưa xanh |

QA đọc Surefire XML của lần clean focused/generator, xác minh 16 test trên không failure/error/skip. Full suite có 16 testcase lỗi thuộc `DisbursementWorkflowTest`, `PayrollWorkflowSoDTest`, `TimesheetServiceTest`. Control cùng 3 class trên export baseline `24442f3` có 19 test, cũng 7 failure và 9 error. Đối chiếu tên testcase, loại exception/failure và message đã normalize khớp 16/16; evidence tại `.local-backups/pending-500-suite-comparison.json`, `pending-500-full-suite.log`, `pending-500-unrelated-baseline.log`. Coder thực thi và reviewer độc lập đã xác minh đối chiếu này; task không sửa các module ngoài phạm vi để làm full suite xanh.

Reviewer độc lập đã chấp nhận snapshot code/test/generated nêu trên. Kết quả runtime trong báo cáo này do QA độc lập với coder thu; việc nghiệm thu toàn bộ hệ thống hoặc chấp nhận rủi ro full suite còn lại thuộc orchestrator/chủ hệ thống.

## Evidence và phần chưa kiểm chứng

- Trước sửa: `pending-fix-baseline-20261104/baseline-summary.json`, `runtime-image.txt`.
- Sau sửa: `pending-fix-after-20261104/after-summary.json`, `runtime-contract.json`, `snapshot-before.json`, `snapshot-after.json`, `docker-build.log`, `docker-up.log`, `after-summary-attempt1.json`.
- Các thư mục trên nằm dưới `docs/evidence/system-audit-20261103/` và được giữ cục bộ. Mật khẩu/JWT được rà trước bàn giao; không publish raw evidence.
- Chưa kiểm thử live đổi ca có dữ liệu, live pending trong phòng ban của Manager, tải lớn/đồng thời hoặc thay đổi grant trong lúc đọc. Không thực hiện thao tác duyệt/từ chối/ghi dữ liệu nghiệp vụ trên database vận hành.
- Các lỗi cũ về tài khoản HR/Checker, fixture lương/tạm ứng và full suite công–lương–chi trả vẫn ngoài phạm vi. Báo cáo này không tuyên bố toàn hệ thống hoặc toàn bộ backend đã nghiệm thu.
