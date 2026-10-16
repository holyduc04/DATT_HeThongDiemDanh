# Thuật ngữ nghiệp vụ hệ thống chấm công và trả lương

## Danh tính và việc làm

**Doanh nghiệp vận hành:** Pháp nhân duy nhất sở hữu dữ liệu nhân sự và là đơn vị chi trả lương của hệ thống này. Hệ thống không cung cấp chức năng tạo, chọn hoặc cô lập nhiều doanh nghiệp.

**Đơn vị tổ chức (unit):** Một nút trong cơ cấu tổ chức của doanh nghiệp vận hành. Phòng ban là đơn vị trực tiếp; đơn vị cấp cha có thể quản lý cây đơn vị con khi được cấp phạm vi tương ứng.

**Nhân viên (employee):** Thành viên doanh nghiệp có hồ sơ nhân sự và một đợt làm việc hợp lệ.
_Tránh_: dùng “user” để chỉ nhân viên.

**Tài khoản (account):** Danh tính đăng nhập của một người hoặc chủ thể kỹ thuật trong hệ thống một doanh nghiệp.
_Tránh_: dùng “nhân viên” để chỉ tài khoản.

**Thành viên doanh nghiệp (membership):** Bản ghi chuyển tiếp do migration V26 tạo ra khi hệ thống còn chuẩn bị phương án đa doanh nghiệp. Không dùng làm mô hình đích hoặc làm nguồn phân quyền mới.
_Tránh_: dùng “user” cho cả tài khoản và quan hệ lao động.

**Hồ sơ thành viên (membership profile):** Thông tin cá nhân mà một doanh nghiệp quản lý về thành viên của mình, gồm họ tên pháp lý và định danh cần thiết.

**Hồ sơ nhân sự (employment profile):** Định danh nhân viên của một thành viên trong doanh nghiệp, kể cả khi người đó có nhiều đợt làm việc.

**Đợt làm việc (employment spell):** Một giai đoạn người đó làm việc cho cùng doanh nghiệp, từ lúc bắt đầu đến lúc kết thúc; tái tuyển dụng tạo đợt mới.

**Phân công tổ chức (assignment):** Một đoạn thời gian trong đợt làm việc mà nhân viên thuộc một phòng ban và chức danh nhất định.

## Công, lương và chi trả

**Kỳ chuẩn (pay period):** Khoảng thời gian doanh nghiệp dùng để chốt công và tính một kỳ lương.

**Bảng công (timesheet):** Tập dữ liệu công của một doanh nghiệp trong một kỳ chuẩn.

**Bản công (timesheet revision):** Phiên bản nội dung của bảng công được các phòng xác nhận hoặc khóa để làm căn cứ tính lương.

**Đợt lương (payroll run):** Lần xử lý lương trong một kỳ; REGULAR bao phủ doanh nghiệp, ADJUSTMENT chỉ ghi các dòng chênh lệch cần điều chỉnh.

**Bản lương (payroll revision):** Phiên bản số liệu của một đợt lương được kiểm tra và phê duyệt theo quy trình.

**Dòng lương (payroll line):** Số lương tính cho một nhân viên trong một bản lương.

**Quy tắc tính lương doanh nghiệp:** Phần chính sách lương có hiệu lực của doanh nghiệp, được áp dụng cùng quy tắc luật định tương ứng cho một bản lương.

**Quy tắc luật định:** Phiên bản quy tắc thuế hoặc bảo hiểm có hiệu lực theo phạm vi pháp lý áp dụng, tách khỏi phần tùy chỉnh của doanh nghiệp.

**Phân bổ lương (payroll line allocation):** Phần lương của một dòng được quy về phòng ban hoặc chi nhánh theo thời gian phân công.

**Nghĩa vụ chi (payment obligation):** Số tiền dương doanh nghiệp phải trả theo một dòng lương đã duyệt.

**Tài khoản nhận lương:** Tài khoản ngân hàng của chính thành viên được trả lương, được doanh nghiệp xác minh trước khi dùng để chi.

**Tài khoản nguồn:** Tài khoản ngân hàng của doanh nghiệp dùng để trích tiền thực hiện lệnh chi.

**Lệnh chi (disbursement order):** Hồ sơ doanh nghiệp lập và ký để chuyển tiền cho một hoặc nhiều nghĩa vụ chi.

**Ủy quyền ký chi (bank mandate):** Thẩm quyền ký lệnh chi cho một tài khoản nguồn trong thời hạn và hạn mức xác định.

**Dòng lệnh chi (disbursement item):** Chỉ thị thanh toán một nghĩa vụ chi cho người nhận đã xác minh.

**Lệnh chi thay thế (replacement item):** Dòng lệnh chi mới cho cùng nghĩa vụ và cùng người hưởng lương khi dòng trước thất bại dứt khoát, tiền được hoàn trả, hoặc đã hủy với bằng chứng chưa gửi.

**Sổ điều chỉnh âm:** Lịch sử các khoản chênh lệch lương âm và khoản đảo tương ứng, tách khỏi lệnh chuyển tiền.

**Sổ số dư phép:** Lịch sử bất biến của các khoản phép được tích lũy, sử dụng và điều chỉnh cho một thành viên.

**Lời mời gia nhập doanh nghiệp:** Yêu cầu tham gia một doanh nghiệp gửi đến email đã xác minh, có thể tồn tại trước khi người nhận có tài khoản.

## Quyết định và quyền

**Đối tượng phê duyệt (approval subject):** Hồ sơ nghiệp vụ cần một hoặc nhiều quyết định trên các phiên bản nội dung của nó.

**Người tham gia phê duyệt (approval participant):** Người được phân công thực hiện một nhóm nhiệm vụ trong một phiên bản phê duyệt.

**Nhóm nhiệm vụ phê duyệt:** Vai trò của người tham gia trong một lần phê duyệt, như lập, rà soát hoặc xác nhận từ phía người nhận đổi ca.

**Chính sách tách nhiệm vụ (SoD profile):** Quy tắc xác định những nhóm nhiệm vụ phải do người khác nhau thực hiện trong một luồng phê duyệt.

**Nguồn quyền (authority source):** Căn cứ từ vai trò, quyết định hoặc ủy quyền làm phát sinh quyền thao tác có phạm vi.

**Quyền được cấp (permission grant):** Một hành động gắn với phạm vi và nguồn quyền của thành viên doanh nghiệp, hoặc của tài khoản nền tảng trong miền PLATFORM.
