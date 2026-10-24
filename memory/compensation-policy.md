# Nguồn dữ liệu lương và chế độ nhân viên

## Context

Trước đây `users` giữ mức lương, phụ cấp và lương đóng bảo hiểm nhập trực tiếp; báo cáo lương có tỷ lệ bảo hiểm cố định. Cách này không lưu được quyết định, căn cứ pháp lý và ngày hiệu lực.

## Decision

- Tạo tài khoản chỉ xác lập danh tính, chức danh, chi nhánh và hồ sơ việc làm. Không nhận hoặc cập nhật trường tài chính legacy trên API tạo/sửa nhân viên.
- Lương cá nhân lấy từ `contract_salary_versions` đã được người khác phê duyệt, có ngày hiệu lực và số quyết định.
- Phụ cấp cố định lấy từ chính sách theo chức danh, có ngày hiệu lực và quyết định công ty. Việc một khoản phụ cấp được tính vào căn cứ BH phải có tham chiếu pháp luật.
- Tỷ lệ bảo hiểm lấy từ quy tắc theo ngày hiệu lực và văn bản pháp lý; mức tối thiểu vùng và trần BHTN gắn với chi nhánh; trạng thái tham gia từng quỹ lấy từ hồ sơ tham gia theo hợp đồng của nhân viên.
- Dòng bảng lương lưu ID phiên bản các nguồn, căn cứ đóng, phần người lao động và phần doanh nghiệp. Thiếu nguồn dữ liệu bắt buộc thì từ chối tính, không dùng số mặc định.
- Bản phân công chức danh/chi nhánh được ghi theo phiên bản; migration chỉ snapshot vị trí hiện tại từ ngày triển khai, không dựng lịch sử quá khứ. V35 lưu `migration_date` và `first_revision_period` (đầu tháng tiếp theo) trong `payroll_revision_cutover`; cả tính lương và báo cáo phải đọc cùng mốc này. Payroll dùng bảng công chi tiết ngày của revision đã khóa, chia lương cơ bản và phụ cấp theo `paidHours/standardHours/nominalWorkdays`; lưu từng ngày và ID nguồn ở `payroll_line_segments`. Ngày công chuẩn là toàn tháng theo lịch làm việc và ngày lễ đã đăng ký, kể cả nhân viên vào giữa tháng.
- BH là nghĩa vụ theo tháng: nếu các phiên bản làm đổi căn cứ trong kỳ, yêu cầu hồ sơ kê khai tháng được người có quyền xác nhận, chọn ngày căn cứ và số tham chiếu; backend tự suy amount từ quyết định lương/phụ cấp có hiệu lực, không nhận amount nhập tùy ý. Không có hồ sơ thì payroll từ chối. Số ngày làm việc không hưởng lương = `nominalWorkdays` toàn tháng trừ số ngày trong daily snapshot có `standardHours > 0` và `paidHours > 0`; gồm ngày vắng mặt đã đối soát, nghỉ không lương đã duyệt và ngày trước/sau thời hạn làm việc trong tháng. Từ 14 ngày trở lên thì tiền đóng BH tháng bằng 0 theo hướng dẫn BHXH; ngày hưởng lương một phần không tính là ngày hoàn toàn không lương.
- Lương tăng ca cần chính sách theo loại ngày và giờ có hiệu lực; payroll hiện từ chối kỳ có OT thay vì dùng đơn giá cố định. Không trừ phạt tiền tự động theo phút đi muộn.
- Quy tắc tỷ lệ BH và lương tối thiểu vùng do migration có căn cứ pháp luật phát hành; giao diện chỉ đọc, không có API để người dùng tự sửa các mức pháp định.
- Chính sách phụ cấp theo chức danh và quy tắc bảo hiểm/lương vùng là quyết định chung của công ty hoặc văn bản pháp luật nên người có grant đọc lương/chế độ phù hợp được xem bảng quy tắc toàn công ty. Lịch sử lương và hồ sơ tham gia của từng nhân viên vẫn bắt buộc kiểm tra `DataScopeService.canAccessUser` theo đúng permission; endpoint chọn nhân viên chỉ trả tên và ID trong hợp các phạm vi grant được cấp.
- Quyết định công ty mẫu `QD-DEMO-PC-2026-01` quy định mức phụ cấp cho các chức danh được seed, từ 0 đến 3 triệu đồng/tháng; đây là chính sách demo của doanh nghiệp, không phải mức Nhà nước. Phụ cấp chức danh cố định được tính vào căn cứ bảo hiểm theo Điều 7 Nghị định 158/2025/NĐ-CP.
- Tạm ứng đã duyệt được chụp vào dòng revision lương, trừ khỏi thực nhận đúng một lần và đối chiếu lại trước khi duyệt; nếu thay đổi phải tính revision mới. Lệnh chi chỉ được lập từ revision đã duyệt, một order cho mỗi revision. Khi ngân hàng xác nhận thất bại, việc thử lại dùng chính order và lưu bản ghi bất biến của attempt cũ trước khi đặt lại trạng thái; không được ký lệnh khi thiếu cặp khóa tổ chức có thể xác minh.
- Hồ sơ tham gia BH lưu loại hợp đồng, quốc tịch, tình trạng hưởng hưu và thời hạn. Backend suy ra tham gia BHXH/BHYT/BHTN cho lao động Việt Nam theo hợp đồng lao động thông thường hoặc thử việc riêng; các trường hợp nước ngoài, hưởng hưu, hợp đồng ngắn dưới một tháng phải thẩm định riêng và bị từ chối tự động.

## Nguồn pháp lý đã đối chiếu

- [Nghị định 158/2025/NĐ-CP Điều 7 về căn cứ đóng BHXH](https://xaydungchinhsach.chinhphu.vn/toan-van-nghi-dinh-158-2025-nd-cp-quy-dinh-ve-bao-hiem-xa-hoi-bat-buoc-119250629171336803.htm).
- [Luật Việc làm 74/2025/QH15 về BHTN và trần căn cứ theo vùng](https://xaydungchinhsach.chinhphu.vn/toan-van-luat-viec-lam-119250711173403835.htm).
- [Nghị định 293/2025/NĐ-CP về lương tối thiểu vùng từ 01/01/2026](https://xaydungchinhsach.chinhphu.vn/nghi-dinh-so-293-2025-nd-cp-quy-dinh-muc-luong-toi-thieu-doi-voi-nguoi-lao-dong-lam-viec-theo-hop-dong-lao-dong-119251110172808433.htm).
- [BHXH Việt Nam về các tỷ lệ thông thường](https://baohiemxahoi.gov.vn/gioithieu/Pages/gioi-thieu-chung.aspx?CateID=0&ItemID=24900) và [trần BHXH từ 01/07/2026](https://baohiemxahoi.gov.vn/tintuc/Pages/linh-vuc-bao-hiem-xa-hoi.aspx?CateID=168&itemID=26585).
- [Chính phủ về lao động nước ngoài và BHTN](https://chinhsachonline.chinhphu.vn/lao-dong-nuoc-ngoai-duoc-tra-them-1-tien-luong-thay-bao-hiem-that-nghiep-92646.htm); [BHXH Việt Nam về người hưởng lương hưu](https://baohiemxahoi.gov.vn/tintuc/Pages/linh-vuc-bao-hiem-xa-hoi.aspx?CateID=168&ItemID=26532).
- [BHXH Việt Nam giải thích trường hợp bắt đầu làm giữa tháng và ngưỡng 14 ngày](https://baohiemxahoi.gov.vn/chuyen-trang-bhxh-bhyt/tu-van-hoi-dap/Pages/default.aspx?ItemID=180972); [Chính phủ giải thích số ngày làm việc không hưởng lương từ 2026](https://baochinhphu.vn/xac-dinh-dong-bhxh-theo-so-ngay-lam-viec-102260706161543542.htm).

## Reason

Lương và chế độ là quyết định có căn cứ và hiệu lực thời gian, không phải thuộc tính tùy ý của tài khoản. Phiên bản cho phép tái hiện kỳ lương đã tính khi chính sách sau này thay đổi.

## Impact

Trước khi chạy bảng lương sau V35 cần có đủ chính sách phụ cấp, mức vùng đúng địa bàn, hồ sơ tham gia và quyết định lương được duyệt. Các giá trị lương legacy được chuyển sang chờ duyệt, không tự biến thành quyết định được phê duyệt. Kỳ trước cutover không có lịch sử chức danh đáng tin nên không thể tính lại từ snapshot mới. Với kỳ từ tháng đầy đủ đầu tiên sau migration thực tế, báo cáo/xuất lương trong `ReportService` chỉ đọc payroll revision `APPROVED`/`PAID`; nút khóa sổ legacy bị chặn. Các kỳ lịch sử trước đó vẫn dùng snapshot đã khóa của luồng cũ nếu có.
