## 2.1 Phân tích hệ thống

### 2.1.1 Yêu cầu hệ thống

Hệ thống hướng tới việc số hóa toàn diện quy trình quản trị nhân sự, chấm công và tiền lương trong một doanh nghiệp có nhiều chi nhánh và phòng ban chuyên môn. Các yêu cầu đối với hệ thống được phân thành hai nhóm chính: yêu cầu chức năng và yêu cầu phi chức năng.

**Yêu cầu chức năng:**

- **Xác thực và phân quyền tự động:** Hệ thống cho phép người dùng đăng nhập, đổi mật khẩu, khôi phục mật khẩu qua thư điện tử và đăng xuất an toàn. Quyền thao tác và phạm vi xem dữ liệu được tự động xác định dựa trên vai trò hệ thống, chức năng chuyên môn của phòng ban mà nhân sự trực thuộc và phạm vi quản lý đơn vị.
- **Quản trị cơ cấu tổ chức và cấu hình hệ thống:** Quản trị viên có thể quản lý danh sách chi nhánh kèm vùng định vị chấm công, quản lý cây phòng ban gắn với chức năng chuyên môn tương ứng, khởi tạo tài khoản người dùng, thiết lập vai trò và phân quyền, cấu hình ngày nghỉ lễ, ngày làm bù, tham số nhận diện khuôn mặt, giám sát trạng thái vận hành và tra cứu nhật ký kiểm toán.
- **Quản lý hồ sơ nhân sự, chính sách và dữ liệu khuôn mặt:** Bộ phận Nhân sự quản lý hồ sơ nhân viên, tiếp nhận nhân sự mới, thu thập và kiểm tra chất lượng ảnh khuôn mặt mẫu phục vụ chấm công; phối hợp với bộ phận Kế toán – Tiền lương quản lý hợp đồng lương, phụ cấp, bảo hiểm và soạn thảo các văn bản chính sách, quy chế nội bộ trình Ban Giám đốc phê duyệt.
- **Quản lý ca làm việc và chấm công:** Bộ phận Nhân sự thiết lập danh mục khung giờ ca; Trưởng phòng và bộ phận Nhân sự phân công lịch trực theo định biên của từng phòng ban. Nhân viên thực hiện chấm công vào ca và ra ca thông qua xác thực khuôn mặt chống giả mạo kết hợp kiểm tra vị trí trong vùng định vị cho phép, đồng thời xem lại lịch làm việc và lịch sử chấm công cá nhân.
- **Quản lý đơn từ và phê duyệt:** Nhân viên chủ động gửi và theo dõi trực tuyến các loại đơn từ (nghỉ phép theo quỹ phép năm, làm thêm giờ, làm việc từ xa, giải trình chấm công, đổi ca có sự xác nhận hai bên và đơn phát sinh sau kỳ lương). Trưởng phòng hoặc cấp lãnh đạo có thẩm quyền xem xét, phê duyệt hoặc từ chối theo đúng cấp bậc và phạm vi quản lý.
- **Chốt bảng công kỳ, tính lương và chi trả:** Trưởng phòng rà soát và xác nhận bảng công của phòng ban mình; Ban Giám đốc khóa bảng công toàn công ty. Bộ phận Kế toán – Tiền lương căn cứ bảng công đã khóa để tính toán, thẩm tra bảng lương, phối hợp bộ phận Nhân sự xác nhận và trình Ban Giám đốc phê duyệt; tiếp đó lập lệnh chi, ký duyệt để xuất ủy nhiệm chi, đối soát chi trả và xử lý kỳ điều chỉnh nếu có phát sinh sau kỳ lương. Nhân viên có thể tra cứu phiếu lương, chế độ bảo hiểm, chính sách và gửi yêu cầu tạm ứng lương.
- **Hỗ trợ tra cứu qua Trợ lý Chatbot:** Người dùng có thể đặt câu hỏi bằng ngôn ngữ tự nhiên để tra cứu quy chế nội bộ, danh bạ công vụ, lịch làm việc, dữ liệu chấm công, phép năm, thu nhập hoặc khởi tạo một số tác vụ nghiệp vụ trong đúng phạm vi quyền được cấp.
- **Báo cáo, thống kê và kiểm toán:** Trưởng phòng và Ban Giám đốc theo dõi bảng tổng quan, báo cáo thống kê tình hình chấm công, nhân sự và chi phí tiền lương theo phạm vi thẩm quyền; Quản trị viên và Ban Giám đốc tra cứu nhật ký kiểm toán phục vụ đối soát minh bạch.

**Yêu cầu phi chức năng:**

- **Bảo mật và phân quyền chặt chẽ:** Mọi yêu cầu truy cập dữ liệu và thao tác nghiệp vụ đều được kiểm tra quyền ở máy chủ theo đúng vai trò, chức năng phòng ban và phạm vi quản lý; bảo đảm tách bạch nhiệm vụ giữa khối quản trị kỹ thuật với khối điều hành, nhân sự và tài chính.
- **Độ tin cậy trong xác thực sinh trắc học:** Quy trình nhận diện khuôn mặt phải kết hợp kiểm tra người thật chống giả mạo bằng ảnh chụp hoặc màn hình điện thoại, xử lý hợp lý trường hợp đeo kính hoặc khẩu trang và lưu ảnh đối soát.
- **Giao diện trực quan và tương thích đa thiết bị:** Giao diện rõ ràng, đồng bộ tiếng Việt, tự động hiển thị đúng các chức năng theo quyền của từng người dùng và hoạt động ổn định trên cả máy tính lẫn thiết bị di động.
- **Hiệu năng và tốc độ phản hồi:** Thời gian tải trang, xác thực điểm danh và phản hồi của Trợ lý Chatbot bảo đảm nhanh chóng, đáp ứng nhiều người dùng thao tác đồng thời vào đầu và cuối ca làm việc.
- **Khả năng mở rộng và truy vết:** Kiến trúc hệ thống tách biệt rõ các phân hệ nghiệp vụ để dễ bảo trì, nâng cấp; mọi thay đổi quan trọng về hồ sơ, đơn từ, bảng công, bảng lương, lệnh chi và phân quyền đều được ghi nhận nhật ký kiểm toán.

---

### 2.1.2 Xác định tác nhân

Hệ thống phục vụ mô hình một doanh nghiệp duy nhất gồm nhiều chi nhánh và phòng ban chuyên môn, với **5 tác nhân** được tổ chức theo quan hệ kế thừa như sau:

- **Người dùng:** Là tác nhân tổng quát đại diện cho mọi cá nhân có tài khoản truy cập hệ thống, thực hiện các chức năng cơ bản gồm đăng nhập, đổi mật khẩu, khôi phục mật khẩu, đăng xuất và chấm công khuôn mặt khi đến ca.
- **Nhân viên:** Kế thừa từ *Người dùng*, là đối tượng lao động phổ biến nhất trong doanh nghiệp. Nhân viên sử dụng các chức năng tự phục vụ gồm: xem lịch sử chấm công, quản lý đơn từ và lịch làm việc cá nhân, xem hồ sơ và thu nhập cá nhân, gửi yêu cầu tạm ứng lương và tra cứu thông tin qua Trợ lý Chatbot. Ngoài ra, tùy thuộc vào phòng ban chuyên môn được phân công (như phòng Nhân sự hoặc phòng Kế toán – Tiền lương), nhân viên được hệ thống tự động cấp thêm các quyền tác nghiệp chuyên môn tương ứng (quản lý hồ sơ nhân sự, thu thập khuôn mặt mẫu, thiết lập ca, soạn thảo chính sách, tính toán – thẩm tra bảng lương và lập lệnh chi).
- **Trưởng phòng:** Kế thừa từ *Nhân viên*, là người đứng đầu phòng ban chuyên môn. Ngoài các chức năng cá nhân và chuyên môn của phòng ban mình, Trưởng phòng thực hiện phân công ca làm việc theo định biên, theo dõi tình hình chấm công, phê duyệt các loại đơn từ trong phạm vi phòng ban trực tiếp phụ trách, xác nhận bảng công kỳ của phòng ban và xem báo cáo thống kê bộ phận.
- **Giám đốc:** Kế thừa từ *Trưởng phòng*, đại diện cho Ban Giám đốc điều hành cấp chi nhánh hoặc toàn công ty. Giám đốc thực hiện khóa bảng công toàn công ty, phê duyệt bảng lương, ký duyệt lệnh chi lương, phê duyệt điều chỉnh chế độ đãi ngộ, phê duyệt chính sách và cơ cấu tổ chức, đồng thời xem báo cáo điều hành và nhật ký kiểm toán.
- **Quản trị viên:** Kế thừa trực tiếp từ *Người dùng*, chịu trách nhiệm vận hành kỹ thuật cho toàn hệ thống. Quản trị viên quản lý cơ cấu chi nhánh, vùng định vị chấm công, phòng ban, khởi tạo tài khoản, cấu hình vai trò – bộ quyền theo phòng ban, thiết lập ngày lễ và tham số kỹ thuật, giám sát trạng thái hệ thống và tra cứu nhật ký kiểm toán. Theo nguyên tắc tách bạch nhiệm vụ, Quản trị viên không tham gia phê duyệt đơn từ, chốt công hay tính và duyệt bảng lương.

---

### 2.1.3 Biểu đồ Use Case tổng quát

Biểu đồ Use Case tổng quát thể hiện cái nhìn bao quát về các tác nhân, các nhóm chức năng chính của hệ thống và mối liên hệ kế thừa, bao hàm, mở rộng giữa chúng như minh họa tại **Hình 2.1**.

*(Chèn `Hình 2.1: Biểu đồ Use Case Tổng quát` từ tệp [hinh-2-1-usecase-tong-quat.puml](diagrams/usecase/hinh-2-1-usecase-tong-quat.puml))*

Từ biểu đồ tổng quát, các chức năng chính được phân rã chi tiết thành 9 biểu đồ thành phần tương ứng với từng phân hệ và vai trò sử dụng như bảng ánh xạ dưới đây:

| Ký hiệu | Tên biểu đồ chi tiết | Tác nhân tham gia | Nhóm chức năng phân rã từ Hình 2.1 |
| :---: | :--- | :--- | :--- |
| **Hình 2.2** | Đăng nhập - Đổi / Khôi phục mật khẩu | Người dùng *(và 4 vai trò kế thừa)* | Đăng nhập; Đổi / Khôi phục mật khẩu |
| **Hình 2.3** | Điểm danh khuôn mặt | Người dùng, Nhân viên | Điểm danh khuôn mặt (Vào ca, Ra ca) |
| **Hình 2.4** | Quản lý đơn từ và lịch cá nhân | Nhân viên | Quản lý đơn từ và lịch cá nhân; Đề xuất / Xác nhận đổi ca; Gửi đơn giải trình, làm việc từ xa... |
| **Hình 2.5** | Quản lý hồ sơ và thu nhập cá nhân | Nhân viên | Quản lý hồ sơ và thu nhập cá nhân; Gửi yêu cầu tạm ứng lương |
| **Hình 2.6** | Tra cứu qua Trợ lý Chatbot | Nhân viên, Trưởng phòng | Tra cứu qua Trợ lý Chatbot |
| **Hình 2.7** | Quản lý nhân sự phòng ban | Trưởng phòng | Quản lý nhân sự phòng ban; Phân công ca và theo dõi chấm công; Phê duyệt đơn từ; Quản lý nhân sự, khung ca và chính sách; Xác nhận bảng công |
| **Hình 2.8** | Quản lý tiền lương và lệnh chi | Trưởng phòng, Giám đốc | Quản lý tiền lương và lệnh chi; Xác nhận bảng công; Khóa bảng công và phê duyệt bảng lương; Lập kỳ điều chỉnh sau lương |
| **Hình 2.9** | Điều hành và phê duyệt | Giám đốc | Điều hành và phê duyệt; Khóa bảng công và phê duyệt bảng lương; Ký duyệt lệnh chi và phê duyệt chính sách; Xem báo cáo điều hành và kiểm toán |
| **Hình 2.10** | Quản trị hệ thống | Quản trị viên | Quản trị hệ thống; Quản lý cơ cấu chi nhánh - phòng ban; Quản lý vai trò và phân quyền; Cấu hình danh mục, giám sát và kiểm toán |

---

### 2.1.4 Biểu đồ Use Case chi tiết và Kịch bản

#### a) Vai trò Người dùng

##### * Đăng nhập - Đổi / Khôi phục mật khẩu

*(Chèn `Hình 2.2: Biểu đồ Use Case Đăng nhập - Đổi / Khôi phục mật khẩu` từ tệp [hinh-2-2-dang-nhap-tai-khoan.puml](diagrams/usecase/hinh-2-2-dang-nhap-tai-khoan.puml))*

- **Đăng nhập**

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Đăng nhập |
| **Tác nhân chính** | Người dùng (Nhân viên, Trưởng phòng, Giám đốc, Quản trị viên) |
| **Tiền điều kiện** | Người dùng đã được cấp tài khoản hợp lệ và đang ở trạng thái hoạt động trong hệ thống. |
| **Chuỗi sự kiện chính** | • Hệ thống hiển thị giao diện đăng nhập.<br>• Người dùng nhập địa chỉ thư điện tử công vụ và mật khẩu.<br>• Người dùng nhấn nút “Đăng nhập”.<br>• Hệ thống xác thực thông tin, kiểm tra vai trò, chức năng phòng ban và phạm vi quyền tương ứng.<br>• Nếu hợp lệ, hệ thống cấp phiên làm việc, điều hướng vào trang làm việc phù hợp và hiển thị các chức năng được phép sử dụng.<br>• Trường hợp đăng nhập lần đầu, hệ thống yêu cầu người dùng thực hiện đổi mật khẩu bắt buộc trước khi sử dụng các nghiệp vụ khác. |
| **Ngoại lệ** | • Sai thư điện tử hoặc mật khẩu → Hệ thống thông báo: “Tài khoản hoặc mật khẩu không đúng”.<br>• Tài khoản đang bị khóa hoặc ngừng hoạt động → Hệ thống từ chối đăng nhập và thông báo trạng thái tài khoản.<br>• Mất kết nối tới máy chủ → Hệ thống hiển thị thông báo lỗi kết nối và yêu cầu thử lại. |

*Bảng 2.1: Kịch bản Đăng nhập*

- **Đổi / Khôi phục mật khẩu**

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Đổi / Khôi phục mật khẩu |
| **Tác nhân chính** | Người dùng |
| **Tiền điều kiện** | Người dùng đã đăng nhập (khi đổi mật khẩu) hoặc có thư điện tử hợp lệ đã đăng ký (khi khôi phục mật khẩu). |
| **Chuỗi sự kiện chính** | **1. Đổi mật khẩu:**<br>• Người dùng chọn chức năng “Đổi mật khẩu”.<br>• Hệ thống hiển thị biểu mẫu gồm mật khẩu hiện tại, mật khẩu mới và xác nhận mật khẩu mới.<br>• Người dùng nhập đầy đủ thông tin và nhấn “Cập nhật”.<br>• Hệ thống kiểm tra độ mạnh mật khẩu mới, đối chiếu mật khẩu hiện tại, lưu mật khẩu mới và thông báo thành công.<br>**2. Quên và khôi phục mật khẩu:**<br>• Tại màn hình đăng nhập, người dùng chọn “Quên mật khẩu” và nhập địa chỉ thư điện tử.<br>• Hệ thống gửi mã liên kết khôi phục có thời hạn về thư điện tử của người dùng.<br>• Người dùng mở liên kết, nhập mật khẩu mới và xác nhận để hoàn tất khôi phục. |
| **Ngoại lệ** | • Mật khẩu hiện tại không đúng hoặc mật khẩu mới không trùng khớp xác nhận → Hệ thống báo lỗi tương ứng.<br>• Mật khẩu mới không đủ độ dài hoặc không gồm cả chữ và số → Hệ thống từ chối và hướng dẫn nhập lại.<br>• Liên kết khôi phục hết hạn hoặc không hợp lệ → Hệ thống thông báo yêu cầu gửi lại yêu cầu khôi phục. |

*Bảng 2.2: Kịch bản Đổi / Khôi phục mật khẩu*

##### * Điểm danh khuôn mặt

*(Chèn `Hình 2.3: Biểu đồ Use Case Điểm danh khuôn mặt` từ tệp [hinh-2-3-diem-danh-khuon-mat.puml](diagrams/usecase/hinh-2-3-diem-danh-khuon-mat.puml))*

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Điểm danh khuôn mặt (Vào ca / Ra ca) |
| **Tác nhân chính** | Người dùng / Nhân viên |
| **Tiền điều kiện** | Người dùng đã đăng nhập, được phân công ca làm việc hợp lệ, đã có dữ liệu khuôn mặt mẫu và cho phép trình duyệt truy cập máy ảnh cùng định vị. |
| **Chuỗi sự kiện chính** | • Người dùng truy cập màn hình điểm danh và chọn thao tác “Vào ca” hoặc “Ra ca”.<br>• Nếu có nhiều ca làm việc trong ngày, người dùng chọn ca cần điểm danh.<br>• Hệ thống lấy tọa độ vị trí hiện tại và chụp liên tiếp các khung hình khuôn mặt từ máy ảnh.<br>• Hệ thống kiểm tra vị trí có nằm trong bán kính vùng định vị của chi nhánh hay không.<br>• Hệ thống thực hiện kiểm tra người thật chống giả mạo và đối chiếu khuôn mặt với dữ liệu khuôn mặt mẫu đã đăng ký.<br>• Nếu hợp lệ, hệ thống lưu ảnh chụp đối soát, ghi nhận thời điểm, tính trạng thái (đúng giờ, đi muộn, về sớm) và thông báo điểm danh thành công. |
| **Ngoại lệ** | • Vị trí nằm ngoài vùng định vị quy định → Hệ thống từ chối ghi nhận và thông báo khoảng cách vượt quá bán kính cho phép.<br>• Phát hiện ảnh giả mạo qua màn hình hoặc ảnh in → Hệ thống chặn toàn bộ lượt điểm danh và cảnh báo.<br>• Khuôn mặt bị che phủ cả vùng mắt và miệng hoặc không khớp khi đeo phụ kiện → Hệ thống yêu cầu tháo khẩu trang/kính che và chụp lại.<br>• Không có khung hình hợp lệ hoặc mất kết nối dịch vụ nhận diện → Hệ thống thông báo lỗi và gợi ý gửi đơn giải trình công nếu gặp sự cố. |

*Bảng 2.3: Kịch bản Điểm danh khuôn mặt (Vào ca / Ra ca)*

---

#### b) Vai trò Nhân viên

##### * Quản lý đơn từ và lịch cá nhân

*(Chèn `Hình 2.4: Biểu đồ Use Case Quản lý đơn từ và lịch cá nhân` từ tệp [hinh-2-4-don-tu-lich-ca-nhan.puml](diagrams/usecase/hinh-2-4-don-tu-lich-ca-nhan.puml))*

- **Gửi và hủy đơn từ cá nhân**

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Gửi và hủy đơn từ cá nhân |
| **Tác nhân chính** | Nhân viên |
| **Tiền điều kiện** | Nhân viên đã đăng nhập vào hệ thống. |
| **Chuỗi sự kiện chính** | **1. Gửi đơn từ mới:**<br>• Nhân viên mở mục “Đơn từ” và chọn loại đơn cần gửi (nghỉ phép, làm thêm giờ, làm việc từ xa, giải trình công hoặc đơn phát sinh sau kỳ lương).<br>• Nhân viên nhập khoảng thời gian, ca làm việc liên quan, lý do và tài liệu đính kèm (nếu có).<br>• Nếu là đơn nghỉ phép, hệ thống kiểm tra số ngày phép năm khả dụng còn lại.<br>• Nhân viên nhấn “Gửi đơn”; hệ thống lưu đơn ở trạng thái chờ duyệt và gửi thông báo tới cấp quản lý có thẩm quyền.<br>**2. Rút hoặc hủy đơn nghỉ phép:**<br>• Nhân viên chọn đơn nghỉ phép trong danh sách và nhấn “Rút đơn” / “Hủy đơn”.<br>• Nếu đơn đã được phê duyệt, hệ thống yêu cầu nhập lý do hủy đơn trước khi xác nhận.<br>• Hệ thống cập nhật trạng thái đơn và hoàn lại quỹ phép năm tương ứng (nếu kỳ công chưa khóa). |
| **Ngoại lệ** | • Số ngày nghỉ vượt quá quỹ phép khả dụng hoặc thời gian gửi không hợp lệ → Hệ thống từ chối và báo lỗi chi tiết.<br>• Trùng khoảng thời gian với đơn đã tồn tại → Hệ thống cảnh báo không cho tạo trùng.<br>• Kỳ bảng công đã bị khóa → Hệ thống không cho hủy đơn trực tiếp và hướng dẫn lập đơn phát sinh sau kỳ lương. |

*Bảng 2.4: Kịch bản Gửi và hủy đơn từ cá nhân*

- **Đề xuất / Xác nhận đổi ca**

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Đề xuất / Xác nhận đổi ca |
| **Tác nhân chính** | Nhân viên |
| **Tiền điều kiện** | Hai nhân viên đều đã đăng nhập và có lịch ca làm việc hợp lệ trong hệ thống. |
| **Chuỗi sự kiện chính** | • Nhân viên đề xuất chọn ca làm việc của mình, chọn đồng nghiệp và ca muốn đổi cùng lý do, rồi gửi yêu cầu.<br>• Hệ thống gửi lời mời đổi ca tới đồng nghiệp được chọn.<br>• Đồng nghiệp truy cập mục đơn đổi ca, xem thông tin và chọn “Đồng ý” hoặc “Từ chối”.<br>• Nếu đồng nghiệp đồng ý, đơn chuyển sang trạng thái chờ Trưởng phòng phê duyệt.<br>• Sau khi Trưởng phòng duyệt, lịch phân ca của hai nhân viên tự động được cập nhật. |
| **Ngoại lệ** | • Đồng nghiệp từ chối lời mời → Đơn chuyển trạng thái bị từ chối và kết thúc quy trình.<br>• Ca đề xuất đã qua thời điểm làm việc hoặc vi phạm định biên ca khi duyệt → Hệ thống thông báo không thể thực hiện đổi ca. |

*Bảng 2.5: Kịch bản Đề xuất / Xác nhận đổi ca*

##### * Quản lý hồ sơ và thu nhập cá nhân

*(Chèn `Hình 2.5: Biểu đồ Use Case Quản lý hồ sơ và thu nhập cá nhân` từ tệp [hinh-2-5-ho-so-thu-nhap-ca-nhan.puml](diagrams/usecase/hinh-2-5-ho-so-thu-nhap-ca-nhan.puml))*

- **Quản lý hồ sơ và thu nhập cá nhân**

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Quản lý hồ sơ và thu nhập cá nhân |
| **Tác nhân chính** | Nhân viên |
| **Tiền điều kiện** | Nhân viên đã đăng nhập vào hệ thống. |
| **Chuỗi sự kiện chính** | • Nhân viên mở mục “Thông tin cá nhân” để xem họ tên, mã nhân viên, thư điện tử công vụ, phòng ban, chi nhánh và chức danh.<br>• Khi cần thay đổi liên hệ, nhân viên cập nhật số điện thoại và thư điện tử cá nhân rồi nhấn “Lưu”.<br>• Khi cần đổi tài khoản nhận lương, nhân viên chọn ngân hàng từ danh mục chuẩn, nhập số tài khoản, tên chủ tài khoản và lưu lại; hệ thống che bớt ký tự số tài khoản khi hiển thị và ghi nhận nhật ký thay đổi.<br>• Nhân viên mở mục “Lương và bảo hiểm” để xem phiếu lương theo kỳ, thông tin hợp đồng lương, chế độ bảo hiểm và các văn bản chính sách nội bộ. |
| **Ngoại lệ** | • Số điện thoại, thư điện tử hoặc số tài khoản ngân hàng sai định dạng → Hệ thống thông báo lỗi nhập liệu.<br>• Nhân viên cố gắng sửa các trường định danh nhân sự cố định (họ tên, phòng ban, mức lương hợp đồng) → Hệ thống chỉ cho phép đọc và từ chối chỉnh sửa trực tiếp. |

*Bảng 2.6: Kịch bản Quản lý hồ sơ và thu nhập cá nhân*

- **Gửi yêu cầu tạm ứng lương**

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Gửi yêu cầu tạm ứng lương |
| **Tác nhân chính** | Nhân viên |
| **Tiền điều kiện** | Nhân viên đã đăng nhập và có quyền gửi yêu cầu tạm ứng theo chính sách hiện hành. |
| **Chuỗi sự kiện chính** | • Nhân viên truy cập phần tạm ứng trong mục “Lương và bảo hiểm”, xem hạn mức tối đa được phép tạm ứng.<br>• Nhân viên nhập số tiền cần tạm ứng, kỳ lương đối trừ và lý do.<br>• Hệ thống kiểm tra số tiền yêu cầu không vượt quá hạn mức tạm ứng hiệu lực.<br>• Nhân viên xác nhận gửi; hệ thống lưu yêu cầu ở trạng thái chờ phê duyệt và cập nhật danh sách theo dõi trạng thái giải ngân. |
| **Ngoại lệ** | • Số tiền vượt quá hạn mức cho phép hoặc nhỏ hơn mức tối thiểu → Hệ thống báo lỗi và không tiếp nhận yêu cầu.<br>• Chưa cấu hình chính sách hạn mức tạm ứng hiệu lực → Hệ thống thông báo không thể gửi yêu cầu. |

*Bảng 2.7: Kịch bản Gửi yêu cầu tạm ứng lương*

##### * Tra cứu qua Trợ lý Chatbot

*(Chèn `Hình 2.6: Biểu đồ Use Case Tra cứu qua Trợ lý Chatbot` từ tệp [hinh-2-6-tro-ly-chatbot.puml](diagrams/usecase/hinh-2-6-tro-ly-chatbot.puml))*

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Tra cứu qua Trợ lý Chatbot |
| **Tác nhân chính** | Nhân viên, Trưởng phòng |
| **Tiền điều kiện** | Người dùng đã đăng nhập vào hệ thống. |
| **Chuỗi sự kiện chính** | • Người dùng mở cửa sổ Trợ lý Chatbot và nhập câu hỏi bằng tiếng Việt tự nhiên (về quy chế nội bộ, danh bạ công vụ, lịch làm việc, chấm công, phép năm, thu nhập hoặc khởi tạo tác vụ như xin nghỉ/đổi ca).<br>• Hệ thống phân tích ý định, xác định phạm vi quyền dữ liệu của người hỏi (nhân viên chỉ xem dữ liệu cá nhân và danh bạ công khai; Trưởng phòng có thể tra cứu tổng hợp trong phòng ban quản lý).<br>• Hệ thống truy xuất dữ liệu thực tế mới nhất hoặc tài liệu quy chế phù hợp và tổng hợp câu trả lời rõ ràng kèm ngữ cảnh cuộc hội thoại.<br>• Nếu người dùng khởi tạo tác vụ nghiệp vụ qua Chatbot, hệ thống tạo tác vụ xử lý nền và yêu cầu đồng nghiệp xác nhận (nếu cần) trước khi hoàn tất.<br>• Người dùng có thể xem lại các phiên hội thoại đã lưu. |
| **Ngoại lệ** | • Câu hỏi thiếu chủ thể hoặc trùng tên nhiều nhân sự → Chatbot trả về câu hỏi làm rõ và gợi ý lựa chọn phù hợp.<br>• Người dùng hỏi dữ liệu nhạy cảm của cá nhân hoặc phòng ban ngoài thẩm quyền → Hệ thống từ chối cung cấp dữ liệu và giải thích rõ phạm vi quyền.<br>• Mất kết nối tới bộ xử lý ngôn ngữ tự nhiên → Hệ thống tự động chuyển sang phương án tra cứu dự phòng đối với các dữ liệu có cấu trúc. |

*Bảng 2.8: Kịch bản Tra cứu qua Trợ lý Chatbot*

---

#### c) Vai trò Trưởng phòng

##### * Quản lý nhân sự phòng ban

*(Chèn `Hình 2.7: Biểu đồ Use Case Quản lý nhân sự phòng ban` từ tệp [hinh-2-7-quan-ly-nhan-su-phong-ban.puml](diagrams/usecase/hinh-2-7-quan-ly-nhan-su-phong-ban.puml))*

- **Phân công ca và theo dõi chấm công**

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Phân công ca và theo dõi chấm công |
| **Tác nhân chính** | Trưởng phòng |
| **Tiền điều kiện** | Trưởng phòng đã đăng nhập và được giao quản lý phòng ban hợp lệ. |
| **Chuỗi sự kiện chính** | • Trưởng phòng truy cập mục “Phân công ca làm việc”, thiết lập định biên số lượng nhân sự tối đa theo từng ca của phòng ban và gán lịch ca cho từng nhân viên.<br>• Hệ thống kiểm tra đồng thời số lượng đã phân công không vượt quá định biên cho phép.<br>• Trưởng phòng mở mục “Bảng chấm công” để theo dõi trạng thái vào/ra ca, ảnh đối soát, đi muộn, về sớm hoặc vắng mặt của nhân viên trong phòng.<br>• Khi cần, Trưởng phòng có thể thực hiện chốt giờ ra thủ công cho trường hợp đặc biệt hoặc xuất bảng chấm công ra tệp bảng tính để lưu trữ. |
| **Ngoại lệ** | • Số lượng nhân sự phân công vượt quá định biên của ca trong ngày → Hệ thống chặn lưu và thông báo hết suất định biên.<br>• Cố gắng xem hoặc phân công cho nhân sự ngoài phạm vi phòng ban phụ trách → Hệ thống từ chối truy cập. |

*Bảng 2.9: Kịch bản Phân công ca và theo dõi chấm công*

- **Phê duyệt đơn từ**

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Phê duyệt đơn từ |
| **Tác nhân chính** | Trưởng phòng |
| **Tiền điều kiện** | Trưởng phòng đã đăng nhập và có đơn từ đang chờ duyệt thuộc phạm vi phòng ban phụ trách. |
| **Chuỗi sự kiện chính** | • Trưởng phòng truy cập mục “Phê duyệt đơn từ”, lọc danh sách đơn chờ duyệt (nghỉ phép, làm thêm giờ, làm việc từ xa, giải trình công, đổi ca).<br>• Trưởng phòng xem chi tiết thông tin đơn và đối chiếu lịch làm việc.<br>• Hệ thống kiểm tra cấp bậc và thẩm quyền duyệt (không cho phép tự duyệt đơn của chính mình hoặc duyệt ngang cấp).<br>• Trưởng phòng chọn “Phê duyệt” hoặc “Từ chối” kèm ghi chú.<br>• Hệ thống cập nhật trạng thái đơn, đồng bộ dữ liệu sang lịch làm việc hoặc bảng chấm công và gửi thông báo tức thời tới nhân viên. |
| **Ngoại lệ** | • Đơn đổi ca khi duyệt làm vượt quá định biên ca của phòng → Hệ thống báo lỗi và không hoàn tất duyệt.<br>• Đơn thuộc kỳ công đã khóa → Hệ thống chặn duyệt vào kỳ cũ và yêu cầu chuyển sang quy trình tiếp nhận đơn muộn. |

*Bảng 2.10: Kịch bản Phê duyệt đơn từ*

- **Quản lý nhân sự, khung ca và chính sách**

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Quản lý nhân sự, khung ca và chính sách |
| **Tác nhân chính** | Trưởng phòng / Nhân sự thuộc phòng chuyên môn Nhân sự |
| **Tiền điều kiện** | Người dùng đã đăng nhập và được cấp quyền chuyên môn tương ứng với phòng ban Nhân sự. |
| **Chuỗi sự kiện chính** | • Người dùng mở “Hồ sơ nhân sự” để xem danh sách nhân viên, tiếp nhận nhân sự mới, cập nhật thông tin công vụ và thu thập, kiểm tra ảnh khuôn mặt mẫu.<br>• Tại mục “Quản lý khung giờ ca”, người dùng tạo mới hoặc điều chỉnh tên ca, giờ bắt đầu, giờ kết thúc và ca qua đêm.<br>• Tại mục “Tiếp nhận đơn muộn”, người dùng rà soát các đơn phát sinh sau khi đã khóa bảng công để chuyển sang kỳ điều chỉnh lương.<br>• Tại mục “Chính sách và quy chế”, người dùng soạn thảo, cập nhật văn bản quy chế nội bộ và phân loại mức độ hiển thị. |
| **Ngoại lệ** | • Ảnh khuôn mặt mẫu tải lên mờ, có nhiều khuôn mặt hoặc không nhận diện được → Hệ thống từ chối lưu và yêu cầu chụp lại ảnh rõ nét.<br>• Người dùng không thuộc phòng chuyên môn Nhân sự cố gắng truy cập chức năng quản trị nhân sự/khung ca → Hệ thống từ chối truy cập. |

*Bảng 2.11: Kịch bản Quản lý nhân sự, khung ca và chính sách*

##### * Quản lý tiền lương và lệnh chi

*(Chèn `Hình 2.8: Biểu đồ Use Case Quản lý tiền lương và lệnh chi` từ tệp [hinh-2-8-tien-luong-lenh-chi.puml](diagrams/usecase/hinh-2-8-tien-luong-lenh-chi.puml))*

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Chốt bảng công, quản lý tiền lương và lệnh chi |
| **Tác nhân chính** | Trưởng phòng, Giám đốc *(cùng nhân sự phòng chuyên môn Kế toán – Tiền lương và Nhân sự)* |
| **Tiền điều kiện** | Dữ liệu chấm công và đơn từ trong kỳ đã được tổng hợp đầy đủ; người thực hiện có đúng thẩm quyền ở từng bước tách bạch. |
| **Chuỗi sự kiện chính** | • Trưởng phòng kiểm tra bảng công kỳ của phòng ban mình và nhấn “Xác nhận bảng công” (hoặc “Trả lại” nếu phát hiện sai sót).<br>• Sau khi các phòng ban xác nhận xong, Giám đốc thực hiện “Khóa bảng công” toàn công ty.<br>• Nhân sự phòng Kế toán – Tiền lương căn cứ bảng công đã khóa, thông tin hợp đồng lương, phụ cấp, bảo hiểm và tạm ứng để thực hiện “Tính toán bảng lương”.<br>• Một nhân sự khác thuộc phòng Kế toán thực hiện “Thẩm tra bảng lương”; bộ phận Nhân sự thực hiện “Xác nhận nhân sự”; Giám đốc thực hiện “Phê duyệt bảng lương”.<br>• Sau khi bảng lương được duyệt, phòng Kế toán lập lệnh chi lương (kiểm tra tài khoản ngân hàng nhận lương hợp lệ), trình Giám đốc ký duyệt, xuất ủy nhiệm chi và đối soát xác nhận đã chi trả.<br>• Nếu có đơn từ hoặc chênh lệch phát sinh sau kỳ lương, phòng Kế toán lập kỳ điều chỉnh sau lương và thực hiện chu trình xác nhận, phê duyệt, chi trả/thu hồi tương ứng. |
| **Ngoại lệ** | • Còn phòng ban chưa xác nhận bảng công → Hệ thống không cho phép khóa bảng công toàn công ty.<br>• Bảng công chưa khóa → Hệ thống chặn thao tác tính bảng lương.<br>• Người lập bảng lương hoặc người lập lệnh chi tự ý thẩm tra/ký duyệt chính bản ghi do mình tạo → Hệ thống từ chối theo nguyên tắc tách bạch người lập – người kiểm tra – người duyệt.<br>• Tài khoản ngân hàng của nhân viên chưa hợp lệ hoặc chưa xác minh → Hệ thống cảnh báo không cho đưa vào lệnh chi. |

*Bảng 2.12: Kịch bản Chốt bảng công, quản lý tiền lương và lệnh chi*

---

#### d) Vai trò Giám đốc

##### * Điều hành và phê duyệt

*(Chèn `Hình 2.9: Biểu đồ Use Case Điều hành và phê duyệt` từ tệp [hinh-2-9-dieu-hanh-phe-duyet.puml](diagrams/usecase/hinh-2-9-dieu-hanh-phe-duyet.puml))*

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Điều hành và phê duyệt cấp công ty |
| **Tác nhân chính** | Giám đốc |
| **Tiền điều kiện** | Giám đốc đã đăng nhập với quyền điều hành theo chi nhánh hoặc toàn công ty. |
| **Chuỗi sự kiện chính** | • Giám đốc truy cập “Bảng tổng quan điều hành” để theo dõi biểu đồ nhân sự, tỷ lệ đi làm đúng giờ, đi muộn, vắng mặt và tổng quỹ lương theo từng kỳ; có thể xuất báo cáo tổng hợp khi cần.<br>• Giám đốc xem xét và khóa bảng công kỳ toàn công ty, phê duyệt hoặc từ chối bảng lương và kỳ điều chỉnh lương.<br>• Đối với lệnh chi đã lập, Giám đốc thực hiện rà soát tổng giá trị, xác thực chữ ký số và ký duyệt lệnh chi.<br>• Giám đốc phê duyệt các đề xuất điều chỉnh mức lương hợp đồng, chính sách phụ cấp, khai báo bảo hiểm, chính sách nghỉ phép và thay đổi cơ cấu tổ chức.<br>• Giám đốc có thể tra cứu nhật ký kiểm toán các thao tác nghiệp vụ quan trọng trong phạm vi phụ trách. |
| **Ngoại lệ** | • Chữ ký số không hợp lệ hoặc tổng giá trị dòng chi không khớp tổng lệnh chi → Hệ thống từ chối ký duyệt và ghi nhận cảnh báo.<br>• Bảng lương chưa qua bước thẩm tra và xác nhận nhân sự → Hệ thống không cho phép phê duyệt chính thức. |

*Bảng 2.13: Kịch bản Điều hành và phê duyệt cấp công ty*

---

#### e) Vai trò Quản trị viên

##### * Quản trị hệ thống

*(Chèn `Hình 2.10: Biểu đồ Use Case Quản trị hệ thống` từ tệp [hinh-2-10-quan-tri-he-thong.puml](diagrams/usecase/hinh-2-10-quan-tri-he-thong.puml))*

| Thành phần | Nội dung đặc tả |
| :--- | :--- |
| **Tên usecase** | Quản trị cơ cấu tổ chức, phân quyền và cấu hình hệ thống |
| **Tác nhân chính** | Quản trị viên |
| **Tiền điều kiện** | Quản trị viên đã đăng nhập vào tài khoản quản trị kỹ thuật. |
| **Chuỗi sự kiện chính** | • Quản trị viên vào mục “Chi nhánh” để thêm, sửa chi nhánh và cấu hình tọa độ tâm cùng bán kính vùng định vị chấm công trên bản đồ.<br>• Tại mục “Phòng ban”, Quản trị viên thiết lập cây phòng ban trực thuộc chi nhánh, người phụ trách và gắn chức năng chuyên môn cho từng phòng ban.<br>• Tại mục “Quản lý vai trò” và “Thêm tài khoản”, Quản trị viên tạo tài khoản người dùng mới, tùy chỉnh vai trò và thiết lập phạm vi dữ liệu cụ thể cho từng quyền được chọn.<br>• Tại mục “Cấu hình và danh mục”, Quản trị viên quản lý danh sách ngày nghỉ lễ, ngày làm bù và điều chỉnh các tham số kỹ thuật hệ thống (như ngưỡng nhận diện khuôn mặt, chống giả mạo).<br>• Quản trị viên mở “Giám sát hệ thống” để kiểm tra tình trạng kết nối các dịch vụ và tra cứu “Nhật ký kiểm toán” để theo dõi lịch sử thao tác kỹ thuật. |
| **Ngoại lệ** | • Cấu hình vai trò thiếu phạm vi dữ liệu cho một quyền đã chọn → Hệ thống từ chối lưu theo nguyên tắc an toàn mặc định.<br>• Xóa chi nhánh hoặc phòng ban đang có nhân sự trực thuộc → Hệ thống cảnh báo ràng buộc dữ liệu và không cho phép xóa.<br>• Mã chi nhánh, mã phòng ban hoặc thư điện tử tài khoản bị trùng → Hệ thống thông báo trùng lặp và yêu cầu nhập lại. |

*Bảng 2.14: Kịch bản Quản trị cơ cấu tổ chức, phân quyền và cấu hình hệ thống*
