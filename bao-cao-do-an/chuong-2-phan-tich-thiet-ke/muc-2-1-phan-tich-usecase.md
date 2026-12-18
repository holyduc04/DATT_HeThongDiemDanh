## 2.1 Phân tích hệ thống

### 2.1.1 Yêu cầu hệ thống

Hệ thống được xây dựng nhằm tin học hóa toàn diện quy trình quản trị nhân sự, chấm công và tiền lương trong một doanh nghiệp có nhiều chi nhánh và các phòng ban chuyên môn phân tách theo miền nhiệm vụ. Dựa trên khảo sát thực tế quy trình vận hành, các yêu cầu của hệ thống được xác định theo hai nhóm sau đây.

#### a) Yêu cầu chức năng

Các yêu cầu chức năng được phân tách rạch ròi theo năm miền nghiệp vụ và nhóm tác nghiệp dùng chung, ánh xạ trực tiếp sang các ca sử dụng cốt lõi:

- **FR-01 (Xác thực và bảo mật tài khoản):** Mọi tài khoản truy cập hệ thống phải đăng nhập hợp lệ trước khi thao tác nghiệp vụ, được phép đăng xuất an toàn, chủ động đổi mật khẩu hoặc khôi phục mật khẩu qua thư điện tử khi quên.
- **FR-02 (Điểm danh khuôn mặt theo ca và vị trí):** Nhân viên thực hiện điểm danh vào ca và ra ca bằng khuôn mặt kèm kiểm tra người thật chống giả mạo và xác minh vị trí địa lý hợp lệ tại chi nhánh; trường hợp công tác ngoài khu vực quy định được phép gửi yêu cầu chấm công từ xa.
- **FR-03 (Gửi và theo dõi đơn từ cá nhân):** Nhân viên chủ động lập, theo dõi và hủy đơn nghỉ phép theo quỹ phép năm, đơn làm thêm giờ, đơn giải trình công và đề nghị đổi ca với đồng nghiệp; khi kỳ công đã khóa chỉ được gửi đơn bổ sung sau kỳ lương.
- **FR-04 (Tra cứu hồ sơ, thu nhập cá nhân và trợ lý ảo):** Nhân viên xem lịch làm việc cá nhân, lịch sử chấm công, phiếu lương, thông tin bảo hiểm, danh bạ tổ chức, quy chế nội bộ, cập nhật thông tin liên hệ và tài khoản ngân hàng, hỏi đáp qua Trợ lý ảo, đồng thời có thể gửi đề nghị tạm ứng lương hoặc đăng ký cập nhật mẫu khuôn mặt.
- **FR-05 (Phân công ca và phê duyệt đơn từ phòng ban):** Trưởng phòng phân công lịch ca làm việc (bao gồm lịch làm bù) cho nhân sự thuộc phòng mình phụ trách, phê duyệt đơn nghỉ phép, làm thêm giờ, giải trình, đổi ca, chấm công từ xa theo đúng thứ bậc và phạm vi phòng ban, đồng thời hỗ trợ chốt ra ca thủ công khi nhân viên quên.
- **FR-06 (Xác nhận bảng công phòng ban):** Trưởng phòng rà soát số liệu công kỳ của toàn bộ nhân sự trong phòng ban, xác nhận hoàn tất công phòng để chuyển sang bộ phận Nhân sự tổng hợp và xuất báo cáo chấm công phòng ban khi cần.
- **FR-07 (Tiếp nhận nhân sự, thiết lập khung ca và quy chế – miền Nhân sự):** Nhân viên được phân quyền miền Nhân sự tiếp nhận hồ sơ nhân sự mới, xét duyệt mẫu khuôn mặt, thiết lập danh mục khung giờ ca, ngày nghỉ lễ và ngày làm việc đặc biệt, đề xuất quyết định lương hợp đồng, soạn thảo và ban hành quy chế nội bộ, đồng thời nạp tài liệu quy chế vào kho tri thức của Trợ lý ảo.
- **FR-08 (Khóa kỳ công và xác nhận bảng lương vòng Nhân sự – miền Nhân sự):** Nhân viên được phân quyền miền Nhân sự mở kỳ công, kiểm soát tình trạng xác nhận của các phòng ban, trả lại bảng công phòng ban khi phát hiện sai lệch, thực hiện khóa bảng công toàn công ty, tiếp nhận đơn muộn sau kỳ để mở điều chỉnh kỳ công và xác nhận bảng lương vòng Nhân sự trước khi trình Ban Giám đốc.
- **FR-09 (Tính toán, kiểm tra bảng lương và chế độ – miền Tiền lương và Phúc lợi):** Nhân viên được phân quyền miền Tiền lương và Phúc lợi khởi tạo và tính toán bảng lương kỳ chỉ từ dữ liệu bảng công đã khóa, thực hiện kiểm tra chéo độc lập trước khi chuyển vòng xác nhận Nhân sự, cập nhật hồ sơ tham gia bảo hiểm, xử lý đề nghị tạm ứng lương, cũng như lập và tính đợt điều chỉnh lương sau kỳ khi phát sinh biến động.
- **FR-10 (Lập lệnh chi và đối soát thanh toán ngân hàng – miền Tiền lương và Phúc lợi):** Nhân viên được phân quyền miền Tiền lương và Phúc lợi lập lệnh chi cho bảng lương chính thức, khoản tạm ứng và đợt chi bổ sung; xuất tệp ủy nhiệm chi sau khi được ký duyệt, đối soát kết quả thanh toán từ ngân hàng và xác minh chứng từ thu hồi chênh lệch nếu phát sinh hoàn trả.
- **FR-11 (Phê duyệt bảng lương và ký duyệt lệnh chi – miền Điều hành chung):** Giám đốc (theo thẩm quyền chi nhánh hoặc toàn công ty) xem xét phê duyệt hoặc từ chối yêu cầu tính lại đối với bảng lương kỳ và đợt điều chỉnh lương sau khi đã qua kiểm tra chéo và xác nhận vòng Nhân sự, đồng thời thực hiện ký duyệt điện tử bằng chữ ký số đối với các lệnh chi ngân hàng.
- **FR-12 (Phê duyệt vượt cấp, chế độ và báo cáo điều hành – miền Điều hành chung):** Giám đốc phê duyệt đơn từ của Trưởng phòng hoặc đơn vượt cấp theo đúng phạm vi đơn vị, phê duyệt quyết định tăng lương hợp đồng, chính sách phụ cấp, tờ khai bảo hiểm, chính sách tạm ứng – nghỉ phép, cơ cấu tổ chức và theo dõi, xuất báo cáo điều hành tổng hợp.
- **FR-13 (Cấu hình tổ chức, tài khoản và phân quyền – miền Kỹ thuật và Công nghệ):** Quản trị viên thiết lập cơ cấu chi nhánh, cây phòng ban gắn với từng miền nhiệm vụ, danh mục chức danh, tọa độ và ranh giới vị trí chấm công của chi nhánh, khởi tạo tài khoản và cấu hình vai trò – phân quyền theo miền.
- **FR-14 (Cấu hình tham số, giám sát vận hành và kiểm toán – miền Kỹ thuật và Công nghệ):** Quản trị viên cấu hình danh mục dùng chung, thông số ngưỡng nhận diện khuôn mặt (có khả năng khôi phục mặc định khi tinh chỉnh sai), theo dõi trạng thái vận hành các thành phần hệ thống và tra cứu nhật ký kiểm toán.

#### b) Yêu cầu phi chức năng

- **NFR-01 (An toàn và phân quyền chặt chẽ theo miền):** Mọi thao tác nghiệp vụ và truy vấn dữ liệu phải được kiểm tra thẩm quyền ở máy chủ theo đúng vai trò, thứ bậc phê duyệt, miền nhiệm vụ của phòng ban và phạm vi đơn vị; bảo đảm nguyên tắc tách bạch nhiệm vụ giữa khối Quản trị kỹ thuật với các khối Điều hành, Nhân sự và Tiền lương; chặn tuyệt đối tình trạng tự duyệt, duyệt ngang cấp hoặc duyệt chéo phòng ban.
- **NFR-02 (Độ tin cậy xác thực sinh trắc học):** Quy trình điểm danh khuôn mặt phải xử lý qua chuỗi khung hình liên tiếp và kiểm tra người thật chống giả mạo ảnh chụp hoặc màn hình thiết bị, có chính sách xử lý hợp lý trường hợp đeo kính hoặc khẩu trang và lưu ảnh đối soát.
- **NFR-03 (Hiệu năng và tính ổn định):** Thời gian phản hồi khi xác thực điểm danh, tải bảng công và truy vấn Trợ lý ảo phải nhanh chóng, đáp ứng lượng truy cập đồng thời cao vào đầu và cuối ca làm việc.
- **NFR-04 (Giao diện thống nhất và thân thiện):** Giao diện sử dụng tiếng Việt đồng nhất, hiển thị động các phân hệ đúng với quyền hiệu lực của người dùng và sử dụng thuận tiện trên cả máy tính lẫn thiết bị di động.
- **NFR-05 (Khả năng truy vết và bảo trì):** Mọi thao tác nhạy cảm về hồ sơ, đơn từ, mở khóa kỳ công, bảng lương, lệnh chi và thay đổi phân quyền phải được ghi nhận đầy đủ vào nhật ký kiểm toán phục vụ đối soát.

---

### 2.1.2 Xác định tác nhân

Hệ thống áp dụng mô hình một doanh nghiệp đa chi nhánh với cơ chế phân quyền kết hợp giữa **vai trò cơ bản** và **miền nhiệm vụ phòng ban** (năm miền gồm: *Điều hành chung*, *Nhân sự*, *Tiền lương và Phúc lợi*, *Kỹ thuật và Công nghệ*, *Kinh doanh và Vận hành*). Để tránh hiện tượng nạp chồng tác nhân và không tạo thêm vai trò ảo ngoài thiết kế thực tế, hệ thống xác định đúng **5 tác nhân** sau:

1. **Người dùng** *(tác nhân tổng quát trừu tượng)*: Đại diện cho mọi cá nhân có tài khoản hợp lệ trên hệ thống, thực hiện các tác vụ xác thực cơ bản gồm đăng nhập, đăng xuất, đổi mật khẩu và khôi phục mật khẩu.
   1. **Nhân viên** *(kế thừa từ Người dùng)*: Đại diện cho toàn bộ người lao động thuộc mọi phòng ban trong doanh nghiệp (kể cả khối *Kinh doanh và Vận hành*). Mặc định mọi nhân viên đều được sử dụng nhóm chức năng cá nhân (điểm danh, gửi đơn từ, xem lịch – phiếu lương – bảo hiểm, cập nhật liên hệ và hỏi đáp Trợ lý ảo). Khi nhân viên trực thuộc phòng **Nhân sự** hoặc phòng **Kế toán – Tiền lương**, hệ thống tự động cấp thêm quyền chuyên môn tương ứng để thực hiện các ca sử dụng thuộc **miền Nhân sự** hoặc **miền Tiền lương và Phúc lợi** kèm bước kiểm tra phân quyền theo miền.
2. **Trưởng phòng** *(kế thừa từ Nhân viên)*: Là người đứng đầu một phòng ban chuyên môn (áp dụng cho trưởng phòng thuộc tất cả các miền, bao gồm *Kinh doanh và Vận hành*). Ngoài quyền cá nhân và quyền chuyên môn của phòng mình, Trưởng phòng thực hiện phân công ca làm việc, giám sát chấm công, phê duyệt đơn từ phát sinh trong phòng và xác nhận bảng công kỳ của phòng ban.
3. **Giám đốc** *(kế thừa từ Nhân viên)*: Đại diện cho cấp lãnh đạo thuộc **miền Điều hành chung** (Giám đốc Chi nhánh phụ trách chi nhánh và Tổng Giám đốc phụ trách toàn doanh nghiệp). Giám đốc kế thừa các chức năng cá nhân từ *Nhân viên* (không kế thừa các tác vụ tác nghiệp nội bộ phòng như chốt ra ca hộ hay xác nhận bảng công phòng của *Trưởng phòng*) và đảm nhiệm quyền phê duyệt vượt cấp, phê duyệt bảng lương – đợt điều chỉnh, ký duyệt chữ ký số lệnh chi ngân hàng, phê duyệt chế độ – cơ cấu tổ chức và xem báo cáo điều hành tổng hợp. Giám đốc **không** thực hiện khóa kỳ công hay tính toán bảng lương.
4. **Quản trị viên** *(kế thừa trực tiếp từ Người dùng)*: Đại diện cho khối **miền Kỹ thuật và Công nghệ**. Theo nguyên tắc tách bạch nhiệm vụ, Quản trị viên chỉ cấu hình cơ cấu tổ chức, tọa độ chấm công, tài khoản, bộ quyền theo miền, tham số hệ thống, giám sát vận hành và tra cứu nhật ký kiểm toán; không tham gia phê duyệt đơn từ hay xử lý chấm công, tiền lương nghiệp vụ.

---

### 2.1.3 Biểu đồ Use Case tổng quát

Biểu đồ Use Case tổng quát đặt đúng **14 Use Case chính** bên trong **khung ranh giới duy nhất của hệ thống** (không vẽ khung chữ nhật cho từng khối con hay các đường `<<include>>`/`<<extend>>` ở tầng tổng quát theo quy cách Hình 6.3 giáo trình chuẩn) và kết nối trực tiếp tới 5 tác nhân thực tế như thể hiện tại **Hình 2.1**. Việc phân tách trách nhiệm giữa điều hành phòng ban trực tiếp và các miền chuyên môn Nhân sự, Tiền lương, Điều hành chung, Kỹ thuật được đối chiếu tường minh trong bảng truy vết và 7 biểu đồ phân rã chi tiết.

*(Chèn `Hình 2.1: Biểu đồ Use Case Tổng quát` từ tệp [hinh-2-1-usecase-tong-quat.puml](../diagrams/usecase/hinh-2-1-usecase-tong-quat.puml))*

Bảng dưới đây thiết lập ma trận truy vết từ yêu cầu chức năng, các Use Case chính, nhóm miền phụ trách đến 7 biểu đồ phân rã chi tiết:

| Yêu cầu | Mã & Tên Use Case chính | Tác nhân thực hiện | Gói / Miền nghiệp vụ | Biểu đồ chi tiết |
| :---: | :--- | :--- | :--- | :---: |
| **FR-01** | **UC-01:** Xác thực tài khoản | Người dùng | Gói 0: Xác thực tài khoản | **Hình 2.2** |
| **FR-02** | **UC-02:** Điểm danh khuôn mặt | Nhân viên | Gói 1: Nghiệp vụ cá nhân | **Hình 2.3** |
| **FR-03** | **UC-03:** Gửi và theo dõi đơn từ cá nhân | Nhân viên | Gói 1: Nghiệp vụ cá nhân | **Hình 2.3** |
| **FR-04** | **UC-04:** Tra cứu hồ sơ, thu nhập cá nhân và hỏi đáp Trợ lý ảo | Nhân viên | Gói 1: Nghiệp vụ cá nhân | **Hình 2.3** |
| **FR-05** | **UC-05:** Phân công ca và phê duyệt đơn từ phòng ban | Trưởng phòng | Gói 2: Điều hành phòng ban trực tiếp | **Hình 2.4** |
| **FR-06** | **UC-06:** Xác nhận bảng công phòng ban | Trưởng phòng | Gói 2: Điều hành phòng ban trực tiếp | **Hình 2.4** |
| **FR-07** | **UC-07:** Tiếp nhận hồ sơ nhân sự, thiết lập khung ca và quy chế | Nhân viên *(phân quyền miền Nhân sự)* | Gói 3: Nghiệp vụ miền Nhân sự | **Hình 2.5** |
| **FR-08** | **UC-08:** Khóa kỳ công và xác nhận bảng lương vòng Nhân sự | Nhân viên *(phân quyền miền Nhân sự)* | Gói 3: Nghiệp vụ miền Nhân sự | **Hình 2.5** |
| **FR-09** | **UC-09:** Tính toán và kiểm tra bảng lương kỳ | Nhân viên *(phân quyền miền Tiền lương và Phúc lợi)* | Gói 4: Nghiệp vụ miền Tiền lương và Phúc lợi | **Hình 2.6** |
| **FR-10** | **UC-10:** Lập lệnh chi lương và đối soát thanh toán ngân hàng | Nhân viên *(phân quyền miền Tiền lương và Phúc lợi)* | Gói 4: Nghiệp vụ miền Tiền lương và Phúc lợi | **Hình 2.6** |
| **FR-11** | **UC-11:** Phê duyệt bảng lương và ký duyệt lệnh chi ngân hàng | Giám đốc | Gói 5: Nghiệp vụ miền Điều hành chung | **Hình 2.7** |
| **FR-12** | **UC-12:** Phê duyệt đơn vượt cấp, chế độ và xem báo cáo điều hành | Giám đốc | Gói 5: Nghiệp vụ miền Điều hành chung | **Hình 2.7** |
| **FR-13** | **UC-13:** Cấu hình cơ cấu tổ chức, tài khoản và phân quyền theo miền | Quản trị viên | Gói 6: Nghiệp vụ miền Kỹ thuật và Công nghệ | **Hình 2.8** |
| **FR-14** | **UC-14:** Cấu hình tham số hệ thống, giám sát vận hành và tra cứu kiểm toán | Quản trị viên | Gói 6: Nghiệp vụ miền Kỹ thuật và Công nghệ | **Hình 2.8** |

> *(Ghi chú về miền Kinh doanh và Vận hành: Các nhân sự thuộc miền Kinh doanh và Vận hành sử dụng đầy đủ Gói 1 – Nghiệp vụ cá nhân để điểm danh, gửi đơn và tra cứu; Trưởng phòng khối này sử dụng Gói 2 – Điều hành phòng ban trực tiếp để phân ca, duyệt đơn và xác nhận công phòng; không phát sinh quyền chuyên môn Nhân sự, Tiền lương hay Kỹ thuật).*

---

### 2.1.4 Biểu đồ Use Case chi tiết và kịch bản đặc tả

Mỗi nhóm nghiệp vụ được phân rã thành một biểu đồ Use Case chi tiết dùng chung khung ranh giới hệ thống (không đóng khung riêng theo từng gói). Theo quy cách Hình 6.4 và Hình 6.5 của giáo trình chuẩn, bên cạnh Use Case chính ở trung tâm cùng các nhánh kế thừa, mở rộng theo điều kiện và kiểm tra phân quyền theo cấp bậc hoặc miền nhiệm vụ tương ứng, mọi Use Case nghiệp vụ (`UC-02` → `UC-14`) đều thể hiện quan hệ bao hàm bắt buộc `<<include>>` tới *Đăng nhập hệ thống*.

---

#### a) Gói 0: Xác thực tài khoản (`Hình 2.2`)

*(Chèn `Hình 2.2: Biểu đồ Use Case Xác thực tài khoản` từ tệp [hinh-2-2-xac-thuc-tai-khoan.puml](../diagrams/usecase/hinh-2-2-xac-thuc-tai-khoan.puml))*

**Bảng 2.1: Đặc tả UC-01 – Xác thực tài khoản**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-01: Xác thực tài khoản** |
| **Tác nhân chính** | Người dùng |
| **Mô tả** | Người dùng thực hiện đăng nhập vào hệ thống bằng tài khoản được cấp, đăng xuất khi kết thúc phiên làm việc, hoặc thực hiện đổi và khôi phục mật khẩu khi cần thiết. |
| **Tiền điều kiện** | Người dùng đã được Quản trị viên khởi tạo tài khoản hợp lệ và đang ở trạng thái hoạt động. |
| **Hậu điều kiện** | Người dùng truy cập được đúng không gian chức năng theo vai trò và miền phòng ban được cấp, hoặc cập nhật thành công mật khẩu mới / kết thúc phiên an toàn. |
| **Quan hệ nghiệp vụ** | Chuyên biệt hóa: *Đăng nhập hệ thống*, *Đăng xuất hệ thống*; Mở rộng (`<<extend>>`): *Đổi và khôi phục mật khẩu*. |

- **Luồng sự kiện chính (Đăng nhập / Đăng xuất):**
  1. Người dùng truy cập màn hình đăng nhập, nhập tên tài khoản (hoặc địa chỉ thư điện tử công vụ) và mật khẩu.
  2. Hệ thống kiểm tra định dạng dữ liệu đầu vào, đối chiếu thông tin xác thực và kiểm tra trạng thái tài khoản.
  3. Hệ thống tổng hợp bộ quyền hiệu lực từ vai trò, chức danh và miền phòng ban của người dùng, ghi nhận nhật ký đăng nhập và điều hướng tới màn hình chính tương ứng.
  4. Khi kết thúc công việc, người dùng chọn đăng xuất; hệ thống vô hiệu hóa phiên làm việc hiện tại và đưa người dùng về trang đăng nhập.
- **Luồng thay thế:**
  - *4a. Người dùng chọn đổi mật khẩu khi đã đăng nhập:* Nhập mật khẩu hiện tại và mật khẩu mới đáp ứng độ phức tạp quy định; hệ thống xác thực mật khẩu cũ và cập nhật mật khẩu mới.
  - *1a. Người dùng chọn khôi phục mật khẩu:* Nhập thư điện tử công vụ để nhận mã xác thực dùng một lần, nhập mã hợp lệ và thiết lập mật khẩu mới.
- **Luồng ngoại lệ:**
  - *2a.* Sai tên đăng nhập, sai mật khẩu hoặc tài khoản bị khóa: Hệ thống từ chối truy cập, thông báo lỗi rõ ràng và ghi nhận lần đăng nhập thất bại.
  - *1b.* Mất kết nối tới máy chủ xác thực hoặc thư viện gửi thư điện tử: Hệ thống thông báo gián đoạn dịch vụ và cho phép thử lại.

---

#### b) Gói 1: Nghiệp vụ cá nhân (`Hình 2.3`)

*(Chèn `Hình 2.3: Biểu đồ Use Case Nghiệp vụ cá nhân` từ tệp [hinh-2-3-nghiep-vu-ca-nhan.puml](../diagrams/usecase/hinh-2-3-nghiep-vu-ca-nhan.puml))*

**Bảng 2.2: Đặc tả UC-02 – Điểm danh khuôn mặt**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-02: Điểm danh khuôn mặt** |
| **Tác nhân chính** | Nhân viên |
| **Mô tả** | Nhân viên thực hiện chấm công vào ca hoặc ra ca trực tiếp qua máy ảnh kết hợp nhận diện khuôn mặt, kiểm tra chống giả mạo và xác minh vị trí địa lý hợp lệ tại chi nhánh. |
| **Tiền điều kiện** | Nhân viên đã đăng nhập hệ thống, có quyền điểm danh cá nhân, đã đăng ký mẫu khuôn mặt được duyệt và được phân công ca làm việc trong ngày. |
| **Hậu điều kiện** | Bản ghi chấm công vào ca hoặc ra ca được lưu cùng ảnh đối soát, thời gian và trạng thái hợp lệ (đúng giờ, đi muộn hoặc về sớm). |
| **Quan hệ nghiệp vụ** | Chuyên biệt hóa: *Điểm danh vào ca*, *Điểm danh ra ca*; Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Xác thực khuôn mặt và chống giả mạo*, *Kiểm tra vị trí địa lý hợp lệ*; Mở rộng (`<<extend>>`): *Gửi yêu cầu chấm công từ xa*. |

- **Luồng sự kiện chính:**
  1. Nhân viên chọn chức năng điểm danh (vào ca hoặc ra ca) và cấp quyền truy cập máy ảnh cùng vị trí thiết bị.
  2. Hệ thống thực hiện kiểm tra vị trí địa lý hiện tại so với tọa độ và bán kính hợp lệ của chi nhánh trực thuộc.
  3. Hệ thống thu nhận chuỗi khung hình khuôn mặt liên tiếp, thực hiện phân tích chống giả mạo người thật và đối chiếu đặc trưng sinh trắc học với mẫu khuôn mặt gốc của nhân viên.
  4. Khi cả vị trí địa lý và khuôn mặt đều hợp lệ, hệ thống ghi nhận giờ chấm công vào bảng công ngày, lưu ảnh đối soát và thông báo kết quả thành công.
- **Luồng thay thế:**
  - *2a. Nhân viên làm việc ngoài phạm vi định vị chi nhánh:* Hệ thống cho phép mở rộng sang gửi yêu cầu chấm công từ xa kèm lý do và hình ảnh chứng minh để chuyển Trưởng phòng xét duyệt.
- **Luồng ngoại lệ:**
  - *1a.* Nhân viên chưa có quyền điểm danh hoặc chưa có dữ liệu khuôn mặt mẫu được duyệt: Hệ thống chặn thao tác và hướng dẫn hoàn tất đăng ký mẫu khuôn mặt.
  - *3a.* Phát hiện dấu hiệu giả mạo (ảnh chụp, màn hình thiết bị) hoặc khuôn mặt không trùng khớp: Hệ thống từ chối bản ghi chấm công, cảnh báo và lưu vết kiểm tra.
  - *3b.* Khuôn mặt bị che bởi khẩu trang hoặc kính râm gây thiếu điểm đặc trưng: Hệ thống yêu cầu tháo phụ kiện che mặt và thử lại.
  - *3c.* Lỗi kết nối tới dịch vụ nhận diện khuôn mặt: Hệ thống thông báo lỗi kết nối tạm thời, không ghi nhận bản ghi sai lệch.

**Bảng 2.3: Đặc tả UC-03 – Gửi và theo dõi đơn từ cá nhân**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-03: Gửi và theo dõi đơn từ cá nhân** |
| **Tác nhân chính** | Nhân viên |
| **Mô tả** | Nhân viên lập, gửi, theo dõi trạng thái xử lý hoặc hủy các đơn từ cá nhân gồm đơn nghỉ phép, làm thêm giờ, giải trình chấm công và đề nghị đổi ca với đồng nghiệp. |
| **Tiền điều kiện** | Nhân viên đã đăng nhập và có quyền gửi đơn từ cá nhân. |
| **Hậu điều kiện** | Đơn từ hợp lệ được lưu ở trạng thái chờ duyệt (hoặc chờ đồng nghiệp xác nhận nếu là đổi ca) và gửi thông báo tới người có thẩm quyền. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra quỹ phép và trạng thái kỳ công*; Mở rộng (`<<extend>>`): *Gửi đơn bổ sung sau kỳ công*. |

- **Luồng sự kiện chính:**
  1. Nhân viên chọn loại đơn cần tạo (nghỉ phép, làm thêm giờ, giải trình công hoặc đổi ca) và điền thông tin thời gian, lý do, minh chứng đính kèm.
  2. Hệ thống kiểm tra tính hợp lệ dữ liệu, đối chiếu số dư quỹ phép năm (nếu là nghỉ phép hưởng lương) và kiểm tra trạng thái kỳ công của ngày phát sinh.
  3. Khi hợp lệ, hệ thống tạo đơn với trạng thái chờ xử lý, xác định cấp duyệt tương ứng theo sơ đồ tổ chức và thông báo gửi đơn thành công.
  4. Nhân viên có thể xem danh sách đơn đã gửi, theo dõi tiến trình duyệt hoặc chủ động hủy đơn khi đơn chưa được phê duyệt.
- **Luồng thay thế:**
  - *1a. Đề nghị đổi ca giữa hai nhân viên:* Sau khi người đề nghị gửi yêu cầu, đồng nghiệp được chọn xác nhận đồng ý đổi ca trước khi chuyển Trưởng phòng phê duyệt.
  - *2a. Kỳ công của ngày phát sinh đã bị khóa:* Hệ thống chuyển hướng sang nhánh gửi đơn bổ sung sau kỳ công để bộ phận Nhân sự thẩm định tiếp nhận.
- **Luồng ngoại lệ:**
  - *2b.* Số ngày nghỉ vượt quá quỹ phép còn lại, trùng lịch đơn đã tồn tại hoặc thiếu dữ liệu bắt buộc: Hệ thống từ chối tạo đơn và hiển thị lý do chi tiết.
  - *4a.* Không đủ quyền truy cập đơn của nhân sự khác hoặc kết nối máy chủ gián đoạn: Hệ thống từ chối truy vấn và thông báo lỗi.

**Bảng 2.4: Đặc tả UC-04 – Tra cứu hồ sơ, thu nhập cá nhân và hỏi đáp Trợ lý ảo**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-04: Tra cứu hồ sơ, thu nhập cá nhân và hỏi đáp Trợ lý ảo** |
| **Tác nhân chính** | Nhân viên |
| **Mô tả** | Nhân viên tra cứu lịch làm việc, lịch sử công, phiếu lương, chế độ bảo hiểm, danh bạ công vụ, quy chế nội bộ; cập nhật thông tin liên hệ và tài khoản ngân hàng cá nhân; đồng thời hỏi đáp và tạo tác vụ hỗ trợ qua Trợ lý ảo. |
| **Tiền điều kiện** | Nhân viên đã đăng nhập và có quyền tra cứu và cập nhật thông tin cá nhân. |
| **Hậu điều kiện** | Thông tin cá nhân hoặc tri thức quy chế được hiển thị chính xác đúng phạm vi; thông tin liên hệ/ngân hàng hoặc đề nghị tạm ứng/cập nhật khuôn mặt được lưu nhận. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*; Mở rộng (`<<extend>>`): *Gửi yêu cầu tạm ứng lương*, *Đăng ký hoặc yêu cầu cập nhật mẫu khuôn mặt*. |

- **Luồng sự kiện chính:**
  1. Nhân viên truy cập các mục chức năng cá nhân gồm lịch làm việc, lịch sử công, hồ sơ – thu nhập, danh bạ tổ chức, quy chế nội bộ hoặc khung trò chuyện Trợ lý ảo.
  2. Đối với tra cứu trực tiếp, hệ thống nạp dữ liệu cá nhân của nhân viên (hoặc thông tin công vụ công khai trong danh bạ và quy chế được phép xem) và hiển thị lên giao diện.
  3. Đối với cập nhật liên hệ hoặc tài khoản ngân hàng cá nhân, nhân viên nhập thông tin mới; hệ thống kiểm tra định dạng hợp lệ và lưu cập nhật.
  4. Đối với hỏi đáp Trợ lý ảo, nhân viên đặt câu hỏi bằng tiếng Việt tự nhiên; hệ thống phân tích câu hỏi kết hợp kho tri thức quy chế và dữ liệu trong đúng phạm vi quyền cá nhân để phản hồi kèm nguồn dẫn.
- **Luồng thay thế:**
  - *1a. Nhân viên cần tạm ứng lương giữa kỳ:* Mở rộng chọn gửi yêu cầu tạm ứng lương theo hạn mức chính sách.
  - *1b. Nhân viên cần đăng ký lần đầu hoặc đổi ảnh khuôn mặt mẫu:* Mở rộng chọn tải ảnh khuôn mặt để hệ thống kiểm tra chất lượng và gửi bộ phận Nhân sự duyệt.
- **Luồng ngoại lệ:**
  - *3a.* Số tài khoản ngân hàng, số điện thoại sai định dạng hoặc đề nghị tạm ứng vượt hạn mức cho phép: Hệ thống báo lỗi kiểm tra và không lưu.
  - *4a.* Câu hỏi yêu cầu truy cập dữ liệu nhạy cảm của người khác hoặc vượt phạm vi quyền: Hệ thống từ chối cung cấp dữ liệu và giải thích giới hạn quyền.
  - *4b.* Dịch vụ ngôn ngữ hoặc kết nối mạng gián đoạn: Trợ lý ảo trả về thông báo lỗi kết nối và hướng dẫn tra cứu lại sau.

---

#### c) Gói 2: Điều hành phòng ban trực tiếp (`Hình 2.4`)

*(Chèn `Hình 2.4: Biểu đồ Use Case Điều hành phòng ban trực tiếp` từ tệp [hinh-2-4-dieu-hanh-phong-ban.puml](../diagrams/usecase/hinh-2-4-dieu-hanh-phong-ban.puml))*

**Bảng 2.5: Đặc tả UC-05 – Phân công ca và phê duyệt đơn từ phòng ban**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-05: Phân công ca và phê duyệt đơn từ phòng ban** |
| **Tác nhân chính** | Trưởng phòng |
| **Mô tả** | Trưởng phòng lập lịch phân công ca làm việc cho nhân viên trong phòng ban trực tiếp phụ trách và xem xét phê duyệt hoặc từ chối các đơn nghỉ phép, làm thêm giờ, giải trình, đổi ca và chấm công từ xa của nhân viên cấp dưới cùng phòng. |
| **Tiền điều kiện** | Trưởng phòng đã đăng nhập, được gán phụ trách phòng ban hợp lệ và có các quyền điều hành phòng ban tương ứng. |
| **Hậu điều kiện** | Lịch làm việc của phòng ban được lưu nhận; trạng thái đơn từ được cập nhật và quỹ phép hoặc dữ liệu công ngày tương ứng được đồng bộ. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra thẩm quyền cấp bậc và phạm vi phòng ban*; Mở rộng (`<<extend>>`): *Hỗ trợ chốt ra ca thủ công*. |

- **Luồng sự kiện chính:**
  1. Trưởng phòng mở danh sách lịch phân ca hoặc danh sách đơn từ chờ duyệt của phòng ban mình phụ trách.
  2. Hệ thống kích hoạt kiểm tra thẩm quyền cấp bậc và phạm vi phòng ban, chỉ trả về dữ liệu nhân sự cấp dưới trực thuộc đúng phòng ban của Trưởng phòng.
  3. Đối với phân công ca, Trưởng phòng chọn nhân viên, ngày làm việc và khung giờ ca (bao gồm lịch làm bù); hệ thống kiểm tra không trùng ca hoặc xung đột đơn nghỉ phép đã duyệt rồi lưu lịch phân công.
  4. Đối với duyệt đơn, Trưởng phòng xem chi tiết đơn, nhập ghi chú và chọn phê duyệt hoặc từ chối; hệ thống cập nhật trạng thái đơn, điều chỉnh dữ liệu công hoặc quỹ phép liên quan và gửi thông báo tới nhân viên.
- **Luồng thay thế:**
  - *1a. Nhân viên trong phòng quên chốt ra ca:* Trưởng phòng chọn hỗ trợ chốt ra ca thủ công kèm giờ ra và lý do xác nhận.
- **Luồng ngoại lệ:**
  - *2a.* Phát hiện thao tác tự duyệt, duyệt nhân sự ngang cấp/cấp trên hoặc nhân sự ngoài phòng ban: Hệ thống từ chối ngay và trả về thông báo không đủ thẩm quyền.
  - *3a.* Dữ liệu phân ca trùng lặp hoặc thiếu lý do khi từ chối đơn: Hệ thống cảnh báo và yêu cầu bổ sung.
  - *4a.* Lỗi kết nối cơ sở dữ liệu khi cập nhật trạng thái: Hệ thống hoàn tác giao dịch và thông báo lỗi.

**Bảng 2.6: Đặc tả UC-06 – Xác nhận bảng công phòng ban**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-06: Xác nhận bảng công phòng ban** |
| **Tác nhân chính** | Trưởng phòng |
| **Mô tả** | Trưởng phòng kiểm tra tổng hợp số ngày công chuẩn, giờ làm thêm, đi muộn, về sớm và nghỉ phép của toàn bộ nhân viên trong phòng ban theo kỳ lương, sau đó xác nhận hoàn tất công phòng để chuyển bộ phận Nhân sự khóa kỳ công. |
| **Tiền điều kiện** | Trưởng phòng đã đăng nhập, có quyền xác nhận bảng công phòng ban và kỳ bảng công đang ở trạng thái mở thu thập/xác nhận. |
| **Hậu điều kiện** | Bảng công của phòng ban chuyển sang trạng thái đã xác nhận phòng, lưu vết người và thời điểm xác nhận. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra thẩm quyền cấp bậc và phạm vi phòng ban*; Mở rộng (`<<extend>>`): *Xuất báo cáo chấm công phòng ban*. |

- **Luồng sự kiện chính:**
  1. Trưởng phòng chọn kỳ bảng công cần rà soát của phòng ban mình.
  2. Hệ thống kiểm tra thẩm quyền cấp bậc và phạm vi phòng ban, sau đó tổng hợp chi tiết từng dòng công của nhân viên trong phòng cùng danh sách đơn từ còn tồn đọng chưa duyệt (nếu có).
  3. Trưởng phòng đối chiếu số liệu từng nhân viên, giải quyết hết đơn tồn và bấm xác nhận bảng công phòng ban.
  4. Hệ thống kiểm tra điều kiện hợp lệ, chuyển trạng thái bảng công phòng sang đã xác nhận và ghi nhận dấu vết thời gian.
- **Luồng thay thế:**
  - *3a. Trưởng phòng cần lưu trữ hoặc trình bày số liệu phòng:* Chọn mở rộng xuất báo cáo chấm công phòng ban ra tệp bảng tính.
- **Luồng ngoại lệ:**
  - *2a.* Không có thẩm quyền trên phòng ban được chọn: Hệ thống chặn truy cập.
  - *3b.* Còn đơn từ chờ duyệt trong kỳ của phòng hoặc bảng công đã khóa trước đó: Hệ thống không cho xác nhận và liệt kê các đơn cần xử lý.
  - *4a.* Mất kết nối máy chủ khi lưu xác nhận: Hệ thống báo lỗi và giữ nguyên trạng thái trước đó.

---

#### d) Gói 3: Nghiệp vụ miền Nhân sự (`Hình 2.5`)

*(Chèn `Hình 2.5: Biểu đồ Use Case Nghiệp vụ miền Nhân sự` từ tệp [hinh-2-5-nghiep-vu-mien-nhan-su.puml](../diagrams/usecase/hinh-2-5-nghiep-vu-mien-nhan-su.puml))*

**Bảng 2.7: Đặc tả UC-07 – Tiếp nhận hồ sơ nhân sự, thiết lập khung ca và quy chế**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-07: Tiếp nhận hồ sơ nhân sự, thiết lập khung ca và quy chế** |
| **Tác nhân chính** | Nhân viên *(được phân quyền miền Nhân sự)* |
| **Mô tả** | Nhân viên thuộc phòng Nhân sự thực hiện tiếp nhận và cập nhật hồ sơ nhân sự, duyệt mẫu khuôn mặt, cấu hình khung giờ ca, ngày nghỉ lễ và ngày làm việc đặc biệt, đề xuất mức lương hợp đồng và soạn thảo ban hành quy chế nội bộ. |
| **Tiền điều kiện** | Người thực hiện đã đăng nhập, trực thuộc phòng ban thuộc miền Nhân sự và có các quyền chuyên môn nhân sự tương ứng. |
| **Hậu điều kiện** | Hồ sơ nhân sự, dữ liệu khuôn mặt mẫu, cấu hình khung ca – ngày lễ, đề xuất lương hợp đồng hoặc văn bản quy chế mới được lưu nhận hiệu lực. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra phân quyền miền Nhân sự*; Mở rộng (`<<extend>>`): *Nạp tài liệu quy chế vào kho tri thức Trợ lý ảo*. |

- **Luồng sự kiện chính:**
  1. Nhân viên phòng Nhân sự truy cập phân hệ nghiệp vụ nhân sự (hồ sơ nhân viên, xét duyệt khuôn mặt, khung giờ ca, ngày lễ – làm bù, quyết định lương hợp đồng hoặc văn bản quy chế).
  2. Hệ thống thực hiện kiểm tra phân quyền miền Nhân sự đối với tài khoản đang thao tác.
  3. Tùy tác vụ được chọn, người thực hiện nhập thông tin hồ sơ tiếp nhận mới, duyệt/từ chối ảnh khuôn mặt đăng ký, thiết lập khung giờ ca – ngày nghỉ lễ, lập đề xuất lương hợp đồng trình Ban Giám đốc duyệt hoặc soạn thảo văn bản quy chế.
  4. Hệ thống kiểm tra tính toàn vẹn dữ liệu, lưu bản ghi hiệu lực và ghi nhận nhật ký thao tác.
- **Luồng thay thế:**
  - *3a. Quy chế mới có tệp văn bản đính kèm:* Hệ thống kích hoạt nhánh nạp và phân mảnh nội dung tài liệu vào kho tri thức phục vụ Trợ lý ảo giải đáp cho nhân viên.
- **Luồng ngoại lệ:**
  - *2a.* Nhân viên không thuộc miền Nhân sự hoặc thiếu quyền chuyên môn tương ứng: Hệ thống từ chối thực hiện với lỗi không đủ quyền.
  - *3b.* Trùng mã nhân viên, khung giờ ca không hợp lệ, ngày nghỉ lễ trùng lặp hoặc ảnh khuôn mặt không đạt chuẩn trích xuất đặc trưng: Hệ thống báo lỗi và từ chối lưu.
  - *4a.* Gián đoạn kết nối tới kho lưu trữ tài liệu hoặc dịch vụ phân tích văn bản: Hệ thống lưu bản nháp văn bản và thông báo lỗi nạp tri thức để thử lại.

**Bảng 2.8: Đặc tả UC-08 – Khóa kỳ công và xác nhận bảng lương vòng Nhân sự**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-08: Khóa kỳ công và xác nhận bảng lương vòng Nhân sự** |
| **Tác nhân chính** | Nhân viên *(được phân quyền miền Nhân sự)* |
| **Mô tả** | Nhân viên thuộc phòng Nhân sự mở kỳ công hàng tháng, theo dõi tiến độ xác nhận của các phòng ban, khóa bảng công toàn công ty làm căn cứ tính lương, tiếp nhận đơn phát sinh muộn để mở điều chỉnh kỳ công khi cần và thực hiện xác nhận vòng Nhân sự đối với bảng lương đã được bộ phận Tiền lương kiểm tra. |
| **Tiền điều kiện** | Người thực hiện đã đăng nhập và được cấp đầy đủ quyền chuyên môn miền Nhân sự về kỳ công và xác nhận nhân sự. |
| **Hậu điều kiện** | Kỳ công toàn công ty được khóa cố định (hoặc mở điều chỉnh có kiểm soát); bảng lương kỳ / đợt điều chỉnh chuyển sang trạng thái đã xác nhận Nhân sự để trình Giám đốc duyệt. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra phân quyền miền Nhân sự*; Mở rộng (`<<extend>>`): *Trả lại bảng công phòng ban*, *Tiếp nhận đơn muộn và mở điều chỉnh kỳ công*. |

- **Luồng sự kiện chính:**
  1. Nhân viên phòng Nhân sự mở giao diện quản lý kỳ bảng công hoặc màn hình xác nhận bảng lương vòng Nhân sự.
  2. Hệ thống thực hiện kiểm tra phân quyền miền Nhân sự.
  3. Với quy trình chốt kỳ công: người thực hiện khởi tạo kỳ công tháng, kiểm tra toàn bộ các phòng ban đã xác nhận bảng công phòng, sau đó thực hiện khóa bảng công toàn công ty để cố định số liệu chấm công.
  4. Với quy trình xác nhận bảng lương: sau khi bộ phận Tiền lương hoàn tất tính toán và kiểm tra chéo, nhân viên Nhân sự rà soát số liệu ngày công – phép – chế độ và xác nhận vòng Nhân sự.
- **Luồng thay thế:**
  - *3a. Phát hiện sai sót ở bảng công một phòng ban trước khi khóa:* Nhân viên Nhân sự trả lại bảng công phòng ban kèm lý do để Trưởng phòng kiểm tra và xác nhận lại.
  - *3b. Có đơn bổ sung hợp lệ nộp sau khi kỳ công đã khóa:* Nhân viên Nhân sự tiếp nhận và thẩm định đơn muộn, mở điều chỉnh kỳ công hoặc mở khóa kỳ công có ghi vết lý do để chuyển đầu vào cho bộ phận Tiền lương.
- **Luồng ngoại lệ:**
  - *2a.* Tài khoản không thuộc miền Nhân sự: Hệ thống từ chối truy cập.
  - *3c.* Thực hiện khóa bảng công toàn công ty khi vẫn còn phòng ban chưa xác nhận: Hệ thống chặn thao tác khóa và liệt kê các phòng chưa hoàn tất.
  - *4a.* Bảng lương chưa qua bước kiểm tra chéo của bộ phận Tiền lương: Hệ thống không cho xác nhận vòng Nhân sự.
  - *4b.* Lỗi kết nối máy chủ: Hệ thống hủy thao tác và thông báo thử lại.

---

#### e) Gói 4: Nghiệp vụ miền Tiền lương và Phúc lợi (`Hình 2.6`)

*(Chèn `Hình 2.6: Biểu đồ Use Case Nghiệp vụ miền Tiền lương và Phúc lợi` từ tệp [hinh-2-6-nghiep-vu-mien-tien-luong.puml](../diagrams/usecase/hinh-2-6-nghiep-vu-mien-tien-luong.puml))*

**Bảng 2.9: Đặc tả UC-09 – Tính toán và kiểm tra bảng lương kỳ**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-09: Tính toán và kiểm tra bảng lương kỳ** |
| **Tác nhân chính** | Nhân viên *(được phân quyền miền Tiền lương và Phúc lợi)* |
| **Mô tả** | Nhân viên phòng Kế toán – Tiền lương khởi tạo và chạy tính toán bảng lương từ bảng công đã khóa, thực hiện kiểm tra chéo độc lập trước khi chuyển vòng Nhân sự, cập nhật hồ sơ tham gia bảo hiểm, xử lý đề nghị tạm ứng lương và lập đợt điều chỉnh lương sau kỳ khi phát sinh đơn muộn. |
| **Tiền điều kiện** | Người thực hiện đã đăng nhập, thuộc miền Tiền lương và Phúc lợi; đối với tính lương kỳ thì kỳ công tương ứng phải đang ở trạng thái đã khóa toàn công ty. |
| **Hậu điều kiện** | Bảng lương kỳ (hoặc đợt điều chỉnh lương, hồ sơ bảo hiểm/tạm ứng) được tính toán đầy đủ chi tiết từng nhân viên và hoàn tất kiểm tra chéo để chuyển bước xác nhận Nhân sự. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra phân quyền miền Tiền lương và Phúc lợi*, *Tổng hợp bảng công đã khóa, bảo hiểm, thuế và tạm ứng*; Mở rộng (`<<extend>>`): *Lập và tính đợt điều chỉnh lương sau kỳ*. |

- **Luồng sự kiện chính:**
  1. Nhân viên miền Tiền lương và Phúc lợi chọn kỳ công đã khóa để khởi tạo bảng lương kỳ (hoặc truy cập quản lý bảo hiểm, tạm ứng).
  2. Hệ thống thực hiện kiểm tra phân quyền miền Tiền lương và Phúc lợi (tuyệt đối chặn nhân sự ngoài phòng ban chuyên môn tiền lương).
  3. Hệ thống tự động tổng hợp dữ liệu bảng công đã khóa, mức lương hợp đồng, phụ cấp, tỷ lệ đóng bảo hiểm, thuế thu nhập cá nhân và các khoản tạm ứng cần khấu trừ để tính ra từng dòng phiếu lương.
  4. Một nhân sự kiểm soát độc lập khác trong miền Tiền lương thực hiện rà soát và xác nhận kiểm tra chéo bảng lương để chuyển sang vòng Nhân sự xác nhận.
- **Luồng thay thế:**
  - *1a. Phát sinh đơn bổ sung đã được Nhân sự mở điều chỉnh sau kỳ lương:* Nhân viên Tiền lương lập hồ sơ đợt điều chỉnh lương sau kỳ, chọn các ứng viên đơn muộn/tạm ứng phát sinh và chạy tính toán so sánh chênh lệch với kỳ gốc.
- **Luồng ngoại lệ:**
  - *2a.* Tài khoản không thuộc miền Tiền lương và Phúc lợi: Hệ thống từ chối hoàn toàn quyền thao tác nghiệp vụ tiền lương.
  - *3a.* Bảng công chưa được khóa toàn công ty hoặc nhân viên thiếu thông tin mức lương cơ sở hợp lệ: Hệ thống chặn chạy tính lương và hiển thị danh sách thiếu sót.
  - *4a.* Người thực hiện kiểm tra chéo trùng với người lập bảng lương (vi phạm tách bạch lập – kiểm): Hệ thống chặn xác nhận kiểm tra chéo.
  - *4b.* Mất kết nối khi lưu bảng tính lương: Hệ thống bảo toàn trạng thái trước khi tính và thông báo lỗi.

**Bảng 2.10: Đặc tả UC-10 – Lập lệnh chi lương và đối soát thanh toán ngân hàng**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-10: Lập lệnh chi lương và đối soát thanh toán ngân hàng** |
| **Tác nhân chính** | Nhân viên *(được phân quyền miền Tiền lương và Phúc lợi)* |
| **Mô tả** | Nhân viên miền Tiền lương lập lệnh chi ngân hàng từ bảng lương kỳ, khoản tạm ứng hoặc đợt chi bổ sung đã được Giám đốc phê duyệt; xuất tệp ủy nhiệm chi sau khi Giám đốc ký duyệt và đối soát kết quả chi trả thực tế từ ngân hàng. |
| **Tiền điều kiện** | Người thực hiện đã đăng nhập, có quyền lập lệnh chi và đối soát thuộc miền Tiền lương và Phúc lợi; bảng lương hoặc khoản chi nguồn phải ở trạng thái đã được Giám đốc phê duyệt. |
| **Hậu điều kiện** | Lệnh chi được lập và trình ký duyệt; sau ký duyệt và đối soát ngân hàng, nghĩa vụ thanh toán và phiếu lương của nhân viên chuyển sang trạng thái đã chi trả. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra phân quyền miền Tiền lương và Phúc lợi*; Mở rộng (`<<extend>>`): *Xuất tệp ủy nhiệm chi ngân hàng*, *Xác minh chứng từ thu hồi chênh lệch*. |

- **Luồng sự kiện chính:**
  1. Nhân viên miền Tiền lương chọn bảng lương kỳ, danh sách tạm ứng hoặc đợt điều chỉnh dương đã được Giám đốc phê duyệt để tạo lệnh chi ngân hàng.
  2. Hệ thống thực hiện kiểm tra phân quyền miền Tiền lương và Phúc lợi, kiểm tra thông tin tài khoản thụ hưởng của từng nhân viên và tổng hợp số tiền phải chi.
  3. Hệ thống tạo lệnh chi ở trạng thái chờ Giám đốc ký duyệt.
  4. Sau khi lệnh chi đã được Giám đốc ký duyệt điện tử, nhân viên Tiền lương cập nhật kết quả phản hồi từ ngân hàng để đối soát và chốt trạng thái đã thanh toán.
- **Luồng thay thế:**
  - *4a. Cần gửi tệp lệnh sang cổng ngân hàng doanh nghiệp:* Nhân viên Tiền lương thực hiện xuất tệp ủy nhiệm chi đúng định dạng đối soát.
  - *1a. Đợt điều chỉnh lương phát sinh chênh lệch âm phải thu hồi từ nhân viên:* Người thực hiện thu nhận và xác minh chứng từ hoàn trả trước khi đóng đợt điều chỉnh.
- **Luồng ngoại lệ:**
  - *2a.* Tài khoản không có quyền thuộc miền Tiền lương: Hệ thống chặn truy cập.
  - *2b.* Nhân viên trong danh sách chi thiếu số tài khoản ngân hàng hoặc bảng lương chưa được phê duyệt: Hệ thống cảnh báo và chặn lập lệnh chi.
  - *4b.* Số tiền đối soát ngân hàng không khớp tổng lệnh chi hoặc kết nối máy chủ gián đoạn: Hệ thống từ chối đóng đối soát và yêu cầu kiểm tra lại.

---

#### f) Gói 5: Nghiệp vụ miền Điều hành chung (`Hình 2.7`)

*(Chèn `Hình 2.7: Biểu đồ Use Case Nghiệp vụ miền Điều hành chung` từ tệp [hinh-2-7-nghiep-vu-mien-dieu-hanh-chung.puml](../diagrams/usecase/hinh-2-7-nghiep-vu-mien-dieu-hanh-chung.puml))*

**Bảng 2.11: Đặc tả UC-11 – Phê duyệt bảng lương và ký duyệt lệnh chi ngân hàng**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-11: Phê duyệt bảng lương và ký duyệt lệnh chi ngân hàng** |
| **Tác nhân chính** | Giám đốc |
| **Mô tả** | Giám đốc rà soát, phê duyệt hoặc từ chối bảng lương kỳ và đợt điều chỉnh lương sau khi đã qua vòng kiểm tra chéo của Kế toán và xác nhận của Nhân sự; đồng thời thực hiện ký duyệt điện tử đối với các lệnh chi ngân hàng. |
| **Tiền điều kiện** | Giám đốc đã đăng nhập, có quyền thuộc miền Điều hành chung và chứng thư chữ ký số hợp lệ; bảng lương đã ở trạng thái đã xác nhận vòng Nhân sự hoặc lệnh chi đang chờ ký duyệt. |
| **Hậu điều kiện** | Bảng lương chuyển sang trạng thái đã phê duyệt (hoặc bị từ chối trả lại tính lại); lệnh chi được gắn chữ ký số hợp lệ để bộ phận Tiền lương xuất ủy nhiệm chi. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra phân quyền miền Điều hành chung và phạm vi đơn vị*, *Xác thực chữ ký số lệnh chi*; Mở rộng (`<<extend>>`): *Từ chối và yêu cầu tính lại bảng lương*. |

- **Luồng sự kiện chính:**
  1. Giám đốc mở màn hình phê duyệt bảng lương, đợt điều chỉnh hoặc danh sách lệnh chi ngân hàng chờ ký duyệt.
  2. Hệ thống kiểm tra phân quyền miền Điều hành chung và phạm vi đơn vị của Giám đốc.
  3. Đối với bảng lương: Giám đốc kiểm tra tổng quỹ lương, biến động so với kỳ trước và bấm phê duyệt; hệ thống chuyển trạng thái sang đã phê duyệt và chốt khóa chi trả.
  4. Đối với lệnh chi: Giám đốc kiểm tra tổng số tiền, danh sách thụ hưởng và nhấn ký duyệt lệnh chi; hệ thống kiểm tra nguyên tắc tách bạch người lập – người ký, tính băm nội dung và gắn chữ ký số RSA-SHA256 bằng cặp khóa tổ chức lên lệnh chi, rồi chuyển trạng thái sang đã ký duyệt (`SIGNED`) sẵn sàng giải ngân.
- **Luồng thay thế:**
  - *3a. Phát hiện sai lệch số liệu trong bảng lương:* Giám đốc chọn từ chối kèm lý do bắt buộc để trả hồ sơ về bộ phận Tiền lương tính toán lại.
- **Luồng ngoại lệ:**
  - *2a.* Tài khoản không có thẩm quyền điều hành cấp công ty hoặc sai phạm vi: Hệ thống từ chối truy cập.
  - *4a.* Cặp khóa ký số tổ chức chưa được cấu hình/không hợp lệ, người ký trùng người lập lệnh chi hoặc hồ sơ bảng lương chưa qua xác nhận Nhân sự: Hệ thống chặn ký duyệt và thông báo lỗi.
  - *4b.* Kết nối dịch vụ ký số hoặc máy chủ bị ngắt: Hệ thống hoàn tác và thông báo thử lại.

**Bảng 2.12: Đặc tả UC-12 – Phê duyệt đơn vượt cấp, chế độ và xem báo cáo điều hành**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-12: Phê duyệt đơn vượt cấp, chế độ và xem báo cáo điều hành** |
| **Tác nhân chính** | Giám đốc |
| **Mô tả** | Giám đốc phê duyệt đơn từ của cấp Trưởng phòng hoặc đơn vượt cấp theo chi nhánh/toàn công ty, phê duyệt đề xuất điều chỉnh lương hợp đồng, chính sách phụ cấp, tờ khai bảo hiểm, chính sách tạm ứng – nghỉ phép, thay đổi cơ cấu tổ chức và theo dõi bảng điều khiển báo cáo tổng hợp. |
| **Tiền điều kiện** | Giám đốc đã đăng nhập và có quyền điều hành thuộc miền Điều hành chung đúng phạm vi đơn vị (chi nhánh hoặc toàn công ty). |
| **Hậu điều kiện** | Các đơn từ, chế độ chính sách và cơ cấu tổ chức được phê duyệt có hiệu lực áp dụng; số liệu báo cáo điều hành được hiển thị hoặc xuất tệp chính xác. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra phân quyền miền Điều hành chung và phạm vi đơn vị*; Mở rộng (`<<extend>>`): *Xuất báo cáo điều hành tổng hợp*. |

- **Luồng sự kiện chính:**
  1. Giám đốc chọn mục duyệt đơn vượt cấp, danh sách đề xuất lương – chính sách – cơ cấu tổ chức chờ duyệt hoặc bảng điều khiển điều hành.
  2. Hệ thống thực hiện kiểm tra phân quyền miền Điều hành chung và phạm vi đơn vị (Giám đốc Chi nhánh chỉ xem và duyệt phạm vi chi nhánh được giao; Tổng Giám đốc duyệt toàn công ty).
  3. Giám đốc kiểm tra nội dung đề xuất, đơn từ hoặc chỉ số tổng hợp về chuyên cần, nhân sự, quỹ lương và bấm phê duyệt hoặc từ chối.
  4. Hệ thống cập nhật trạng thái hiệu lực, gửi thông báo tới các bộ phận liên quan và lưu dấu vết phê duyệt.
- **Luồng thay thế:**
  - *3a. Cần lưu trữ hoặc họp giao ban:* Giám đốc chọn mở rộng xuất báo cáo điều hành tổng hợp theo chi nhánh, phòng ban và khoảng thời gian.
- **Luồng ngoại lệ:**
  - *2a.* Giám đốc Chi nhánh truy cập dữ liệu hoặc phê duyệt nhân sự ngoài chi nhánh phụ trách, hoặc cố gắng tự duyệt đơn cá nhân: Hệ thống chặn với lỗi vi phạm phạm vi thẩm quyền.
  - *3b.* Thiếu lý do khi từ chối đề xuất hoặc lỗi kết nối khi tải báo cáo: Hệ thống báo lỗi và giữ nguyên trạng thái.

---

#### g) Gói 6: Nghiệp vụ miền Kỹ thuật và Công nghệ (`Hình 2.8`)

*(Chèn `Hình 2.8: Biểu đồ Use Case Nghiệp vụ miền Kỹ thuật và Công nghệ` từ tệp [hinh-2-8-nghiep-vu-mien-ky-thuat.puml](../diagrams/usecase/hinh-2-8-nghiep-vu-mien-ky-thuat.puml))*

**Bảng 2.13: Đặc tả UC-13 – Cấu hình cơ cấu tổ chức, tài khoản và phân quyền theo miền**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-13: Cấu hình cơ cấu tổ chức, tài khoản và phân quyền theo miền** |
| **Tác nhân chính** | Quản trị viên |
| **Mô tả** | Quản trị viên quản lý danh sách chi nhánh, thiết lập tọa độ và bán kính vị trí chấm công, cấu hình cây phòng ban gắn với miền nhiệm vụ tương ứng, khởi tạo tài khoản người dùng và cấu hình vai trò – phân quyền hệ thống. |
| **Tiền điều kiện** | Quản trị viên đã đăng nhập và có quyền cấu hình tổ chức, tài khoản và phân quyền thuộc miền Kỹ thuật và Công nghệ. |
| **Hậu điều kiện** | Cơ cấu chi nhánh – phòng ban, vùng định vị chấm công, tài khoản mới và bộ quyền hiệu lực theo miền được cập nhật đồng bộ. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra phân quyền miền Kỹ thuật và Công nghệ*; Mở rộng (`<<extend>>`): *Cấu hình tọa độ và ranh giới vị trí chấm công*. |

- **Luồng sự kiện chính:**
  1. Quản trị viên truy cập phần quản trị chi nhánh, phòng ban, tài khoản hoặc phân quyền vai trò.
  2. Hệ thống thực hiện kiểm tra phân quyền miền Kỹ thuật và Công nghệ.
  3. Quản trị viên tạo hoặc điều chỉnh chi nhánh, gắn phòng ban với miền nhiệm vụ phù hợp, khởi tạo tài khoản gắn chức danh – phòng ban hoặc hiệu chỉnh quyền theo vai trò/miền.
  4. Hệ thống kiểm tra ràng buộc tổ chức (chức danh từ cấp Trưởng phòng trở xuống bắt buộc có phòng ban thuộc cùng chi nhánh), lưu cấu hình, đồng bộ bộ quyền hiệu lực và ghi nhật ký kiểm toán.
- **Luồng thay thế:**
  - *3a. Thiết lập điểm chấm công cho chi nhánh mới hoặc thay đổi địa điểm:* Quản trị viên mở rộng cấu hình tọa độ kinh độ – vĩ độ và bán kính hợp lệ trên bản đồ chi nhánh.
- **Luồng ngoại lệ:**
  - *2a.* Tài khoản không có quyền miền Kỹ thuật: Hệ thống từ chối truy cập.
  - *3b.* Phòng ban và chi nhánh của tài khoản không khớp nhau, bán kính chấm công nhỏ hơn hoặc bằng không, hoặc xóa phòng ban đang còn nhân sự hoạt động: Hệ thống báo lỗi ràng buộc và không lưu.
  - *4a.* Lỗi kết nối cơ sở dữ liệu khi đồng bộ phân quyền: Hệ thống hoàn tác và thông báo lỗi.

**Bảng 2.14: Đặc tả UC-14 – Cấu hình tham số hệ thống, giám sát vận hành và tra cứu kiểm toán**

| Trường | Nội dung |
|---|---|
| **Mã & Tên Use Case** | **UC-14: Cấu hình tham số hệ thống, giám sát vận hành và tra cứu kiểm toán** |
| **Tác nhân chính** | Quản trị viên |
| **Mô tả** | Quản trị viên thiết lập danh mục dùng chung, thông số kỹ thuật và ngưỡng nhận diện khuôn mặt, theo dõi tình trạng hoạt động của các máy chủ dịch vụ và tra cứu nhật ký kiểm toán toàn hệ thống. |
| **Tiền điều kiện** | Quản trị viên đã đăng nhập và có quyền cấu hình hệ thống, giám sát và kiểm toán thuộc miền Kỹ thuật và Công nghệ. |
| **Hậu điều kiện** | Tham số kỹ thuật mới có hiệu lực; báo cáo tình trạng dịch vụ và danh sách nhật ký kiểm toán được hiển thị chính xác. |
| **Quan hệ nghiệp vụ** | Bao hàm (`<<include>>`): *Đăng nhập hệ thống*, *Kiểm tra phân quyền miền Kỹ thuật và Công nghệ*; Mở rộng (`<<extend>>`): *Khôi phục cấu hình nhận diện khuôn mặt mặc định*. |

- **Luồng sự kiện chính:**
  1. Quản trị viên mở màn hình cấu hình tham số, bảng giám sát trạng thái hệ thống hoặc tra cứu nhật ký kiểm toán.
  2. Hệ thống thực hiện kiểm tra phân quyền miền Kỹ thuật và Công nghệ.
  3. Đối với cấu hình tham số: Quản trị viên điều chỉnh ngưỡng so khớp khuôn mặt, ngưỡng chống giả mạo hoặc danh mục dùng chung; hệ thống kiểm tra giới hạn giá trị an toàn rồi lưu.
  4. Đối với giám sát và kiểm toán: Hệ thống kiểm tra sức khỏe dịch vụ lõi, dịch vụ trí tuệ nhân tạo, cơ sở dữ liệu và lọc hiển thị nhật ký thao tác theo bộ lọc thời gian, tài khoản và loại hành động.
- **Luồng thay thế:**
  - *3a. Tinh chỉnh sai ngưỡng nhận diện dẫn đến tỷ lệ từ chối nhầm cao:* Quản trị viên kích hoạt nhánh khôi phục cấu hình nhận diện khuôn mặt về giá trị mặc định an toàn.
- **Luồng ngoại lệ:**
  - *2a.* Tài khoản không có quyền quản trị kỹ thuật: Hệ thống chặn truy cập.
  - *3b.* Ngưỡng cấu hình vượt ngoài khoảng giá trị hợp lệ (ví dụ nhỏ hơn 0 hoặc lớn hơn 1): Hệ thống báo lỗi kiểm tra hợp lệ và không áp dụng.
  - *4a.* Một thành phần dịch vụ không phản hồi hoặc mất kết nối: Hệ thống đánh dấu trạng thái cảnh báo gián đoạn dịch vụ tương ứng để Quản trị viên xử lý.
