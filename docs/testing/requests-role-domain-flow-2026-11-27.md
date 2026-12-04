# Kiểm thử đơn từ theo system role và domain — 27/11/2026

## Hậu kiểm bản sửa — REQUESTS-ROLE-DOMAIN-FIX-20261127

Phần này cập nhật kết quả sau sửa; các phần QA bên dưới giữ nguyên bằng chứng trước sửa.

| Hạng mục | Kết quả sau sửa |
| --- | --- |
| IL-092: quyền chính sách mở danh sách đơn | Đã chặn: Admin IT GET all trả 403; guard route/tab không mở bằng policy_manage. Test OT-only không đọc lẫn nghỉ hoặc mở rộng scope từ policy. |
| IL-096: thiếu grant | Manager cấp 1 duyệt nghỉ/OT/giải trình trong phòng trực tiếp; director BUSINESS1 trong chi nhánh, GENERAL2 toàn công ty. HR manager đọc/xác định chế độ nghỉ và tiếp nhận đơn muộn ở tenant. |
| Tạm ứng theo xác nhận user | HR/PAYROLL manager1 và staff0 đọc/lập hồ sơ hộ ở tenant; director duyệt theo branch/tenant. Trưởng phòng không duyệt tạm ứng. Không thêm quyền chi tiền/đối soát. |
| Form lập hộ | Bổ sung quyền lập hộ vào whitelist/guard employee selector; chỉ trả id/fullName theo scope. Chặn mượn quyền khác qua query. |
| IL-108: sai Content-Type | Trả 415 VAL_001, thông báo tiếng Việt; multipart hợp lệ vẫn tạo được đơn. |

### Bằng chứng kiểm chứng

- **21 test backend đạt, 0 lỗi/0 thất bại**: RequestRoleDomainFixTest (3), RequestAuthorizationContractTest (5), LeaveAndCorrectionApprovalTest (5), AttendanceRoleDomainFixTest (2), ScheduleRoleDomainFixTest (2), RoleDomainPermissionPolicyTest (3), OpenApiGeneratorTest (1). Container cuối `requests-fix-tests-final` exit 0. OpenAPI sinh bằng test.
- **20 actor × 3 API = 60 kiểm tra** đọc đơn, tạm ứng và queue giải trình; đối chiếu chính xác tập ID nghỉ/tạm ứng với DB theo scope. Hai probe sai/thiếu media type đều 415. Employee selector: 4 HR/Payroll được đọc 20 lựa chọn tối thiểu, 16 actor khác 403.
- **8 quản lý duyệt nghỉ và OT**. HR xác định nghỉ không lương; chưa có xác nhận nhân viên thì 400, sau xác nhận mới duyệt được. Chặn manager phòng cha duyệt phòng con và director duyệt ngoài chi nhánh. Nghỉ 151–158 được APPROVED.
- **6 lượt giải trình** (16–21) được duyệt và đối chiếu DB. HR staff/TECH staff không có attendance lịch sử trong fixture nên chưa kiểm lượt giải trình thành công tương ứng cho HR/TECH manager; không tạo bản công giả.
- Tạm ứng API: 4 hồ sơ do HR/Payroll lập, 3 duyệt và 1 từ chối; actor không có quyền quyết định, khác chi nhánh và tự duyệt bị 403. Phê duyệt không đồng nghĩa đã chi tiền.
- Chrome: 8 quản lý có đủ 3 tab đơn từ/menu/route; 6 actor mở quản lý tạm ứng, 3 actor không quyền bị chuyển đi. HR/Payroll có form lập hộ, không có nút duyệt. HR staff tạo hồ sơ 26 qua form, CEO duyệt và API chính chủ trả APPROVED. Director chi nhánh không có nút tự duyệt hồ sơ của mình. HR mở `/hr/late-requests` không có lỗi tải dữ liệu.
- Backend cuối `3e1d7b72dbeb…`, frontend `1d767ea3a48b…`; build đạt. Probe workflow chạy trên image `af86fc69ab34…`; ma trận quyền/media chạy lại trên image cuối sau sửa selector.
- Evidence private: `.local-backups/requests-flow-qa-20261127/fix-*`; backup/regrant ở `.local-backups/requests-grant-fix-20261127/`. Không ghi token/mật khẩu vào báo cáo.

### Áp dụng local và bảo toàn dữ liệu

- Đã triển khai đúng hai image cuối vào `attendance-core-backend` và `attendance-frontend`; cấp lại 10 bổ nhiệm hiện hành qua API sau backup đầy đủ. Script kiểm UUID/V83/20 user/6 chức danh và giữ nguyên catalog domain/permission.
- Hậu kiểm nguồn qua proxy frontend: 20/20 login và auth/me, grant khớp QA; 39 request đọc của 13 actor không bị cổng đổi mật khẩu đạt. 7 tài khoản vẫn giữ yêu cầu đổi mật khẩu ban đầu, không đổi credential nguồn.
- Hash 52 bảng trước/sau: chỉ `authority_sources`, `permission_grants`, `user_role_levels` thay đổi do provisioning; 49 bảng còn lại không đổi. Bộ `(user_id, role_id, level)`, domain, chức danh và định danh user giữ nguyên. Không có đơn QA hoặc attendance QA được chép sang nguồn.
- Evidence: `fix-source-smoke.json`, `fix-source-before.json`, `fix-source-after.json`; backup nguồn `attendance_current-1795782767406` trong thư mục requests-grant-fix. Người dùng cần đăng xuất/đăng nhập lại để JWT nhận quyền mới.

### Giới hạn và lịch sử kiểm tra còn lại

- Có grant/route tiếp nhận nhưng **chưa nghiệm thu PAID → tiếp nhận → mở kỳ → gửi đơn muộn thành công**, vì thiếu payroll revision PAID hợp lệ. Gate vẫn trả 400 đúng điều kiện. IL-096 giữ Open cho boundary này và các workflow ngoài task.
- Công tác riêng, tệp đính kèm, lập lệnh chi/đối soát ngân hàng và số tiền lương chưa nằm trong phần sửa này. Không dựng chứng từ hoặc PAID bằng SQL.
- Assertion thông báo tự duyệt đổi ca cũ đã được cập nhật và bổ sung kiểm không ghi dữ liệu. Lần chạy bị gián đoạn không dùng làm bằng chứng; bộ cuối exit 0 là kết quả nghiệm thu.

## Phạm vi và môi trường

- Task `REQUESTS-ROLE-DOMAIN-QA-20261127`. Kiểm nghỉ, tăng ca, giải trình, đổi ca; user xác nhận thêm đơn sau kỳ lương và đề nghị tạm ứng. Rà soát khả năng công tác theo contract/UI hiện hành.
- Clone `requests_flow_qa_20261127` từ `attendance_current`, V83, 20 tài khoản, 5 role hiệu lực, 5 domain, 6 chức danh. Backend QA `:18083`, frontend QA `:15176`, dùng image đã sửa lịch: backend `48f562cea75a…`, frontend `1d54cc24dc61…`.
- Đăng nhập thật đủ 20 actor; đổi mật khẩu bắt buộc của 7 actor chỉ trên clone. Giữ nguyên grant, domain, role, cấp bổ nhiệm và chức danh. Không sửa mã ứng dụng, thêm quyền, chèn trạng thái APPROVED/PAID hay tạo chứng từ ngân hàng để vượt kiểm thử.
- API theo OpenAPI generated. Bằng chứng gồm HTTP status/DTO, grant concrete, truy vấn DB chỉ đọc và Chrome. Đây là kiểm thử runtime, không phải review độc lập.

## Quyền thực tế trong cohort

| Nhóm | Tự phục vụ | Quyết định đơn |
| --- | --- | --- |
| 4 thực tập sinh HR/PAYROLL/TECH/BUSINESS | Không có grant gửi các đơn được kiểm; UI chặn các route đơn từ/tạm ứng | Không có |
| Nhân viên HR/PAYROLL/TECH/BUSINESS | Gửi/xem/hủy đơn nghỉ của mình; OT, giải trình, đổi ca, đề nghị tạm ứng | Không có |
| 6 trưởng phòng HR/PAYROLL/TECH/BUSINESS | Có các luồng cá nhân | Duyệt đổi ca phòng trực tiếp; **thiếu duyệt nghỉ/OT/giải trình** |
| Giám đốc BUSINESS cấp 1 | Có các luồng cá nhân | Duyệt đổi ca chi nhánh được giao; **thiếu duyệt nghỉ/OT/giải trình** |
| Giám đốc GENERAL cấp 2 (CEO) | Có các luồng cá nhân | Đọc/xác định chế độ/duyệt nghỉ, OT, giải trình và đổi ca tenant; cấm tự duyệt |
| Admin IT | UI chặn cổng cá nhân nghiệp vụ; API vẫn có các grant tự phục vụ cũ | Không duyệt; grant `leave:policy_manage` đang làm lộ danh sách đơn người khác |

Không actor nào có `salary-advance:approve`, `salary-advance:read` hoặc `timesheet:unlock`. Chức danh không được dùng để suy quyền. Một số API đọc lịch sử riêng của intern trả 200/rỗng dù UI không mở; không coi mảng rỗng là rò dữ liệu hoặc khẳng định mọi endpoint đều trả 403.

## Kết quả API

### Ma trận 20 actor

- **212 request** đọc lịch sử riêng, thử chèn userId khác, queue quản lý, chính sách tạm ứng và đơn muộn. Các danh sách riêng đối chiếu đúng owner/ID trong DB; thêm userId không mở rộng dữ liệu.
- Admin IT GET `/api/v1/leaves/all` trả 200 và 4 đơn của nhân viên khác ngay trên baseline clone: tái hiện IL-092. Người dùng tự phục vụ thông thường không đọc được danh sách toàn công ty; chỉ CEO có queue nghỉ/giải trình nghiệp vụ hợp lệ.
- Các request sau đây dùng thêm fixture qua API, không nằm trong con số 212.

### Nghỉ phép, nghỉ không lương, hủy và từ chối

- **36 request** dựng lịch và gửi đơn theo 20 actor: 16 actor có grant API gửi thành công, 4 intern bị 403. Con số 16 bao gồm Admin có grant tự phục vụ cũ; UI Admin vẫn không mở cổng cá nhân.
- Gửi trùng ngày bị 400. Ngày sai định dạng/ngày đảo bị 400. `userId` người khác ở submit bị bỏ qua, đơn 149 vẫn thuộc người đang đăng nhập; không tạo đơn hộ người khác.
- 19 actor ngoài CEO duyệt đơn 122 đều 403; CEO tự duyệt đơn 130 của mình bị 403. HR manager xác định chế độ nghỉ cũng bị 403 vì thiếu grant này.
- Nghỉ không lương: CEO xác định chế độ; duyệt trước xác nhận của nhân viên bị 400; người khác xác nhận hộ bị 403. Sau chính chủ xác nhận, CEO duyệt đơn 122 thành công; một attendance effect được ghi, ngày 14/12 của user 1311 có `APPROVED_LEAVE`. Duyệt lại bị chặn.
- CEO từ chối đơn 121 với lý do hợp lệ, chính chủ thấy REJECTED và đúng lý do; lý do từ chối rỗng bị 400. User HR hủy đơn 117 đang chờ thành CANCELLED.
- **10 request phép năm**, sau khi hồ sơ quyền lợi QA được xác minh qua API: quỹ user 1312 từ 12 ngày → giữ 1 ngày/còn 11 sau phân loại đơn 132 → duyệt thành công → hủy trả lại đủ 12. DB ngày 15/12 không còn trạng thái nghỉ được duyệt (ABSENT); không tuyên bố đã nghiệm thu số tiền lương sau hủy.
- Tạm ứng có lý do rỗng là hành vi được cả schema và form hiện tại cho phép, không ghi thành lỗi validation. Ngược lại lý do nghỉ/OT/giải trình và lý do từ chối được kiểm là bắt buộc.

### Tăng ca

- **64 request**: 16 actor có grant gửi OT ngày 30/11 với ca được phân, 4 intern bị 403. Kiểm lý do rỗng, quá 4 giờ, ca không được phân, endDate không khớp otEndAt, khoảng trùng đều bị 400.
- 19 actor ngoài CEO không duyệt được; CEO không tự duyệt OT của mình. CEO duyệt đơn 139 của nhân viên thành APPROVED. Đơn giữ đúng ca và khoảng giờ; không tự tạo bản chấm công hay coi đăng ký OT là đã làm thực tế (attendance ngày đó vẫn 0).

### Giải trình công và đổi ca

- **48 request giải trình**: 19 actor không phải chủ bản công bị 403 khi gửi hộ; lý do rỗng và đơn trùng đang chờ bị 400. Chỉ CEO duyệt được đơn 14; giờ vào attendance 2482 đổi đúng thành 08:15 ngày 03/11, trạng thái LATE. Duyệt lại bị chặn. Đơn 15 bị từ chối, lưu và trả đúng lý do; lý do rỗng bị 400.
- **15 request đổi ca**: người gửi không xác nhận thay đồng nghiệp; đồng nghiệp xác nhận đúng lời mời. Director HCM không duyệt được đơn HN; manager HN duyệt đơn 4, hai lịch ngày 17/12 đổi từ 5/6 thành 6/5. Đồng nghiệp từ chối đơn 5 ngày 18/12 thành công; lý do rỗng bị chặn. Đây là kiểm hồi quy bản sửa lịch, không đổi grant trong task.

### Tạm ứng và đơn sau kỳ lương

- **47 request tạm ứng**: 16 actor gửi được đề nghị 100.000 đồng, 4 intern bị 403. Số tiền 0/âm/vượt hạn mức đơn và tháng không hợp lệ bị 400; tạo cho user khác bị 403. Danh sách cá nhân đúng owner.
- **20/20 actor duyệt một đề nghị thật đều 403**, kể cả CEO/HR/Payroll. Đề nghị vẫn PENDING. Không kiểm được bước từ chối/duyệt hợp lệ, lập lệnh chi, chuyển tiền hay khấu trừ do cohort thiếu người có grant; không tự cấp quyền để làm luồng xanh.
- **23 request đơn muộn**: 4 intern bị 403; 16 actor có grant nhận 400 vì chưa có đúng một bảng lương thường đã chi trong kỳ. OT qua ranh giới tháng và lý do rỗng bị 400. DB có hai kỳ công OPEN, không có payroll revision và không có intake nào được tạo.
- Đây là điều kiện chặn đúng trên fixture hiện tại. **Luồng tiếp nhận/ủy quyền/mở lại kỳ và gửi đơn muộn thành công chưa kiểm được**: thiếu dữ liệu PAID và không actor nào có `timesheet:unlock`.

### Công tác và file đính kèm

- OpenAPI/UI hiện chỉ có requestKind LEAVE/OVERTIME cho nhóm đơn nghỉ; không có endpoint/biểu mẫu công tác riêng. Probe BUSINESS_TRIP bị 400. Không suy diễn công tác thành loại nghỉ hay tuyên bố đã test thành công chức năng chưa có contract.
- Chưa nghiệm thu upload/download tệp đính kèm, giới hạn dung lượng, MIME hoặc phạm vi truy cập file.

## Kết quả Chrome

- **20 actor × 3 route cá nhân**: 15 tài khoản nghiệp vụ mở `/employee/leaves`, `/employee/late-requests`, `/employee/compensation`; 4 intern và Admin IT bị guard chuyển về trang hợp lệ. Màn đơn từ có ba tab đúng grant, lý do các đơn đang hiển thị khớp API của chính người dùng, không lộ trạng thái kỹ thuật PENDING/APPROVED/REJECTED/CANCELLED.
- Các alert ở trang đơn muộn là hướng dẫn màu thông tin, không phải lỗi tải trang. Không phân loại mọi phần tử role=alert thành lỗi ứng dụng.
- Form nghỉ rỗng hiển thị lỗi bắt buộc ngày/lý do. Chọn ngày bằng calendar và gửi thực tế tạo đơn **150**, PENDING, owner 1311; modal đóng. CEO từ chối bằng giao diện, form không chấp nhận lý do rỗng; nhân viên tải lại thấy REJECTED và đúng lý do đã nhập.
- Form tạm ứng tạo đề nghị **21**, 150.000 đồng, PENDING. Không có người duyệt trong cohort.
- Form đơn muộn nhận HTTP400, giữ nội dung đã nhập và thông báo không gửi được; UI hiện dùng thông báo chung thay vì nêu rõ điều kiện thiếu kỳ lương đã chi.
- **8 quản lý đã kiểm UI**: CEO có các tab nghỉ/OT, đổi ca và giải trình; 7 manager/director còn lại chỉ có tab đổi ca. Đây là biểu hiện đúng của grant đang thiếu ở IL-096, không phải lỗi tab bị ẩn dù có quyền. Không có banner lỗi tải ở các màn quản lý được kiểm.

## Findings và giới hạn

| Issue | Mức | Kết quả cần xử lý |
| --- | --- | --- |
| IL-092 | High | Admin IT đọc được đơn nghỉ của nhân viên khác nhờ quyền quản lý chính sách; recurrence 1 |
| IL-096 | High | HR/manager/director chi nhánh thiếu quyền duyệt nghỉ/OT/giải trình; không có người đọc/duyệt tạm ứng hoặc tiếp nhận đơn muộn; recurrence 4 |
| IL-108 | Medium | Sai Content-Type của POST gửi nghỉ trả 500 SYS_001 thay vì lỗi request 415; multipart hợp lệ hoạt động |

Không phát hiện đơn nghỉ/OT trùng mới được chấp nhận trong các trường hợp đã thử; không mở lại IL-070 chỉ vì issue cũ vẫn tồn tại. Chưa kiểm race cho nghỉ/OT/tạm ứng, cạnh tranh khóa kỳ, ngày lễ/cuối tuần/OT đêm, phép vượt quỹ nhiều năm, tệp đính kèm hoặc tác động tới bảng lương/chi trả. Công tác chưa có contract; đơn muộn thành công và tạm ứng sau bước gửi bị chặn như mô tả, không được tính PASS trọn luồng.

## Bảo toàn nguồn và bằng chứng

- Hậu kiểm hash **52 bảng nguồn: không bảng nào thay đổi**. Nguồn vẫn 20 user, 4 đơn nghỉ/OT, 3 giải trình, 3 đổi ca, 1 tạm ứng và 0 đơn muộn. Chỉ clone có dữ liệu thử: 20 user, 39 đơn nghỉ/OT, 5 giải trình, 5 đổi ca, 19 tạm ứng, 0 đơn muộn.
- Artifact riêng: `.local-backups/requests-flow-qa-20261127/`, gồm `source-before.json`, `grants.json`, `matrix-summary.json`, `leave-submit-summary.json`, `leave-workflow.json`, `leave-completion-summary.json`, `annual-summary.json`, `overtime-summary.json`, `correction-summary.json`, `advance-summary.json`, `late-summary.json`, `swap-summary.json`, `validation-probe.json`, `ui-matrix-summary.json`, `ui-form-result.json`, `ui-review-result.json`, `ui-advance-result.json`, `ui-late-result.json`, `final-check.json`.
- Giữ các attempt chẩn đoán của script: media type thiếu/sai, giả định intern phải 403 ở mọi GET, field từ chối chưa được mô tả trong map OpenAPI, nhập DatePicker chưa commit và selector toast cũ. Sau đó dùng multipart, trường `rejectionReason` theo client hiện hành, chọn calendar và quan sát toast thực. Không tính các lỗi selector/giả định của script thành lỗi ứng dụng.
- Không chạy lại unit/build vì task không sửa mã ứng dụng. Không tạo commit. Token, mật khẩu và dump chỉ lưu private, không đưa vào báo cáo.
- Kết quả tab quản lý lưu tại `ui-managers-summary.json`. Đã đóng các tab QA và dừng backend/frontend QA sau hậu kiểm; giữ clone và evidence để tái hiện, dịch vụ nguồn tiếp tục chạy.
