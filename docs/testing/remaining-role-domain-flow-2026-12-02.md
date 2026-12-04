# Kiểm thử bổ sung theo role/domain — 28/11 đến 03/12/2026

## Trạng thái

Đã thực hiện các ca API/UI bổ sung có thể chạy với dữ liệu QA hiện hành; chưa nghiệm thu toàn hệ thống. Các lỗi báo cáo/export, validation, contract, tiền VND và DRAFT đã sửa; quyền được bổ sung theo quyết định user. Đối soát/PAID chờ phản hồi ngân hàng có chữ ký hợp lệ. Ảnh user bị heuristic occlusion từ chối; liveness/GPS/camera thật chưa kiểm.

## Môi trường

- Clone `remaining_flow_qa_20261128` từ clone payroll fix đã có revision tháng 10 APPROVED; giữ bộ 20 actor hiện hành và dữ liệu thử trước đó. Frontend :15179, backend :18086.
- Nguồn `attendance_current` được fingerprint 80 bảng trước task; chỉ đọc để đối chiếu. Dữ liệu mới và thao tác cấu hình nằm trên QA.
- Tiếp tục 02/12 sau Docker ngừng: giữ database/evidence, khởi động lại đúng container và đăng nhập mới. Không chạy lại thao tác ghi đã hoàn tất.
- Kiểm API theo OpenAPI generated, UI bằng Chrome DevTools CLI. Không phải QA độc lập bởi agent khác.
- Bản sửa backend/frontend được build và triển khai local ngày 03/12; backend source lên Flyway V84.
- Image QA backend `c15e72695c30…`, frontend `cfe6785ab3d5…`. Ngày 03/12 khởi động lại cùng container và đăng nhập mới cho lượt UI cuối; không build/deploy code trong task kiểm thử này.

## Kết quả đã có

- Hồ sơ: 20 actor đọc hồ sơ riêng; cập nhật ngân hàng hợp lệ thành công và response che số tài khoản, dữ liệu sai bị 400, intern không được cập nhật. Đã dùng thông tin ngân hàng giả lập QA cho nhân viên 1311, không phải tài khoản nhận tiền thật.
- Phiếu lương/revision: kiểm trên revision APPROVED có 12 dòng; ma trận 20 actor không có phiếu thuộc người khác. Truyền userId khác vào own không đổi chủ dữ liệu. HR manager/maker/checker/CEO đọc được 12 dòng revision; actor khác không được đọc. Giao diện nhân viên 1311 chọn tháng 10 hiển thị thực lĩnh 9.397.500 đồng (định dạng UI), API và database giữ số tiền chi tiết.
- Báo cáo/export: đã đọc XML trong workbook, không chỉ HTTP/MIME/ZIP. Maker/checker xuất lương 200 nhưng chỉ có tiêu đề và tên cột; manager HN/director HCM xuất công tháng 10/11 cũng không có dòng dù dữ liệu tồn tại: IL-112. GET báo cáo lương maker trả 0 dòng, CEO trả 12 dòng. CEO không có grant export nên 403 được phân biệt với lỗi file rỗng.
- Đối chiếu tiền: 12 dòng đều thỏa net = base + allowance + OT - deductions - advance - employee insurance đến cent; tổng segment base/allowance khớp từng dòng. Tổng net revision 244.563.000,24 nhưng báo cáo CEO trả 244.562.999, bằng tổng phần nguyên từng net: bổ sung IL-110. Chưa xác nhận đầy đủ quy tắc tính tiền tất cả ca thực tế hoặc tuân thủ pháp luật từ bộ fixture.
- Tạm ứng số 4: maker lập yêu cầu chi thành PROCESSING sau bổ sung ngân hàng QA; chưa có kết quả ngân hàng ký hợp lệ, không đánh dấu đã chi. 20 actor không ai khởi tạo được khóa ký doanh nghiệp; đây là điểm thiếu người/quy trình cấu hình, không tự gán quyền.
- Cơ cấu: Admin tạo/sửa/xóa chi nhánh và phòng QA thành công; actor ngoài quyền bị chặn. Tọa độ chi nhánh sai và chức danh không tồn tại khi tạo nhân sự trả 500 lộ SQL: IL-111.
- Vai trò: Admin tạo/sửa/xóa role QA chỉ có user:read_own/SCOPE_SELF thành công ngày 02/12; không gán role này cho tài khoản nào. Các probe trước dùng scope không đúng trả 400 là lỗi input kiểm thử, không phải lỗi ứng dụng.
- Chính sách: 3 bản thử ngày 28/11 đã ngừng áp dụng nên GET ngày 02/12 trả 404 là đúng. Admin tạo chính sách 4 qua UI, nhân viên đọc được bản public; sau sửa UI thành private yêu cầu quyền điểm danh và giới hạn phòng 18, chỉ 4 actor phòng 18 và Admin đọc được, 15 actor khác nhận 404. Không suy quyền phòng cha sang phòng con.
- Cấu hình: tạo/xóa ngày nghỉ, loại nghỉ và cập nhật/khôi phục metadata thành công. Audit/monitoring chỉ Admin đọc được trong ma trận đã thử.
- Nhân sự: HR tạo tài khoản QA số 1323 thành công; 20 actor đều bị 403 khi sửa/xóa tài khoản này. Ghi là khoảng trống quyền/workflow cần chốt, không tự mở quyền sửa/xóa cho Admin hoặc HR.
- Đơn muộn/điều chỉnh: danh sách theo quyền hoạt động; chưa có kỳ PAID nên chưa kiểm được trọn chuỗi. Kỳ 10 đã được HR mở lại bằng API, hiện REOPENED revision 2. Probe request sai kiểu nghiệp vụ không được dùng làm bằng chứng đã đi tới gate PAID.

## Giao diện và kiểm tra bổ sung

- Form ngân hàng chính chủ lưu thành công qua UI, GET trả số đã che `******9012`. UserId khác trong GET profile vẫn trả 1311. Không phát sinh giao dịch thật.
- Sáu route Admin: monitoring, audit logs, metadata, branches, departments, roles đều mở được, các request API quan sát trả thành công; không thấy mã ROLE_*/ACTIVE/INACTIVE/SCOPE_* trong nội dung đã quét. CRUD cơ cấu/cấu hình/role có bằng chứng API riêng; mở trang không thay bằng chứng action.
- Sáu request phân ca đồng thời cùng user/ngày/ca: 1 thành công, 5 trả 409, DB đúng 1 lịch. Đây là ca cạnh tranh nhỏ, không phải test tải lớn.
- Ca đêm 7 (22h–06h) đã phân cho user 1311 ngày 03/11. Đơn OT 06h–08h ngày 04/11 nối tiếp ca đêm (ngày neo 03/11) gửi thành công, manager HN duyệt đơn 116 thành công. Request OT không sát ca bị 400 đúng điều kiện. Chưa có chứng từ vào/ra ca đêm để nghiệm thu tính công/lương.
- Khóa tháng 11 gặp hai điều kiện: yêu cầu xác nhận cả phòng QA inactive không có nhân viên (IL-113 cần xác minh quy tắc), rồi attendance ca 5 ngày 04/11 chưa đối soát. Đã xác nhận phòng inactive bằng CEO qua API để phân biệt hai gate; không sửa snapshot hoặc trạng thái SQL.

## Lỗi và các bước bị chặn

| Nhóm | Trạng thái hiện tại | Issue / giới hạn |
| --- | --- | --- |
| Input tọa độ/tham chiếu chức danh | 500 và lộ SQL | IL-111 |
| Báo cáo/xuất Excel | File chỉ có tiêu đề; tập dữ liệu không khớp workflow | IL-112 |
| Tiền và chi lương | Phần lẻ chặn lập chi; báo cáo bỏ phần thập phân | IL-110, Recurrence 1 |
| Contract chính sách | OpenAPI runtime dùng Request lịch nghỉ cho policies | IL-100, Recurrence 1; UI vẫn tạo/sửa được |
| Contract xuất công | OpenAPI date-time nhưng runtime chỉ nhận date | IL-104, Recurrence 2; date-time trả 400 |
| Sửa/xóa nhân sự, khởi tạo khóa ký | 20/20 actor không thực hiện được | IL-096, Recurrence 6; cần xác định chủ trách nhiệm |
| Tập phòng phải xác nhận công | Có phòng inactive không có nhân viên | IL-113, Investigating |
| Chi tạm ứng/ký UNC/đối soát | PROCESSING, chưa có phản hồi ký hợp lệ hoặc khóa doanh nghiệp | Chưa nghiệm thu chi/PAID; không tạo chứng từ ngân hàng giả |
| Đơn muộn/điều chỉnh sau chi | Request hợp lệ bị chặn do chưa có bảng lương thường PAID | Chưa nghiệm thu tính/duyệt/chi chênh lệch |
| Liên kết lịch–công–lương | Phân ca đêm và duyệt OT đạt; thiếu đối soát công để khóa kỳ | Chưa kiểm trọn chuỗi với dữ liệu camera |
| Camera/Face ID | Chờ ảnh user; chưa có enrollment trong cohort QA | Ảnh tĩnh chỉ kiểm đăng ký/trích xuất, không chứng minh liveness/GPS |

Các probe role dùng scope sai, các request đơn muộn thiếu/sai requestKind, và GET bản policy đã inactive được giữ làm lịch sử thao tác; không tính là lỗi ứng dụng. SMTP vẫn tạm bỏ qua theo quyết định user. Tải lớn, phục hồi sau lỗi mạng và bảo mật chuyên sâu chưa có bằng chứng từ đợt này.

## Bảo toàn dữ liệu

- Hậu kiểm ngày 02/12 cả 80 bảng nguồn so với fingerprint đầu task: `changed=[]`. Nguồn giữ 20 user/6 chức danh/0 payroll revision/0 lệnh chi. Đây là đối chiếu dữ liệu, không phải kết quả snapshot QA.
- Kiểm lại ngày 03/12 sau lượt UI phiếu lương: cả 80 bảng vẫn `changed=[]`, cùng số lượng nguồn; evidence `source-check-20261203.json`. Giữ môi trường QA để tiếp tục phần ảnh/camera khi user cung cấp đầu vào.
- Database QA giữ tài khoản 1323, chính sách/lịch/đơn thử và tạm ứng PROCESSING để tái hiện; không sao chép về nguồn. Những file chứa ảnh, token hoặc thông tin ngân hàng thử không đưa vào Git.

## Bằng chứng

`.local-backups/remaining-flow-qa-20261128/`: suite1-2, suite3, suite4/4b/4c/4d, resume-20261202 và các summary. Token, password, SQL dump và thông tin sinh trắc chỉ giữ private, không đưa vào báo cáo.

Bổ sung: reports-comparison-summary, export-summary, các XLSX và `*-cells.json`, contract-gaps, scope-regression-summary, ui-bank-policy-summary, policy-private-summary, ui-admin-summary, concurrency-summary, night-shift-summary, overnight-unconfirmed-summary, financial-reconciliation-20261203, ui-payslip-20261203 và source-check-20261202. Không dùng số lượt API (bao gồm ca âm/lỗi input/thử lại) làm tỷ lệ bao phủ chức năng.

## Hậu kiểm sửa lỗi 03–04/12

- 29 test backend đạt, 0 lỗi: `RemainingBoundaryTest`, `RemainingFlowFixTest`, `RequiredDepartmentsTest`, `ReportExportFilterTest`, `ReportServiceTest`, `OpenApiGeneratorTest`, `PayrollInputAndScopeContractTest`, `PayrollRoleDomainFixTest`, `AdminControllerCreateUserTest`, `RequestAuthorizationContractTest`.
- Clone QA cũ: maker/checker payroll export mỗi 12 dòng; report khớp snapshot APPROVED cũ 244.563.000,24 VND. Attendance export Hà Nội 81 dòng, HCM 54 dòng. Không sửa revision cũ.
- Clone sạch: revision mới 12 dòng net 244.563.000,00 VND; phân đoạn, tổng dòng và tổng lệnh khớp. Chuỗi maker tạo DRAFT → CEO ký → maker xuất UNC đạt; trạng thái `EXPORTED_PENDING_RECONCILIATION`. Không có phản hồi ngân hàng ký số, nên chưa đánh dấu SUCCESS/PAID.
- V84 kiểm trên MySQL: SIGNED thiếu chứng cứ bị CHECK từ chối và không ghi hàng sai. Source local chạy Flyway 84; so fingerprint 80 bảng chỉ `flyway_schema_history` đổi. Source còn 20 user, 6 chức danh; role/domain identity giữ nguyên.
- HR cập nhật/vô hiệu hóa trong scope; DELETE giữ INACTIVE/lịch sử; JWT cũ trả 401. CEO khởi tạo khóa qua UI; Payroll không thấy action; 19 actor khác bị 403; thao tác khởi tạo lặp không ghi đè khóa.
- Sai tọa độ/chức danh trả 400; ảnh bị từ chối trả 400 an toàn; tạo user có ảnh nhưng thiếu vector bị từ chối và không tạo hàng. Ảnh user hiện vẫn bị heuristic occlusion từ chối.
- Evidence chi tiết có thể chứa token/ảnh/bank giả nằm trong `.local-backups/remaining-flow-qa-20261128/`, không đưa vào Git.
