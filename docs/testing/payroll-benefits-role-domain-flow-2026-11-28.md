# Kiểm thử lương và chế độ theo role/domain — 27–28/11/2026

## Kết luận

### Cập nhật sau sửa — PAYROLL-ROLE-DOMAIN-FIX-20261128

- Đã khắc phục thiếu grant của boundary lương trong IL-096 và lỗi đầu vào IL-109. Giữ nguyên danh mục domain/permission, 20 tài khoản, 6 chức danh; cấp lại chính role/cấp bổ nhiệm cho 10 actor HR/Payroll và quản lý, không dùng chức danh để vượt quyền.
- `payrollGrants`: quản lý xác nhận công phòng trực tiếp; director BUSINESS cấp 1 trong chi nhánh, GENERAL cấp 2 toàn công ty. HR manager khóa công/xác nhận lương, HR staff và manager đề xuất lương. Payroll staff tính/lập lệnh chi/xuất UNC/tạo điều chỉnh; Payroll manager kiểm tra/đối soát; CEO giữ quyền phê duyệt/ký và nhận quản lý chính sách tạm ứng. Admin IT/intern không nhận quyền nghiệp vụ mới. HR/Payroll đọc dữ liệu lương và công đã khóa để xử lý hồ sơ.
- Khóa công toàn công ty kiểm scope của mọi phòng trước khi gọi service. Giữ kiểm đơn chờ, xác nhận phòng, ngày kết thúc kỳ và các bước độc lập của payroll.
- JSON không đọc được (enum/ngày sai, body lỗi hoặc thiếu) trả 400 `VAL_001` với thông báo tiếng Việt, không lộ tên lớp Java. Hai enum sai được kiểm lại trên QA; hồ sơ hợp lệ vẫn lưu thành công.

#### Kiểm chứng trên clone mới

- Clone `payroll_fix_qa_20261128`, backend :18085, frontend :15178. Đăng nhập mới 20 actor sau provisioning; 7 cổng đổi mật khẩu chỉ xử lý trên clone.
- Tháng 11: xử lý từ chối 4 đơn nghỉ/OT, 3 giải trình, 2 đổi ca đang chờ bằng API để chuẩn bị fixture. 8 quản lý xác nhận đúng phạm vi; HN xác nhận phòng con và director HCM xác nhận HN bị 403. 19 actor ngoài HR manager không khóa được. HR manager vẫn bị 400 vì chưa kết thúc tháng: hành vi đúng, không đổi đồng hồ hoặc SQL trạng thái.
- Tháng 10 đã kết thúc: 7 phòng được xác nhận, HR khóa thành công, Payroll staff tính revision 1 gồm 12 dòng. Payroll manager kiểm tra → HR manager xác nhận → CEO duyệt thành `APPROVED`; actor lần lượt 1305/1306/1304/1303. HR xác nhận trước kiểm tra và CEO duyệt trước HR trả 400; maker tự gọi verify bị 403.
- HR staff đề xuất lương cho nhân viên, CEO phê duyệt thành công; 18 actor khác HR không đề xuất được. Chính sách tạm ứng: chỉ CEO tạo được, 19 actor còn lại 403. Lập chi trên revision đã duyệt: 19 actor ngoài maker bị 403; maker đến được kiểm tra số tiền và bị 400 vì phần lẻ VND (IL-110).
- Chrome: HR manager vào `/hr/payroll`; HR staff vào `/hr/compensation`, chọn nhân viên và thấy form đề xuất; maker/checker mở `/payroll/disbursements`. Maker chọn tháng 10, thấy revision đã duyệt và thực hiện xác nhận tạo lệnh; lưu network/thông báo riêng. Không dùng việc mở trang làm bằng chứng đã ký hoặc chi tiền.
- 18 test backend đạt (policy lương, scope/JSON, hồi quy đơn từ và generator OpenAPI), 1 test preview frontend đạt; Docker build backend/frontend thành công. OpenAPI được sinh từ test, không chỉnh tay.
- Trước deploy, hash cả 80 bảng nguồn không đổi. Đã backup, deploy backend/frontend mới và cấp lại grant cho 10 actor nguồn; script kiểm role/domain/title/cấp và catalog không đổi. Hậu kiểm nguồn chỉ đăng nhập/đọc, giữ các cổng đổi mật khẩu.
- Hậu kiểm nguồn đạt 20 login/quyền khớp QA, 39 request đọc qua frontend, 7 cổng đổi mật khẩu giữ nguyên. Hash 80 bảng sau deploy chỉ đổi `audit_logs`, `authority_sources`, `permission_grants`, `user_role_levels`; dữ liệu nghiệp vụ/credential/catalog không đổi, nguồn vẫn 0 payroll revision/0 lệnh chi. Evidence `fix-source-smoke.json`, `source-final-check.json`.
- Tạm ứng QA số 4: nhân viên tạo → CEO duyệt; 19 actor ngoài maker bị 403 khi lập chi, maker trả 400 vì thiếu tài khoản nhận, tên chủ tài khoản hoặc ngân hàng. Checker gửi phản hồi thử không hợp lệ trả 400 vì thiếu phản hồi ký số/cấu hình khóa ngân hàng. Bản ghi vẫn APPROVED/PENDING; đây là kiểm quyền và guard, không phải kiểm chứng chuyển tiền thành công (`advance-fixed.json`).

#### Giới hạn còn lại

- **IL-110 mới:** tổng net_salary của 12 dòng = 244.563.000,24 đồng, không đạt điều kiện VND nguyên khi lập chi. Chưa tạo lệnh chi/UNC, chưa xác minh ký, phản hồi ngân hàng, đối soát hoặc PAID. Không sửa số tiền sau duyệt hoặc bỏ guard để vượt lỗi.
- Tạm ứng còn phụ thuộc tài khoản nhận và cấu hình khóa ngân hàng; không tạo chứng từ hay trạng thái đã trả bằng SQL để vượt boundary này.
- IL-096 giữ Open cho các boundary chưa được chứng minh đầy đủ; Recurrence vẫn 5 vì đây là sửa lần đã ghi nhận. IL-109 Resolved có test và bằng chứng runtime.
- Bằng chứng: `.local-backups/payroll-fix-qa-20261128/` với `fix-workflow*.json`, `october-lock.json`, `revision-chain.json`, `benefits-fix.json`, `ui-state.json`, `ui-order-result.json`, `source-predeploy-check.json`; backup/provisioning trong `.local-backups/payroll-grant-fix-20261128/`. Không commit password/token/dump.

### Kết quả kiểm thử trước khi sửa

**Chưa đạt toàn bộ luồng lương → duyệt → chi.** Chức năng phụ cấp, hồ sơ/kê khai bảo hiểm và tạm ứng có các lượt xử lý thành công bằng tài khoản hiện hành. Quy trình lương bị chặn ở tiền đề xác nhận/khóa công và thiếu người có quyền ở các bước tiếp theo. Phát hiện thêm lỗi trả 500 khi enum bảo hiểm không hợp lệ.

| Phát hiện | Mức độ | Issue | Bằng chứng chính |
| --- | --- | --- | --- |
| Không actor nào xác nhận phòng/khóa kỳ công, đề xuất quyết định lương hoặc ban hành chính sách tạm ứng | Cao | IL-096, Recurrence 5 | 20 actor × 4 thao tác đều 403 trên dữ liệu/kỳ hiện có |
| Không có grant HR xác nhận bảng lương, lập lệnh chi hoặc đối soát | Cao | IL-096 | Inventory grant hiệu lực; 20 actor × 3 probe authority đều 403, dùng ID không tồn tại vì chưa có revision/lệnh chi |
| Enum loại hợp đồng/quốc tịch sai trả 500 và thông báo lớp Java | Trung bình | IL-109 | Hai request hợp lệ về cấu trúc, mỗi request đổi một enum thành UNKNOWN → 500 SYS_001 |

Không thay mã ứng dụng, cấp quyền, chèn trạng thái LOCKED/APPROVED/PAID hay chứng từ ngân hàng để làm kiểm thử vượt điểm chặn.

## Phạm vi và môi trường

- User xác nhận kiểm toàn bộ lương, phụ cấp, bảo hiểm, tạm ứng và quy trình duyệt/chi. Task bắt đầu 27/11, hoàn tất hậu kiểm giao diện ngày 28/11.
- Clone `payroll_flow_qa_20261127` từ `attendance_current`, V83, 20 tài khoản, 5 role hiệu lực, 5 domain, 6 chức danh. Backend QA :18084, frontend :15177; backend image `3e1d7b72dbeb…`, frontend `1d767ea3a48b…`.
- Đăng nhập bằng tài khoản thật trong clone; 7 cổng đổi mật khẩu được xử lý chỉ trên clone. Sau gián đoạn Docker, khởi động lại đúng container, đăng nhập mới và tiếp tục từ bằng chứng đã lưu; không chạy lại các thao tác tạo dữ liệu đã hoàn tất.
- Dùng OpenAPI generated để gọi API; DB chỉ đọc để đối chiếu. Kiểm giao diện bằng Chrome DevTools CLI. Đây là QA do cùng agent thực hiện, không phải review độc lập.
- Nguồn có hai kỳ công OPEN tháng 10/11, 12 quyết định lương, 12 hồ sơ bảo hiểm, 12 kê khai tháng, 6 quy tắc phụ cấp và 1 chính sách tạm ứng. Không có payroll run/revision, dòng snapshot công hoặc lệnh chi.

## Quyền hiện hành và điểm chặn

| Tài khoản/nhóm | Quyền/đường đi quan sát được |
| --- | --- |
| Payroll staff 1305 | Có calculate/export, mở màn bảng lương. Calculate kỳ 2 trả 403 “không có quyền tính lương cho toàn bộ nhân viên của kỳ công này”; grant calculate TENANT hiệu lực. Kỳ OPEN và chưa có snapshot công nên chưa kết luận lỗi scope riêng. |
| Payroll manager 1306 | Có verify/export và quản lý hồ sơ tham gia BH; mở bảng lương/chế độ, lưu hồ sơ BH được. Không có quyền lập chi. |
| HR manager 1304 | Có unlock để tiếp nhận đơn muộn và xử lý tạm ứng; thiếu HR-confirm/đề xuất lương. Route `/hr/payroll` và `/hr/compensation` bị chuyển về `/hr/users`. |
| CEO 1303 | Có duyệt lương, duyệt thay đổi lương/phụ cấp, kê khai BH, ký lệnh chi và đọc lương. Mở được màn quản lý tương ứng nhưng không có revision/lệnh để quyết định. |
| Director chi nhánh 1315 | Tạm ứng đúng chi nhánh; không có grant quản lý bảng lương. `/executive/payroll` chuyển về dashboard. Không tự suy rằng role director phải có quyền lương toàn công ty. |
| Nhân viên nghiệp vụ | Xem chế độ của mình, gửi tạm ứng; không đọc hồ sơ lương/BH người khác. |
| Intern | Các API chế độ/lương trong ma trận đều 403; không gửi tạm ứng. |
| Admin IT | Có một số grant tự phục vụ legacy: API own trả dữ liệu của chính Admin/rỗng; UI không có portal lương cá nhân hay nghiệp vụ. Không coi khác biệt này là rò dữ liệu. |

GET workflow periods của maker/checker/CEO trả 200 nhưng `timesheetPeriodId=null`, status null và danh sách rỗng dù DB có kỳ OPEN. Ghi nhận hiện trạng khi thiếu snapshot/quyền tiền đề; không xem đây là bằng chứng tạo kỳ hoặc tính lương thành công.

## API và đối chiếu dữ liệu

Tổng **623 lượt gọi trong các nhóm kiểm tra chính**: ma trận đọc 240, tiền đề workflow 100, chế độ 68, tạm ứng 91, probe bổ sung 62, báo cáo/xuất 40, validation/đối chiếu own 22. Số này không có nghĩa 623 lượt đều thành công; bao gồm ca âm, ca bị chặn và hai lỗi 500. Không tính login, auth/me và các lượt đối chiếu riêng khi thao tác UI.

### Lương và chế độ cá nhân

- 20 actor × 12 API đọc: không gặp 500 trong ma trận. Những actor không có quyền nghiệp vụ bị từ chối; chỉ CEO đọc được lịch sử lương người khác, Payroll manager/CEO đọc BH theo grant.
- Với 16 actor có quyền own, đối chiếu chính xác tập ID quyết định lương và hồ sơ BH với DB theo user_id; không có dòng thuộc người khác. Thêm userId=1314 vào GET own của user 1311 không đổi chủ dữ liệu.
- Phiếu lương trả rỗng vì chưa có revision đã phê duyệt. Chưa kiểm được nội dung hoặc phạm vi phiếu lương có dữ liệu thực tế.
- Báo cáo/xuất lương theo grant trả 400 vì chưa có bảng lương được duyệt từ bảng công khóa; actor thiếu quyền trả 403. Chưa tạo được file lương để kiểm nội dung, định dạng hoặc số tiền.

### Phụ cấp và bảo hiểm

- CEO ban hành quy tắc phụ cấp `OFFICIAL_STAFF/BUSINESS`, 600.000 đồng/tháng từ 01/12/2026 qua API. 19 actor còn lại bị 403; số âm, domain không hợp lệ, căn cứ trống bị 400.
- Các quy tắc khác domain giữ nguyên. Nhân viên BUSINESS thấy lịch sử mới; nhân viên PAYROLL không thấy khoản BUSINESS và vẫn giữ phụ cấp của miền mình.
- Payroll manager tạo hồ sơ BH số 13 cho user 1311 hiệu lực 01/12; 19 actor khác 403. userId body khác URL, số hợp đồng trống và ngày kết thúc trước bắt đầu bị 400.
- CEO kê khai BH tháng 12 cho user 1311, bản 13: căn cứ 10.600.000 đồng, phần nhân viên 1.113.000 đồng, phần doanh nghiệp 2.279.000 đồng. Đối chiếu công thức với các tỷ lệ đang cấu hình (10,5% và 21,5%) đạt; giữ đủ ID nguồn lương/phụ cấp/phân công/quy tắc/hồ sơ. Đây là kiểm theo cấu hình fixture, **không phải xác nhận tuân thủ pháp luật hay khoản đã nộp BH**.
- 19 actor không có quyền kê khai bị 403, tháng 13 bị 400. Enum contractKind/citizenship UNKNOWN bị 500: IL-109, chưa sửa.

### Tạm ứng và chi tiền

- 16 actor có grant tạo đề nghị 100.000 đồng; 4 intern bị 403. CEO duyệt hồ sơ HN, director HCM duyệt hồ sơ HCM; actor khác, ngoài chi nhánh và tự duyệt bị 403. Duyệt lại bị 400.
- CEO từ chối một hồ sơ và chính chủ đọc được đúng lý do; lý do trống bị 400. Số tiền 0/âm/vượt hạn mức, tháng 13 bị 400.
- 20/20 actor bị 403 ở lập chi và nạp phản hồi ngân hàng trên **một đề nghị đã APPROVED thật trong QA**. Bản ghi vẫn `APPROVED/PENDING`, không có ghi nhận chi hoặc khấu trừ lương.
- Các probe HR-confirm/lập lệnh chi lương/đối soát dùng ID giả chỉ chứng minh cổng authority bị chặn; không phải kiểm chuyển trạng thái trên revision/lệnh thật. Không cấu hình chữ ký ngân hàng giả để vượt thiếu grant.

## Kiểm trên Chrome

- **20 route cá nhân:** 15 actor nghiệp vụ vào `/employee/compensation`, 4 intern và Admin bị chuyển đi. Những màn vào được không có lỗi tải dữ liệu, không hiển thị mã ACTIVE/PENDING/APPROVED/PAID/LABOR_CONTRACT/SEPARATE_PROBATION.
- **12 trường hợp quản lý:** maker/checker/CEO mở bảng lương; HR và director chi nhánh bị guard chặn theo grant hiện hành. CEO và Payroll manager mở chế độ; HR không mở được. CEO mở lệnh chi; Payroll manager bị chuyển về bảng lương. Nhân viên BUSINESS/Admin không vào được route quản lý trái quyền.
- Màn bảng lương của ba actor có quyền chỉ có dữ liệu rỗng, không có nút hành động khả dụng cho tính/duyệt khi thiếu tiền đề; không báo hoàn thành workflow từ việc mở được trang.
- Payroll manager chọn nhân viên 1312 trên màn chế độ, nhập ngày/hợp đồng rồi lưu hồ sơ BH **qua form**: bản 14 được tạo và API chính chủ trả bản mới. Thiếu loại hợp đồng/quốc tịch được form chặn trước khi gửi.

## Phần chưa kiểm được

- Số tiền từng dòng lương, OT/khấu trừ/BH trong engine, maker → checker → HR → director, từ chối/tính lại và chống tự duyệt trên revision thật.
- Lập lệnh chi → ký → xuất UNC → kết quả ngân hàng → PAID, thử lại khi thất bại, chống gửi trùng và đối soát khoản chi thật.
- Phiếu lương sau duyệt/chi; kỳ điều chỉnh và đơn sau kỳ PAID. Các bước này phụ thuộc tiền đề đang bị chặn; không chèn dữ liệu trạng thái để tuyên bố đã test.
- Cần khắc phục grant/policy cho các trách nhiệm còn thiếu và chuẩn bị kỳ công hợp lệ trước khi kiểm lại chuỗi lương. Không tự gán mức lương cho các tài khoản chưa có quyết định làm fixture.

## Bằng chứng và bảo toàn nguồn

- `.local-backups/payroll-flow-qa-20261127/`: source-before, inventory, matrix, workflow-gates, benefits, advance, secondary, validation, insurance-formula, ui-matrix, ui-benefits và final-check; các file chứa token/password/dump chỉ giữ private.
- Snapshot toàn bộ **80 bảng nguồn không đổi** sau QA, `changed=[]` trong final-check.json. Nguồn giữ 20 user/12 quyết định lương/6 phụ cấp/12 hồ sơ BH/12 kê khai/1 tạm ứng/0 revision/0 lệnh chi. Clone có 7 phụ cấp/14 hồ sơ BH/13 kê khai/17 tạm ứng; các bản mới chỉ nằm trên clone.
- Issue Loop và changelog cập nhật; không sửa mã backend/frontend hoặc permission catalog trong task QA.
