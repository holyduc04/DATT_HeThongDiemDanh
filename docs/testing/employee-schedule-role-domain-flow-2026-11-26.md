# Kiểm thử lịch làm việc và đổi ca theo role–domain — 26–27/11/2026

> Hậu kiểm bản sửa ngày 27/11 nằm cuối báo cáo. Các findings và trạng thái bị chặn trong phần QA ban đầu dưới đây được giữ làm bằng chứng trước sửa.

## Phạm vi và môi trường

- Task `SCHEDULE-ROLE-DOMAIN-QA-20261126`, hoàn tất kiểm thử ngày 27/11. User yêu cầu kiểm lịch nhân viên và xác nhận bổ sung luồng đề nghị đổi ca.
- Clone `schedule_flow_qa_20261126` từ nguồn `attendance_current` V83: 20 tài khoản, 5 role hiệu lực, 5 domain, 6 chức danh. Backend QA `:18082`, frontend QA `:15175`; dùng image backend đã sửa chấm công, không thay mã ứng dụng hoặc cấp thêm grant để vượt điểm chặn.
- Contract từ OpenAPI generated. Xử lý cổng đổi mật khẩu chỉ trên clone rồi đăng nhập thật đủ 20 actor; Chrome dùng token/auth-me thật, không giả permission. Scope đối chiếu với grant cụ thể trong DB và ID lịch, không suy từ chức danh.
- Fixture qua API HR: 19 tài khoản nghiệp vụ có ca ngày 27/11; hai nhân viên BUSINESS cùng phòng có ca khác nhau ngày 27 và 30/11. Không tạo lịch cho Admin IT.
- Source snapshot: 413 lịch, 3 đơn đổi ca. Sau QA vẫn 20 user/413 lịch/3 đơn; SHA256 toàn bộ hàng lịch trước/sau đều `38601bc2f5b2212e2d34f33887801606fef165be4e6812716a5bb93748189757`. Clone cuối: 20 user/434 lịch/7 đơn đổi ca.

## Lịch cá nhân và phân quyền

| Nhóm tài khoản | Scope API lịch hiệu lực | Giao diện lịch cá nhân |
| --- | --- | --- |
| Nhân viên BUSINESS/HR/PAYROLL/TECH | Chính mình | Chỉ ca chính mình |
| Thực tập sinh ở bốn domain | Chính mình | Chỉ ca chính mình; không có quyền đề nghị đổi ca |
| Trưởng phòng HR | Tenant nhờ schedule:assign, kèm quyền đọc phòng trực tiếp | Chỉ ca chính mình |
| Trưởng phòng BUSINESS/PAYROLL/TECH | Phòng trực tiếp được giao và chính mình | Chỉ ca chính mình |
| Giám đốc BUSINESS cấp 1 | Chi nhánh được giao và chính mình | Chỉ ca chính mình |
| Giám đốc GENERAL cấp 2 | Chính mình với grant lịch hiện tại | Chỉ ca chính mình |
| Admin IT | Có grant đọc SELF, fixture không có lịch cá nhân | Bị guard chuyển về giám sát kỹ thuật, đúng baseline UI hiện hành |

- **163 request ma trận API**: 80 lượt đọc bốn khoảng tuần × 20 actor khớp chính xác tập ID theo DB; thêm 20 lượt gắn userId người khác không mở rộng scope. Backend dùng chung endpoint cho người đọc lịch cá nhân và người quản lý; frontend lọc chính chủ ở màn lịch cá nhân.
- **38 thao tác phân/hủy ca trái quyền đều 403**. Trong cohort chỉ HR manager có schedule:assign; không coi trưởng phòng hoặc chức danh quản lý là đủ quyền ghi lịch.
- Hai request ngày sai định dạng trả 400 đúng bản sửa IL-104 tại GET. Hai request thiếu startDate/endDate trả **500 SYS_001** (IL-107). Khoảng ngày đảo ngược trả 200/rỗng; ghi nhận hành vi, chưa có quy định contract bắt buộc từ chối trường hợp này.
- API cập nhật ghi chú giữ nguyên ID; nhân viên đọc được nội dung mới. Hủy lịch với scheduleDate theo schema date-time trả **400**; thử chẩn đoán cùng bản ghi bằng YYYY-MM-DD trả 200, lịch nhân viên về rỗng. Đây là mismatch contract tại DELETE, mở lại IL-104; không sửa OpenAPI bằng tay hoặc coi định dạng chẩn đoán là contract chính thức.

## Kết quả Chrome

- **20 actor**: 19 tài khoản nghiệp vụ có menu và mở `/employee/schedule`; Admin IT bị chặn. Mỗi màn có 7 ngày; danh sách tên ca/ghi chú khớp lịch chính chủ, **0 lịch người khác hiển thị**, kể cả HR/manager/director có scope API rộng hơn.
- Tài khoản BUSINESS nhân viên đi qua menu → lịch, chuyển tuần 23–29/11 → 30/11–06/12 → tuần trống, quay lại tuần trước; dữ liệu tương ứng đúng. Không coi trạng thái rỗng là lỗi khi DB không có ca.
- Khi trang đang mở, HR đổi ghi chú qua API; nút Làm mới tải được ghi chú mới. Kiểm viewport 390×844: trang lịch không tràn ngang.
- Nhân viên gửi form đổi ca thật ngày 30/11, chọn ca hiện tại 5, ca mong muốn 6 và đồng nghiệp cùng phòng: modal đóng, GET my-requests xác nhận đơn `7`, PENDING, đúng người được mời. Form rỗng trước đó giữ modal và hiển thị yêu cầu nhập các trường bắt buộc.
- Đồng nghiệp mở tab Đơn Xin Đổi Ca và bấm Đồng ý cho đơn `4`: API xác nhận peerAccepted=true, nút Đồng ý biến mất, đơn vẫn PENDING chờ quản lý. Các trạng thái trên tab không render mã PENDING/REJECTED thô.

## Đổi ca: kết quả và điểm chặn

Script workflow chạy **98 request** với các kết quả sau:

1. Gửi hộ user khác và thực tập sinh gửi đơn bị 403; lý do rỗng, ca không được phân và yêu cầu đồng nghiệp không có ca phù hợp bị 400. Danh sách đồng nghiệp có người cùng phòng với ca đích; mời người khác chi nhánh/phòng bị 400, thông báo chỉ đổi với đồng nghiệp cùng phòng.
2. Gửi đơn hợp lệ thành công. Retry ngay trả cùng ID, nhưng lần gửi sau vẫn tạo một đơn PENDING mới: DB có đơn `4` và `5` cùng user 1311/target 1312, ngày 27/11, ca 5 → 6. **Idempotency của request chưa ngăn trùng đơn nghiệp vụ**; ghi IL-070 tái diễn.
3. Người khởi tạo hoặc người thứ ba không thể xác nhận thay đồng nghiệp (403). Đồng nghiệp xác nhận được đơn `5` qua API; đơn `4` được xác nhận qua UI. Đồng nghiệp từ chối đơn `6` ngày 30/11 thành công; lý do từ chối rỗng bị 400.
4. **Không tài khoản nào có shift:swap_approve. Cả 20 actor POST approve đều 403**, kể cả HR manager, trưởng phòng BUSINESS, giám đốc chi nhánh và CEO. Queue pending của 20 actor trả rỗng; điều này không chứng minh không có đơn chờ vì DB có đơn đã được đồng nghiệp xác nhận.
5. Hai lịch gốc giữ nguyên ca 5/6 sau xác nhận đồng nghiệp và mọi lần duyệt bị chặn. Không tuyên bố luồng đổi ca hoàn chỉnh đạt; bước người duyệt → cập nhật hai lịch chưa thực hiện được bằng cohort hiện hành (IL-096).
6. GET my-requests của 20 actor chỉ chứa đơn do mình gửi hoặc mình được mời. Thêm userId người khác không làm lộ đơn của người khác: request bị chặn hoặc vẫn trả tập thuộc actor.

## Findings cần sửa

| Issue | Mức độ | Phát hiện | Boundary cần xử lý |
| --- | --- | --- | --- |
| IL-096 | High | Đổi ca không có người duyệt; không actor nào có shift:write để định nghĩa ca | Policy/provisioning role + domain + scope; phải xác minh cả quyền duyệt và phân ca, không cấp toàn quyền để vượt test |
| IL-070 | High | Hai đơn PENDING tác động cùng cặp ca | Ràng buộc nghiệp vụ/giao dịch khi gửi đổi ca; idempotency key không thay thế kiểm đơn đang hiệu lực |
| IL-104 | Medium | DELETE lịch khai báo date-time nhưng chỉ date hoạt động | Backend binding và OpenAPI generated của DELETE; GET đã sửa vẫn đạt |
| IL-107 | Medium | GET lịch thiếu ngày bắt buộc trả 500 và thông báo kỹ thuật | Global error handling/validation; trả lỗi request phù hợp |

IL-096 tăng Recurrence 3; IL-070 tăng 1; IL-104 tăng 1 ở boundary DELETE; IL-107 mới. Không sửa code hay nới quyền trong task kiểm thử.

## Bằng chứng và giới hạn

- Artifact riêng tại `.local-backups/schedule-flow-qa-20261126/`: `matrix.json`, `matrix-summary.json`, `swap.json`, `swap-summary.json`, `update-basic.json`, `update-summary.json`, `ui-result.json`, `ui-actions-result.json`, `ui-swap-result.json`, `ui-form-result.json`, `final-check.json`. Token/mật khẩu chỉ nằm trong file private, không chép vào báo cáo.
- Không chạy lại unit suite/build vì không thay mã ứng dụng. Dùng API/MySQL runtime và Chrome trên image đã triển khai; báo cáo không phải review độc lập hoặc nghiệm thu toàn bộ hệ thống.
- Đã đóng tab và dừng hai container QA sau hậu kiểm; giữ database clone và evidence để tái hiện. Các dịch vụ nguồn tiếp tục hoạt động.
- Không dựng được ca đêm/ca gãy qua API hiện hành: cả 20 actor không có shift:write, Admin POST tạo ca QA trả 403. Không chèn ca trực tiếp vào DB hoặc cấp quyền mới để làm test qua. Chưa kiểm cạnh tranh đồng thời, giới hạn định biên và tác động tính công/lương sau đổi ca.
- Lịch cá nhân đã đạt trong phạm vi dữ liệu/điều hướng được thử. **Luồng đổi ca chưa đạt trọn chuỗi** do thiếu quyền phê duyệt và còn vấn đề đơn chờ trùng; cần sửa rồi chạy lại với actor được cấp grant đúng scope.

## Hậu kiểm bản sửa — SCHEDULE-ROLE-DOMAIN-FIX-20261127

### Quyền và cách sửa

- Manager cấp 1 HR/PAYROLL/TECH/BUSINESS nhận `shift:swap_approve` trên phòng trực tiếp được giao; `schedule:assign` cùng scope, riêng HR giữ tenant. Director BUSINESS cấp 1 nhận hai quyền tại chi nhánh được giao; GENERAL cấp 2 nhận tenant. HR manager là người định nghĩa mẫu ca (`shift:write`). Nhân viên/thực tập sinh/Admin IT không nhận các quyền quản lý bổ sung.
- Quyền được materialize qua RbacService, không bypass kiểm scope hoặc suy từ chức danh. Script `scripts/testing/refresh_schedule_role_grants_20261127.mjs` kiểm UUID/V83/20 user/6 chức danh, sao lưu rồi provision lại chính role/cấp của 8 quản lý. Catalog domain/permission và định danh user không đổi.
- Gửi đổi ca kiểm PENDING của cả hai lịch nguồn sau khi giữ khóa tháng DB tới commit. Khóa dùng chung với quyết định duyệt, chống cả request khác idempotency key và lời mời ngược. Không tự xóa đơn trùng lịch sử. Người gửi/người được mời không được tự duyệt hoặc từ chối bằng quyền quản lý; UI đồng bộ điều kiện này.
- DELETE lịch dùng LocalDate ISO DATE, OpenAPI sinh lại format `date`. Thiếu query bắt buộc trả 400 VAL_001 thay vì 500/thông báo kiểu Java.

### Bằng chứng đã đạt

- **18 test / 6 lớp đạt**, không skip/failure/error: ScheduleRoleDomainFixTest 2, ShiftSwapGuardTest 4, ScheduleDateContractTest 6, AttendanceRoleDomainFixTest 2, RoleDomainPermissionPolicyTest 3, OpenApiGeneratorTest 1. Docker Maven/Java 25, target volume riêng `schedule-fix-test-target-20261127`; backend và frontend build thành công.
- **99 request API** kiểm grant/action/date/queue/duyệt và thêm **8 request đồng thời** khác key: đúng 1 trả 200 tạo đơn, 7 trả 400; DB chỉ 1 PENDING. Gửi lại sau đó hoặc gửi ngược từ người được mời đều 400. Người ngoài scope/nhân viên/thực tập sinh/Admin IT duyệt đều 403. HR tạo được mẫu ca đêm, 19 actor khác tạo mẫu ca bị 403.
- Đơn 8: chặn duyệt trước xác nhận đồng nghiệp; sau peer-accept, manager HN duyệt thành công, hai lịch ngày 03/12 đổi từ 5/6 sang 6/5. Duyệt lại bị chặn.
- **149 request ma trận / 20 actor**: bốn khoảng ngày và filter userId; tập ID lịch khớp DB/grant concrete, không có dòng ngoài scope. Thiếu ngày và sai định dạng đều trả 400. Khoảng ngày ngược vẫn 200/rỗng như hành vi cũ.
- **35 request bổ sung**: 7 quản lý còn lại duyệt thành công trên nhân viên trong scope (HR, PAYROLL, TECH, phòng con, HCM, giám đốc chi nhánh, CEO), kết hợp manager HN thành đủ 8/8 người quản lý. Manager được mời vào đơn 16 bị chặn cả tự duyệt và tự từ chối; đồng nghiệp vẫn xác nhận lời mời được.
- **16 request ca gãy/rollback**: thiếu ca gốc khi có nhiều ca bị 400; đổi ca ngày giữ ca đêm riêng; vượt định biên hoàn tác cả trạng thái và lịch (đơn vẫn PENDING, ca gốc vẫn 5). Quy tắc định biên QA được phục hồi sau thử.
- **Chrome 20 actor**: 19 tài khoản nghiệp vụ mở lịch cá nhân, tên ca/ghi chú khớp chính chủ; Admin IT bị guard chặn; không có lịch người khác hiển thị sau mở rộng grant quản lý.
- **Chrome 8 quản lý**: menu → route phê duyệt → tab đổi ca và màn phân ca đều mở với grant thật. Manager HN bấm Duyệt đơn 7 (đơn đã gửi qua form UI ở lượt QA trước), API xác nhận APPROVED, hai lịch ngày 30/11 đổi thành 6/5. Đơn 16 có manager là người được mời hiển thị chờ cấp trên, không có nút tự duyệt/từ chối. HR thấy menu mẫu ca và mẫu ca đêm đã tạo qua API. Hai lỗi assertion trong script UI (tên nút và snapshot không có role row) đã được sửa theo DOM quan sát; không phải lỗi ứng dụng.

### Giới hạn và trạng thái triển khai

- Đã triển khai backend `sha256:48f562cea75a…`, frontend `sha256:1d54cc24dc61…` lên local ngày 27/11, là các image đã kiểm trên clone. Sao lưu nguồn đầy đủ trước deploy và trước cấp lại grant; 8/8 quản lý được provision thành công, catalog/role/domain/chức danh/cấp bổ nhiệm giữ nguyên.
- Smoke qua frontend proxy `:5173`: 20/20 đăng nhập và auth/me thành công; đúng 8 người có quyền duyệt, chỉ HR manager có quyền định nghĩa ca. 13 actor không bị cổng đổi mật khẩu gọi lịch thành công và thiếu ngày trả 400. Bảy actor còn cổng đổi mật khẩu bắt buộc được giữ nguyên, không đổi mật khẩu nguồn để vượt kiểm thử. OpenAPI runtime của DELETE đã là date.
- Nguồn vẫn **20 user / 413 lịch / 3 đơn đổi ca / 6 chức danh**. Hash toàn hàng users (bao gồm credential), lịch, đơn, chức danh, domain_permissions và permissions không đổi. Các bản ghi user_role_levels của 8 quản lý được service tạo lại nên ID/created_at đổi; đã so sánh bộ (user_id, role_id, level) với backup, tất cả giữ nguyên. Assertion hash toàn bảng ban đầu phát hiện đúng thay đổi metadata này; không bỏ qua kiểm role/cấp.
- Dữ liệu thử chỉ nằm trong clone; hai đơn trùng cũ của QA được giữ làm chứng cứ, bản sửa chặn đơn trùng mới. Không coi kết quả là review độc lập hoặc nghiệm thu tính công/lương sau đổi ca. IL-096 vẫn Open cho các workflow ngoài lịch; IL-070 còn Investigating cho boundary lịch sử chưa hậu kiểm (cache số dư phép), riêng duplicate đổi ca đã xác minh khắc phục. IL-104 và IL-107 Resolved.
- Evidence bổ sung trong `.local-backups/schedule-flow-qa-20261126/`: `fix-api-summary.json`, `fix-matrix-summary.json`, `fix-managers-summary.json`, `fix-atomic-summary.json`, `fix-ui-result.json`, `fix-ui-management-summary.json`, `fix-ui-shifts-summary.json`, `fix-source-smoke.json`, `fix-source-check-result.json`, các request tương ứng và snapshot private. Thông tin đăng nhập không đưa vào báo cáo.
- Đã dừng hai container QA sau hậu kiểm; giữ database clone, backup và evidence. Backend/frontend nguồn tiếp tục chạy. Người dùng cần đăng nhập lại để JWT nhận grant mới.
