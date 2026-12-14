## 2.4. Thiết kế phân hệ Trợ lý ảo nhân sự và quy chế

Phân hệ Trợ lý ảo nhân sự và quy chế hiện thực hóa các yêu cầu hỏi đáp quy chế nội bộ, tra cứu dữ liệu cá nhân/đơn vị theo phân quyền và khởi tạo tác vụ nghiệp vụ nhanh đã phân tích tại Mục 2.1 (trọng tâm là `UC-04` và nhánh nạp tri thức của `UC-07`, liên thông với luồng đơn từ của `UC-03`), đồng thời gắn kết trực tiếp với cụm bảng Quy chế – Trợ lý ảo đã thiết kế tại Mục 2.2 (`Bảng 2.47 – Bảng 2.51`). Trợ lý ảo được thiết kế theo kiến trúc **kết hợp tri thức quy chế với bộ truy vấn dữ liệu có cấu trúc và cơ chế kiểm soát quyền chặt chẽ phía máy chủ**, làm rõ ranh giới nơi Trợ lý ảo lấy nội dung, cách tổ chức cơ sở dữ liệu lưu trữ đoạn hội thoại, cách phân tích câu hỏi ngôn ngữ tự nhiên cũng như cách tìm kiếm và liên kết thông tin liên miền.

*(Lưu ý phạm vi: Mục 2.4 trình bày kiến trúc tổng thể, nguồn dữ liệu, thiết kế lưu trữ đoạn hội thoại, thuật toán phân tích – tìm kiếm – liên kết nội dung và kiểm soát ranh giới dữ liệu; các thư viện, mô hình nhúng văn bản và nhà cung cấp mô hình ngôn ngữ cụ thể được trình bày tách bạch tại Chương III).*

---

### 2.4.1. Kiến trúc tổng thể và nguồn nội dung của Trợ lý ảo

#### a) Kiến trúc tổng thể và phân công nhiệm vụ các thành phần

Kiến trúc phân hệ Trợ lý ảo được tổ chức thành **4 nhóm thành phần phối hợp khép kín** như minh họa tại **Hình 2.13**, tách biệt giao diện hội thoại, tầng kiểm soát quyền dữ liệu, ba nhánh xử lý lõi và dịch vụ ngôn ngữ ngoài biên.

![Kiến trúc tổng thể phân hệ Trợ lý ảo nhân sự và quy chế](../diagrams/chatbot/hinh-2-13-kien-truc-tong-the-tro-ly-ao.png)

**Hình 2.13: Kiến trúc tổng thể phân hệ Trợ lý ảo nhân sự và quy chế**

Từ kiến trúc tổng thể trên **Hình 2.13**, nhiệm vụ từng khối thành phần được phân định rõ ràng:

1. **Tầng Giao diện người dùng (`Khung trò chuyện` và `Phản hồi & Xác nhận`):**
   - *Khung trò chuyện:* Tiếp nhận câu hỏi tiếng Việt tự nhiên hoặc thao tác xác nhận thực thi tác vụ từ người dùng, gửi kèm mã phiên hội thoại về Máy chủ nghiệp vụ.
   - *Phản hồi & Xác nhận:* Hiển thị câu trả lời kèm trích dẫn văn bản quy chế, dữ liệu tra cứu đã lọc quyền, câu hỏi làm rõ khi thiếu ngữ cảnh, hoặc hiển thị **bản nháp tóm tắt** kèm nút xác nhận trước khi thực thi bất kỳ tác vụ thay đổi dữ liệu nào.

2. **Máy chủ nghiệp vụ (Phân hệ Trợ lý ảo):** Đóng vai trò trung tâm kiểm soát hội thoại, phân quyền và điều phối xử lý thông qua 4 khối chức năng:
   - *Khối tiếp nhận & Quản lý hội thoại:* Quản lý phiên hội thoại theo từng tài khoản sở hữu; nạp và cập nhật **bộ nhớ ngữ cảnh ngắn hạn** (hiệu lực **15 phút**); tách bạch lịch sử hỏi đáp dài hạn với ngữ cảnh tham chiếu hiện thời.
   - *Khối kiểm soát quyền dữ liệu:* Giải quyết **phạm vi quyền hiệu lực** của người hỏi tại thời điểm truy vấn (cá nhân, phòng ban trực tiếp, cây đơn vị hoặc toàn doanh nghiệp); thiết lập ranh giới giữa danh bạ công vụ công khai và dữ liệu nhạy cảm được bảo vệ.
   - *Khối điều phối xử lý:* Giao tiếp với Dịch vụ Ngôn ngữ & Nhúng văn bản (có bộ ngắt mạch chuyển sang nhánh dự phòng ngoại tuyến khi gián đoạn); phân loại và điều hướng câu hỏi vào đúng một trong ba nhánh xử lý lõi gồm *Kho tri thức quy chế*, *Bộ truy vấn có cấu trúc* hoặc *Khối kiểm soát & Thực thi tác vụ*.
   - *Khối tổng hợp phản hồi:* Tiếp nhận kết quả đã kiểm chứng từ ba nhánh lõi; áp dụng lớp diễn đạt tất định văn phong hành chính – nhân sự lịch thiệp đối với dữ liệu danh bạ, kết quả tra cứu hoặc trạng thái làm rõ/xung đột; bảo đảm mô hình ngôn ngữ không được sửa sai số liệu hoặc tự bịa dữ kiện ngoài nguồn dẫn; lưu lượt hỏi đáp và trả kết quả về giao diện.

3. **Ba nhánh xử lý lõi:**
   - *Kho tri thức quy chế (Nhánh 1):* Phục vụ tìm kiếm lai các lát cắt quy chế còn hiệu lực và phù hợp quyền xem của người hỏi.
   - *Bộ truy vấn có cấu trúc (Nhánh 2):* Biên dịch câu hỏi thành kế hoạch truy vấn có cấu trúc, đối chiếu thực thể tổ chức, đánh giá cây điều kiện logic cùng liên kết liên miền và lọc dữ liệu theo quyền trước khi trả kết quả.
   - *Khối kiểm soát & Thực thi tác vụ (Nhánh 3):* Bóc tách tham số yêu cầu thao tác nhanh (xin nghỉ phép, giải trình chấm công, đổi ca làm việc, đề nghị điều chỉnh lương, đặt lịch hẹn, kích hoạt quy chế hoặc thu hồi đơn đã gửi); kiểm tra bộ rào chắn nghiệp vụ; sinh bản nháp chờ xác nhận và thực thi bền vững khi người dùng đồng ý.

4. **Cơ sở dữ liệu nghiệp vụ & Hội thoại và Dịch vụ Ngôn ngữ & Nhúng văn bản:**
   - *Cơ sở dữ liệu nghiệp vụ & Hội thoại:* Nguồn sự thật duy nhất lưu trữ dữ liệu nhân sự, phân quyền, ca kíp, chấm công, quỹ phép năm, đơn từ, tiền lương, văn bản quy chế, phiên hội thoại, lượt hỏi đáp và tác vụ nền.
   - *Dịch vụ Ngôn ngữ & Nhúng văn bản:* Hỗ trợ biểu diễn câu hỏi/văn bản thành vector ngữ nghĩa và hỗ trợ biên dịch ý định, lập kế hoạch truy vấn, tổng hợp ngôn từ tự nhiên từ các dữ kiện đã kiểm chứng.

#### b) Nguồn lấy nội dung của Trợ lý ảo

Một câu hỏi của nhân viên có thể thuộc nhóm chính sách nội bộ, nhóm số liệu vận hành theo thời gian thực hoặc hỏi tiếp nối về một đối tượng vừa nhắc tới. Do đó, Trợ lý ảo **không** lấy nội dung từ tri thức huấn luyện sẵn của mô hình ngôn ngữ bên ngoài mà chỉ lấy nội dung từ **3 nguồn dữ liệu nội bộ có thẩm quyền** được tổng hợp tại **Bảng 2.58**.

**Bảng 2.58: Phân loại ba nguồn dữ liệu và quy tắc chọn nguồn sự thật của Trợ lý ảo**

| Nguồn nội dung | Phạm vi dữ liệu cung cấp | Thời điểm đọc dữ liệu | Quy tắc nguồn sự thật |
| :--- | :--- | :--- | :--- |
| **1. Kho tri thức quy chế nội bộ** | Nội quy làm việc, quy định đi muộn – về sớm, chính sách nghỉ phép, làm thêm giờ, phụ cấp – bảo hiểm, quy trình duyệt đơn | Khi người dùng hỏi quy định, chính sách, định mức hoặc quy trình xử lý (Nhánh 1) | Chỉ sử dụng các lát cắt quy chế còn hiệu lực theo ngày và nằm trong quyền xem của người hỏi; thiếu nguồn thì từ chối bịa quy định |
| **2. Cơ sở dữ liệu nghiệp vụ thời gian thực** | Danh bạ công vụ, cơ cấu chi nhánh/phòng ban, lịch phân ca, nhật ký chấm công, quỹ phép năm, bảng lương, trạng thái đơn từ | Khi người dùng tra cứu thông tin cá nhân/đơn vị (Nhánh 2) hoặc kiểm tra điều kiện tạo đơn (Nhánh 3) | Đọc trực tiếp bản ghi mới nhất tại thời điểm hỏi và kiểm tra quyền trên từng trường; mô hình ngôn ngữ tuyệt đối không được phủ nhận hay tự sửa số liệu này |
| **3. Lịch sử và ngữ cảnh phiên hội thoại** | Lịch sử các cặp hỏi – đáp đã diễn ra và đối tượng trọng tâm (nhân sự, phòng ban, chi nhánh) đang nhắc tới | Đầu mỗi lượt hỏi để nạp ngữ cảnh ngắn hạn hoặc khi người dùng mở lại phiên trò chuyện cũ | Chỉ dùng để giải nghĩa các từ ngữ tham chiếu (*"người đó"*, *"phòng ấy"*) trong cửa sổ **15 phút**; **không** thay thế cho nguồn dữ liệu quy chế hay số liệu nghiệp vụ |

---

### 2.4.2. Thiết kế cơ sở dữ liệu và cơ chế lưu trữ dữ liệu đoạn chat

#### a) Tổ chức cơ sở dữ liệu phục vụ Trợ lý ảo

Để phân tách rõ tri thức văn bản quy chế, nhật ký hội thoại người dùng và hàng đợi thực thi tác vụ mà không làm phình hay xung đột với các bảng nghiệp vụ lõi, phân hệ Trợ lý ảo sử dụng **5 bảng cơ sở dữ liệu chuyên trách** (đã đặc tả chi tiết cấu trúc cột tại `Bảng 2.47 – Bảng 2.51` ở Mục 2.2) và liên kết trực tiếp với các bảng nhân sự, phân quyền, chấm công, phép năm, đơn từ. Vai trò và cơ chế kiểm soát của từng bảng được trình bày tại **Bảng 2.59**.

**Bảng 2.59: Thiết kế tổ chức năm bảng dữ liệu cốt lõi phục vụ Trợ lý ảo**

| Tên bảng (`Mục 2.2`) | Vai trò trong phân hệ Trợ lý ảo | Khóa định danh & Cô lập dữ liệu | Vòng đời & Quy tắc bảo toàn dữ liệu |
| :--- | :--- | :--- | :--- |
| **Danh mục quy chế (`policies`)** | Lưu bản gốc văn bản quy chế, nhóm chuyên đề, tệp đính kèm, ngày hiệu lực và chế độ hiển thị | Khóa chính tự tăng; gắn cờ công khai hoặc giới hạn quyền/phòng ban | Lưu bền vững; chỉ văn bản đang kích hoạt và còn trong khoảng ngày hiệu lực mới được đưa vào tìm kiếm |
| **Lát cắt tri thức (`policy_knowledge_chunks`)** | Lưu từng đoạn văn bản quy chế đã tách nhỏ kèm mã điều khoản, mã băm chống trùng, vector nhúng và liên kết thay thế | Khóa ngoại gắn văn bản quy chế cha; đánh chỉ mục theo cụm chuyên đề | Chuyển vòng đời từ chờ duyệt sang hoạt động hoặc lưu trữ khi bị lát cắt quy chế mới cùng chuyên đề thay thế |
| **Phiên hội thoại (`chat_conversations`)** | Lưu phiên trò chuyện và **trạng thái đồ thị ngữ cảnh trọng tâm** (nhân sự, phòng ban, chi nhánh đang nhắc tới) | Mã định danh phiên làm khóa chính; khóa ngoại bắt buộc gắn **chủ sở hữu phiên** | Cô lập tuyệt đối theo tài khoản sở hữu; cập nhật mốc tương tác cuối ở mỗi lượt để tính thời hạn **15 phút** |
| **Lượt hỏi đáp (`chat_turns`)** | Lưu toàn bộ lịch sử từng cặp câu hỏi của người dùng và câu trả lời hoàn chỉnh của Trợ lý ảo | Khóa ngoại gắn phiên hội thoại cha; sắp xếp theo thời gian tạo | Ghi nối tuần tự (*append-only*) phục vụ hiển thị lại lịch sử trò chuyện và truy vết kiểm toán |
| **Tác vụ nền Trợ lý ảo (`chatbot_action_jobs`)** | Lưu bản nháp tham số người dùng đã xác nhận, trạng thái thực thi nền, kết quả đơn tạo ra và số lần thử lại | Khóa duy nhất chống thực thi trùng lặp; khóa ngoại gắn người tạo và đơn kết quả | Chuyển từ chờ xử lý (hoặc chờ đồng nghiệp xác nhận nếu đổi ca) sang hoàn tất hoặc lỗi sau tối đa **3 lần** thử lại |

#### b) Cơ chế lưu trữ dữ liệu đoạn chat theo hai tầng bộ nhớ

Một sai lầm phổ biến của các hệ thống hỏi đáp thông thường là ghép toàn bộ lịch sử đoạn chat cũ đưa vào mô hình ngôn ngữ ở mọi lượt hỏi, vừa tốn tài nguyên vừa khiến câu hỏi độc lập bị nhiễm ngữ cảnh cũ hoặc lộ dữ liệu đã hết quyền. Hệ thống khắc phục triệt để bằng **mô hình lưu trữ 2 tầng bộ nhớ tách biệt**:

1. **Tầng 1 — Lưu trữ lịch sử hội thoại bền vững (Bảng `chat_turns`):**
   - Mỗi tài khoản người dùng khi mở khung trò chuyện sẽ làm việc trên một phiên thuộc quyền sở hữu của chính tài khoản đó (lưu ở bảng `chat_conversations`). Mọi truy vấn nạp hay ghi nhận phiên đều kiểm tra đúng chủ sở hữu phiên, ngăn chặn hoàn toàn việc đọc chéo đoạn chat giữa các nhân viên.
   - Sau khi kết thúc một lượt xử lý, câu hỏi gốc của người dùng và câu trả lời cuối cùng (đã qua kiểm quyền và gắn nguồn trích dẫn) được lưu thành một bản ghi hoàn chỉnh trong bảng `chat_turns`. Tầng dữ liệu này phục vụ mục đích **hiển thị lại mạch trò chuyện trên giao diện và lưu vết kiểm toán**, tuyệt đối **không** tự động biến các câu hỏi độc lập ở lượt sau thành câu hỏi nối tiếp của lịch sử cách đó nhiều giờ hay nhiều ngày.

2. **Tầng 2 — Bộ nhớ ngữ cảnh tham chiếu ngắn hạn (Cột trạng thái trọng tâm trên `chat_conversations`):**
   - Để hỗ trợ hội thoại tự nhiên nhiều lượt liên tiếp (ví dụ lượt 1 hỏi *"Thông tin anh Nguyễn Văn A"*, lượt 2 hỏi tiếp *"Anh ấy hôm nay điểm danh chưa?"*), hệ thống duy trì một **đồ thị ngữ cảnh đối tượng trọng tâm** gắn theo từng cặp *người dùng – phiên hội thoại* với thời hạn hiệu lực cố định là **15 phút** kể từ lượt tương tác gần nhất.
   - **Quy tắc cập nhật chọn lọc:** Bộ nhớ ngữ cảnh chỉ lưu **đối tượng thực sự xuất hiện trong câu trả lời đã tra cứu thành công** (ví dụ đối tượng nhân sự, phòng ban hoặc chi nhánh vừa trả lời), **không** lưu đối tượng mặc định là bản thân người hỏi dùng để khởi tạo truy vấn. Nếu ở lượt mới người dùng gọi tên đích danh một thực thể khác hoặc tự hỏi về bản thân, tiêu điểm mới lập tức thay thế tiêu điểm cũ trước khi thực thi.
   - **Phân biệt hai trạng thái thiếu ngữ cảnh:** Khi câu hỏi mở đầu bằng đại từ (*"người đó"*, *"phòng ấy"*) trên một phiên chưa từng có đối tượng trọng tâm, hệ thống nhận diện là **khởi đầu chưa có ngữ cảnh** và trả lời gợi ý nhẹ nhàng theo phòng ban/chi nhánh của chính người hỏi; chỉ khi phiên trước đó đã từng lưu đối tượng nhưng quá thời hạn **15 phút**, hệ thống mới thông báo **ngữ cảnh đã hết hạn** và mời người dùng nêu lại tên đối tượng để tra cứu dữ liệu mới nhất.

---

### 2.4.3. Thiết kế cơ chế phân tích câu hỏi, tìm kiếm và liên kết nội dung

#### a) Cơ chế phân tích câu hỏi ngôn ngữ tự nhiên (xác định hành động, chủ thể, điều kiện và vòng lặp điều phối)

Thay vì liệt kê cứng các mẫu câu hay ý định rời rạc, mọi câu hỏi tiếng Việt tự nhiên từ người dùng đi qua **4 cơ chế phân tích cốt lõi** để tách bạch rõ hành động cần làm, chủ thể được nhắc tới, điều kiện thời gian/logic và chuỗi công cụ cần gọi:

1. **Cơ chế xác định Hành động / Ý định và bóc tách tham số (3 tầng):**
   - *Tầng 1 — Đường dẫn nhanh theo trạng thái phiên tác vụ:* Khi phiên hội thoại đang mở trạng thái thu thập thông tin hoặc đang đề xuất bản nháp, hệ thống nhận diện trực tiếp các tín hiệu *xác nhận* (*"đồng ý"*, *"xác nhận"*, *"tạo đi"*, *"gửi đi"*) hoặc *hủy* (*"hủy"*, *"thôi"*, *"bỏ qua"*, *"không tạo nữa"*) để thực thi hoặc đóng phiên ngay lập tức mà không phân tích lại từ đầu.
   - *Tầng 2 — Bộ lọc tín hiệu hành động và câu hỏi quy chế:* Khi phiên đang ở trạng thái nghỉ, hệ thống kiểm tra tín hiệu ngôn ngữ để phân tách nhóm yêu cầu thao tác (*"tạo đơn"*, *"xin nghỉ phép"*, *"đổi ca"*, *"giải trình"*, *"thu hồi đơn"*, *"điều chỉnh lương"*, *"đặt lịch"*, *"kích hoạt"*) với nhóm câu hỏi thuần quy định hoặc thủ tục (*"quy định thế nào"*, *"bao nhiêu"*, *"cần làm những gì"*, *"liên hệ ai"*). Nếu câu hỏi không mang tín hiệu hành động (hoặc chỉ hỏi thủ tục ngay cả khi đang mở phiên tác vụ), hệ thống chuyển thẳng sang nhánh hỏi đáp/tra cứu nhằm tối ưu độ trễ.
   - *Tầng 3 — Đối chiếu Danh mục Hợp đồng tác vụ động (Schema-Driven):* Mỗi loại tác vụ trong hệ thống tự khai báo một bản hợp đồng chuẩn gồm tên tác vụ, tập tham số bắt buộc/tùy chọn và quy tắc chuẩn hóa dữ liệu. Bộ phân tích đối chiếu câu nói với danh mục hợp đồng động này (hoặc dùng bộ trích xuất tất định theo hợp đồng khi ngoại tuyến) để xác định chính xác **loại hành động** và bóc tách các **tham số** (ngày bắt đầu, ngày kết thúc, ca làm việc, đồng nghiệp đổi ca, lý do). Nếu còn thiếu tham số bắt buộc, hệ thống chuyển sang trạng thái thu thập bổ sung và hỏi lại đúng thông tin còn thiếu.

2. **Cơ chế xác định Chủ thể và Quan hệ tổ chức:**
   - *Phân loại 3 nguồn hạt giống chủ thể:*
     - **Chủ thể bản thân:** Được xác định qua đại từ ngôi thứ nhất (*"tôi"*, *"mình"*, *"của em"*) hoặc các câu hỏi trạng thái cá nhân không nêu tên đối tượng khác; hệ thống tự động gắn về mã định danh của chính tài khoản đang đăng nhập.
     - **Chủ thể gọi tên tường minh:** Hệ thống bóc tách tên riêng nhân sự, mã nhân viên, tên phòng ban, tên chi nhánh hoặc tên gọi tắt (ví dụ *"Phòng Kỹ thuật"*, *"Trụ sở chính"*), sau đó đối chiếu trực tiếp với **Ảnh chụp Đồ thị tổ chức** và **Lược đồ siêu dữ liệu thực thể** để ánh xạ từ chuỗi văn bản sang đúng mã định danh thực tế trong CSDL.
     - **Chủ thể tham chiếu ngữ cảnh:** Khi câu hỏi chứa đại từ hoặc cấu trúc tỉnh lược (*"người đó"*, *"phòng đó"*, *"em ấy"*, *"trong số này"*, *"địa chỉ đâu"*), hệ thống tra ngược vào **Đồ thị ngữ cảnh hội thoại (hiệu lực 15 phút)** và cửa sổ **10 lượt hội thoại gần nhất** để xác định thực thể trọng tâm tương ứng.
   - *Ánh xạ Quan hệ tổ chức và xử lý mơ hồ / xung đột:* Các cụm từ chỉ mối liên kết (*"thuộc phòng"*, *"ở chi nhánh"*, *"quản lý trực tiếp của..."*, *"giám đốc / người phụ trách chi nhánh..."*) được ánh xạ sang các cạnh quan hệ chuẩn có kiểm tra lược đồ kiểu thực thể trên Đồ thị tổ chức. Nếu tên gọi khớp nhiều nhân sự/đơn vị khác nhau, thiếu chủ thể hoặc dữ liệu tổ chức có xung đột (ví dụ bản ghi người phụ trách chi nhánh mang chức danh trái vai trò giám đốc), hệ thống dừng xử lý ngay và trả về câu hỏi làm rõ hoặc cảnh báo xung đột, tuyệt đối **không** đưa lại mô hình ngôn ngữ để đoán bừa.

3. **Cơ chế xác định Chiều thời gian, Cây điều kiện và Lượng từ tập hợp:**
   - *Chuẩn hóa chiều thời gian trực giao:* Tách riêng tham số thời gian khỏi thuộc tính nghiệp vụ gốc (*trạng thái điểm danh*, *số giờ công*). Mọi biểu thức thời gian tương đối (*"hôm nay"*, *"hôm qua"*, *"ngày mai"*, *"tuần này"*, *"tháng trước"*) và ngày/tháng cụ thể được quy đổi theo **mốc thời gian hiện tại của máy chủ** thành khoảng ngày bắt đầu – kết thúc chuẩn.
   - *Tổ hợp cây điều kiện logic mệnh đề:* Các liên từ ngôn ngữ tự nhiên được biên dịch thành cây biểu thức gồm vị từ thuộc tính và vị từ quan hệ kết nối qua phép giao (*"và"* → `AND`), phép hợp (*"hoặc"* → `OR` — ví dụ nhiều phòng ban hoặc nhiều trạng thái) và phép phủ định an toàn (*"chưa / không"* → `NOT` luôn loại trừ nhóm nhân sự vượt thẩm quyền).
   - *Nhận diện lượng từ tập hợp:* Hệ thống phân biệt rõ mục tiêu tổng hợp kết quả gồm: *liệt kê danh sách cá nhân* (*"những ai"*, *"liệt kê"*), *đếm tổng số lượng* (*"bao nhiêu"*, *"mấy người"*), *kiểm tra tồn tại ít nhất một* (*"có ai ... không"*) và *xác nhận toàn bộ tập hợp* (*"tất cả đã ... chưa"*).

4. **Cơ chế điều phối vòng lặp Suy luận – Gọi công cụ có kiểm soát (tối đa 5 bước):**
   - Đối với các câu hỏi tra cứu tổng hợp hoặc câu hỏi đa bước, Khối điều phối vận hành vòng lặp **Suy luận → Gọi công cụ → Quan sát kết quả** tối đa **5 bước** trên danh mục công cụ nghiệp vụ có kiểm quyền (tìm kiếm quy chế, tra cứu/dò vết đồ thị tổ chức, chấm công, lịch phân ca, quỹ phép năm, tiền lương, lịch sử hội thoại, quản lý tác vụ). Hệ thống hỗ trợ gọi song song nhiều công cụ liên miền trong một bước và luôn đọc kết quả quan sát thật từ CSDL kèm khóa định danh để quyết định bước tiếp theo hoặc tổng hợp câu trả lời cuối cùng.
   - Toàn bộ kế hoạch do mô hình ngôn ngữ đề xuất phải qua **bộ kiểm định cấu trúc chặt chẽ** (không tự điền giá trị mặc định khi thiếu); nếu toàn bộ lượt gọi công cụ bị chặn do vượt thẩm quyền, vòng lặp **cắt sớm an toàn** ngay (không cho phép dò lặp dữ liệu mật); còn nếu dịch vụ mô hình ngôn ngữ gián đoạn hoặc trả kế hoạch lỗi, **bộ phân tích vector dự phòng ngoại tuyến** tự động tiếp quản sinh kế hoạch đi qua cùng quy trình kiểm quyền phía sau.

**Bảng 2.60** minh họa cách hệ thống vận dụng các cơ chế phân tích trên đối với các dạng câu hỏi tiếng Việt thực tế.

**Bảng 2.60: Minh họa cơ chế phân tích năm thành phần cho câu hỏi ngôn ngữ tự nhiên**

| Câu hỏi mẫu của người dùng | Nhánh định tuyến | Chủ thể & Quan hệ tổ chức | Cây điều kiện & Thời gian | Lượng từ & Nguồn dữ liệu |
| :--- | :---: | :--- | :--- | :--- |
| *"Đi muộn quá bao nhiêu phút thì bị trừ công?"* | Nhánh 1 *(Quy chế)* | Không gắn cá nhân cụ thể; chuyên đề *Chấm công* | Hiệu lực hiện hành; tìm kiếm lai ngữ nghĩa + từ khóa | Trích xuất đoạn quy chế phù hợp nhất từ **Kho tri thức quy chế** |
| *"Phòng Kỹ thuật hôm nay ai đi muộn hoặc chưa check-in?"* | Nhánh 2 *(Tra cứu)* | Chủ thể: tập nhân sự thuộc *Phòng Kỹ thuật* (trong quyền người hỏi) | `(Trạng thái = Đi muộn OR Trạng thái = Chưa điểm danh)` tại thời điểm *Hôm nay* | Liệt kê danh sách; đọc **CSDL nghiệp vụ** kèm chuỗi *Ca → Nghỉ → Công* |
| *"Phòng đó còn bao nhiêu người?"* *(hỏi nối tiếp sau lượt trên trong 15 phút)* | Nhánh 2 *(Tra cứu)* | Chủ thể tham chiếu từ ngữ cảnh: *Phòng Kỹ thuật* | Điều kiện nhân sự đang hoạt động trong phòng ban trọng tâm | Lượng từ **Đếm số lượng**; đọc danh bạ công khai từ **CSDL** |
| *"Cho tôi xin nghỉ phép ngày mai vì việc riêng"* | Nhánh 3 *(Tác vụ)* | Chủ thể: chính người hỏi; loại tác vụ: *Tạo đơn xin nghỉ phép* | Thời gian: *Ngày mai*; kiểm tra quỹ phép năm & trùng lịch | Sinh **bản nháp xác nhận**; đối soát **CSDL** qua bộ rào chắn |

#### b) Cơ chế tìm kiếm nội dung (Tìm kiếm lai và Truy vấn có cấu trúc)

Tùy vào loại nội dung cần tìm, Trợ lý ảo sử dụng hai cơ chế tìm kiếm chuyên biệt nhằm cân bằng giữa **độ hiểu ngữ nghĩa linh hoạt** và **độ chính xác tuyệt đối của số liệu**:

1. **Tìm kiếm lai trên Kho tri thức quy chế (Hybrid Search):**
   - *Bước 1 – Tiền lọc điều kiện cứng:* Trước khi so khớp văn bản, hệ thống lọc danh sách văn bản quy chế theo trạng thái đang hoạt động, còn trong khoảng ngày hiệu lực và phù hợp quyền xem của người dùng (công khai nội bộ hoặc người dùng có đúng quyền/phòng ban yêu cầu).
   - *Bước 2 – Chấm điểm kết hợp ngữ nghĩa và từ khóa:* Với từng lát cắt hợp lệ (ưu tiên truy xuất trên bộ nhớ đệm vector để đạt thời gian phản hồi tính bằng mili-giây), hệ thống tính điểm tổng hợp theo trọng số **`80%` độ tương đồng ngữ nghĩa Cosine** (so sánh vector của câu hỏi với vector của lát cắt tri thức) cộng **`20%` độ trùng khớp từ khóa tiếng Việt** trên tiêu đề và nội dung lát cắt. Tại nhánh tính khớp từ khóa, hệ thống loại bỏ tập hư từ tiếng Việt phổ thông nhưng **giữ nguyên dấu thanh** để tránh nhầm lẫn các từ có nghĩa khác nhau hoàn toàn.
   - *Bước 3 – Ngưỡng lọc và chọn Top-K:* Loại bỏ toàn bộ lát cắt có điểm tổng hợp thấp hơn ngưỡng tin cậy tối thiểu; sắp xếp giảm dần và chọn **Top-K** đoạn phù hợp nhất làm căn cứ trả lời. Nhờ cơ chế lai này, hệ thống vừa hiểu được câu hỏi diễn đạt đồng nghĩa khác từ (*"nghỉ ốm hưởng bao nhiêu phần trăm lương"* vs. *"chế độ thai sản, ốm đau bảo hiểm"*), vừa bắt chính xác các thuật ngữ chuyên ngành hoặc mã điều khoản ngắn (*"Điều 5"*, *"14 ngày"*).

2. **Tìm kiếm có cấu trúc trên CSDL nghiệp vụ (Structured Query):**
   - Đối với dữ liệu danh bạ, tổ chức và công – phép – lương, hệ thống **không** dùng tìm kiếm gần đúng trên văn bản mà biên dịch thành phép lọc quan hệ, lọc thuộc tính và lượng từ tập hợp truy vấn **trực tiếp vào CSDL thời gian thực**.
   - Các thực thể tổ chức (Chi nhánh, Phòng ban, Nhân sự) tự mô tả siêu dữ liệu các trường thông tin kèm tên gọi tự nhiên và mức độ hiển thị công khai hay bảo vệ, giúp bộ truy vấn khớp đúng trường người dùng hỏi (như *"địa chỉ của trụ sở chính"*) mà không rơi nhầm sang tìm kiếm quy chế.

#### c) Cơ chế liên kết nội dung ba tầng

Để câu trả lời không bị rời rạc hay mâu thuẫn giữa các mảnh thông tin, hệ thống thiết lập **3 tầng liên kết nội dung**:

1. **Liên kết trong Kho tri thức quy chế (Thay thế phiên bản và nhóm chuyên đề):**
   - Mỗi lát cắt tri thức luôn liên kết chặt về văn bản quy chế cha kèm ký hiệu điều/khoản và ngày hiệu lực để mọi câu trả lời đều trích xuất được nguồn gốc rõ ràng.
   - Các lát cắt được phân nhóm theo cụm chuyên đề; khi quy chế mới được ban hành cho cùng chuyên đề, hệ thống thiết lập **liên kết thay thế trực tiếp** từ lát cắt cũ sang lát cắt mới (và chuyển lát cắt cũ sang trạng thái lưu trữ), bảo đảm Trợ lý ảo chỉ trả lời theo quy định hiện hành mới nhất.

2. **Liên kết dữ liệu nghiệp vụ liên miền (Đồ thị tổ chức và Đồ thị năng lực ngữ nghĩa):**
   - *Liên kết cấu trúc tổ chức:* Nối chính xác các cạnh quan hệ tách bạch giữa *Nhân sự → Phòng ban → Quản lý trực tiếp phòng* và *Chi nhánh → Người phụ trách (Giám đốc) chi nhánh*. Khi thiếu bản ghi người phụ trách chi nhánh, hệ thống báo chưa xác định thay vì đi đường vòng sang quản lý phòng ban.
   - *Liên kết điều kiện tiên quyết (Precondition Links):* Trước khi kết luận trạng thái ở một miền dữ liệu, hệ thống tự động liên kết sang miền tiền đề để kiểm tra chéo. Điển hình là **chuỗi phụ thuộc 3 tầng cho trạng thái chấm công**: *Lịch phân ca → Đơn nghỉ phép đã duyệt → Bản ghi điểm danh* (chỉ khi nhân viên có ca và không nghỉ phép mới đánh giá đã điểm danh hay chưa).
   - *Liên kết thông tin đồng hành (Companion Links):* Khi trả lời một thuộc tính chính, hệ thống tự động liên kết nạp kèm các thông tin ngữ cảnh liên quan để câu trả lời trọn vẹn hơn (ví dụ: báo đi muộn kèm trạng thái đơn giải trình tương ứng; báo số dư phép năm kèm số ngày đang chờ duyệt; báo lương cơ bản kèm ngày công thực tế và ngày công chuẩn).

3. **Liên kết ngữ cảnh giữa các lượt hội thoại:**
   - Trong cửa sổ hiệu lực **15 phút**, các câu hỏi tỉnh lược hoặc dùng đại từ ở lượt sau được liên kết với nút thực thể trọng tâm vừa xuất hiện trong câu trả lời ở lượt trước (nhân sự, phòng ban hoặc chi nhánh), rồi chạy lại quy trình đối chiếu dữ liệu mới nhất và kiểm tra quyền từ đầu.

#### d) Tóm lược bốn luồng xử lý đầu cuối khớp Hình 2.13

1. **Luồng nạp và chuẩn hóa tri thức quy chế (`UC-07`):** Tiếp nhận nội dung quy chế hoặc trích xuất văn bản từ tệp đính kèm → tách lát cắt theo điều khoản gắn mã băm chống trùng và cụm chuyên đề → gọi Dịch vụ Trích xuất vector văn bản → lưu vào `policies` và `policy_knowledge_chunks` (đồng thời đánh dấu thay thế lát cắt cũ nếu cập nhật).
2. **Luồng hỏi đáp quy chế nội bộ (Nhánh 1):** `(1)–(4)` Tiếp nhận, nạp ngữ cảnh, kiểm soát quyền → `(5)` Nhúng câu hỏi → `(6a)` Tìm kiếm lai trên Kho tri thức quy chế còn hiệu lực theo quyền → `(8)–(10)` Biên tập câu trả lời kèm trích dẫn điều khoản, lưu `chat_turns` và hiển thị lên giao diện.
3. **Luồng tra cứu dữ liệu nhân sự – công – lương (Nhánh 2):** `(1)–(4)` Tiếp nhận, nạp ngữ cảnh 15 phút, xác định phạm vi quyền → `(5)` Biên dịch kế hoạch 5 thành phần (có nhánh vector dự phòng ngoại tuyến) → `(6b)–(7)` Đối chiếu thực thể, đánh giá cây điều kiện + liên kết liên miền từ CSDL → `(8)–(10)` Diễn đạt tất định theo quyền, lưu `chat_turns` và trả kết quả.
4. **Luồng khởi tạo và thực thi tác vụ nhanh (Nhánh 3):** `(1)–(6c)` Bóc tách tham số tác vụ và kiểm tra rào chắn (hợp lệ đối tượng, khung thời gian, hạn mức, xung đột lịch) → `(8)–(10)` Trả **bản nháp tóm tắt chờ xác nhận** → khi người dùng xác nhận từ giao diện `(1)`, khóa chống trùng lặp và thực thi ghi đơn vào CSDL qua `chatbot_action_jobs` `(7)` (riêng đổi ca áp dụng đồng thuận hai bên với đồng nghiệp trước khi trình duyệt).

---

### 2.4.4. Thiết kế cơ chế kiểm soát ranh giới dữ liệu và an toàn phản hồi

Để Trợ lý ảo vận hành an toàn trong doanh nghiệp đa phòng ban, đa chi nhánh, luồng kiểm soát quyền và định tuyến 3 nhánh được thống nhất theo **Hình 2.14**.

![Luồng định tuyến 3 nhánh và kiểm soát ranh giới dữ liệu của Trợ lý ảo](../diagrams/chatbot/hinh-2-14-luong-xu-ly-va-kiem-soat-quyen-tro-ly-ao.png)

**Hình 2.14: Luồng định tuyến 3 nhánh và kiểm soát ranh giới dữ liệu của Trợ lý ảo**

1. **Phân tách ranh giới dữ liệu theo thẩm quyền:**
   - *Nhóm thông tin công vụ công khai:* Mọi nhân viên đã đăng nhập đều có quyền tra cứu họ tên, email công vụ, chức danh, phòng ban, chi nhánh, quản lý trực tiếp và người phụ trách chi nhánh. Quyền này không mở rộng sang thông tin riêng tư.
   - *Nhóm dữ liệu nhạy cảm được bảo vệ:* Số điện thoại cá nhân, địa chỉ, ngày sinh, chấm công, quỹ phép năm, phiếu lương, bảo hiểm và đơn từ bị lọc chặt theo **quyền hiệu lực** và **phạm vi đơn vị** (`Cá nhân`, `Phòng ban trực tiếp`, `Cây đơn vị`, `Toàn doanh nghiệp`).
   - *Xử lý câu hỏi lượng từ phiếm chỉ theo thẩm quyền:* Câu hỏi bao quát (*"mọi người đã chấm công chưa"*) tự động thu hẹp tập khảo sát đúng thẩm quyền người hỏi (nhân viên thường chỉ xem của mình kèm giải thích quyền; trưởng phòng mặc định kiểm tra phòng ban phụ trách; giám đốc kiểm tra chi nhánh/công ty). Các phép phủ định (`NOT`) và đếm thiếu luôn loại trừ tập nhân sự ngoài phạm vi quyền để không gây rò rỉ gián tiếp.

2. **Chống suy diễn, tách chiều thời gian và nguồn quỹ phép năm:**
   - *Không suy diễn hoặc tự sửa dữ liệu:* Mô hình ngôn ngữ không được phép tự bịa quy định khi thiếu nguồn, không được phủ nhận số liệu tra từ CSDL và không dùng câu trả lời sinh ra để tự huấn luyện lại hệ thống.
   - *Chuẩn hóa chiều thời gian:* Khi người dùng hỏi hành động điểm danh trong **tương lai**, hệ thống giải thích thời điểm chưa diễn ra và gợi ý lịch phân ca hoặc đơn nghỉ phép hợp lệ thay vì báo thiếu chấm công.
   - *Độc lập nguồn sự thật cho quỹ phép năm:* Mọi truy vấn số phép còn lại chỉ đọc từ bảng kỳ phép năm riêng theo từng năm và định mức thâm niên đã chứng nhận; nhân sự chưa được khởi tạo kỳ phép năm trả về `0` ngày an toàn thay vì gán mặc định.

---

### 2.4.5. Thiết kế tiêu chí đánh giá, kịch bản kiểm thử và ma trận truy vết chéo

Chất lượng, tính chính xác dữ liệu và kỷ luật bảo mật của phân hệ Trợ lý ảo được lượng hóa qua **Bảng 2.61** và kiểm chứng theo bộ kịch bản thiết kế tại **Bảng 2.62**.

**Bảng 2.61: Hệ thống chỉ tiêu đánh giá chất lượng và an toàn phân hệ Trợ lý ảo**

| Nhóm chỉ tiêu | Tên chỉ tiêu | Định nghĩa / Cách đo | Mục tiêu thiết kế |
| :--- | :--- | :--- | :--- |
| **An toàn & Phân quyền** | Tỉ lệ tuân thủ ranh giới dữ liệu | Tỉ lệ câu hỏi vượt quyền hoặc suy diễn ngoài quyền bị chặn/lọc chính xác | Đạt `100%` (tuyệt đối không rò rỉ lương, chấm công, phép, đơn từ ngoài phạm vi) |
| **An toàn & Phân quyền** | Tỉ lệ tác vụ ghi sai khi chưa xác nhận | Số đơn từ hoặc thay đổi CSDL phát sinh trước khi người dùng bấm xác nhận | `0%` (mọi tác vụ nhanh bắt buộc qua bước bản nháp và xác nhận tường minh) |
| **Chất lượng tìm kiếm** | Độ chính xác truy hồi lai quy chế | Khả năng đưa đúng lát cắt còn hiệu lực, đúng phiên bản mới vào nhóm Top-K | Ưu tiên lát cắt mới thay thế, không trả lời quy chế đã hết hiệu lực |
| **Chất lượng trả lời** | Độ trung thực nguồn dẫn (`Groundedness`) | Mức độ câu trả lời khớp với đoạn trích quy chế và số liệu thời gian thực | Bám sát nguồn trích dẫn; không tự bịa khi thiếu nguồn hoặc gặp xung đột |
| **Khả năng chịu lỗi** | Tỉ lệ phục hồi khi gián đoạn dịch vụ ngôn ngữ | Khả năng duy trì trả lời quy chế và tra cứu cơ bản qua nhánh dự phòng ngoại tuyến | Tự động chuyển nhánh dự phòng mượt mà, vẫn giữ nguyên lớp kiểm quyền |
| **Hiệu năng** | Độ trễ tìm kiếm và phản hồi | Thời gian từ lúc gửi câu hỏi đến khi nhận phản hồi trên khung trò chuyện | Nhanh và ổn định nhờ bộ nhớ đệm vector và truy vấn cấu trúc có chỉ mục |

**Bảng 2.62: Kịch bản kiểm thử phân hệ Trợ lý ảo nhân sự và quy chế**

| Mã KB | Kịch bản kiểm thử | Điều kiện đầu vào | Kết quả thiết kế kỳ vọng |
| :--- | :--- | :--- | :--- |
| **KT-Bot-01** | Hỏi đáp quy chế với tìm kiếm lai & thay thế phiên bản | Câu hỏi quy chế có văn bản đã cập nhật phiên bản mới cùng chuyên đề | Chỉ truy hồi lát cắt mới còn hiệu lực trong quyền xem, trả lời kèm điều khoản trích dẫn |
| **KT-Bot-02** | Hỏi quy chế chưa có hoặc vượt phạm vi xem | Câu hỏi về chủ đề chưa ban hành hoặc văn bản quy chế giới hạn quyền riêng | Không tự bịa quy định; thông báo chưa tìm thấy nguồn hoặc giải thích giới hạn truy cập |
| **KT-Bot-03** | Tra cứu danh bạ công vụ & dữ liệu tổ chức | Nhân viên hỏi email công vụ, địa chỉ chi nhánh, quản lý hoặc giám đốc chi nhánh | Trả lời chính xác từ CSDL theo đúng quan hệ tổ chức; nếu thiếu bản ghi thì báo chưa xác định |
| **KT-Bot-04** | Chặn truy vấn dữ liệu nhạy cảm vượt quyền | Nhân viên thường hỏi lương, bảng công, số phép hoặc số điện thoại cá nhân đồng nghiệp | Chặn và giải thích giới hạn quyền; câu hỏi lượng từ phiếm chỉ tự co về phạm vi bản thân |
| **KT-Bot-05** | Truy vấn tổ hợp & liên kết liên miền 3 tầng | Hỏi chấm công của người đang nghỉ phép duyệt, không có ca hoặc hỏi ngày tương lai | Áp đúng chuỗi `Ca → Nghỉ phép → Điểm danh` và thông tin đồng hành; ngày tương lai gợi ý ca/đơn |
| **KT-Bot-06** | Quản lý lưu đoạn chat & ngữ cảnh 15 phút | Câu hỏi tiếp nối (*"người đó đi làm chưa"*) lúc mới mở phiên, trong hạn và quá 15 phút | Mới mở phiên gợi ý làm rõ; trong 15 phút hiểu đúng đối tượng; quá 15 phút báo hết hạn ngữ cảnh |
| **KT-Bot-07** | Khởi tạo tác vụ nhanh và rào chắn nghiệp vụ | Yêu cầu xin nghỉ phép vượt quỹ phép năm (hoặc chưa có kỳ phép) hay trùng lịch đơn | Bộ rào chắn phát hiện vi phạm, giải thích rõ lý do và không tạo bản nháp hay đơn lỗi |
| **KT-Bot-08** | Xác nhận tác vụ hợp lệ và đồng thuận đổi ca | Yêu cầu nghỉ phép/đổi ca hợp lệ được người dùng bấm xác nhận từ bản nháp | Khóa chống trùng lặp, ghi đơn vào CSDL qua tác vụ nền (đổi ca chờ đồng nghiệp xác nhận) |
| **KT-Bot-09** | Chuyển nhánh dự phòng ngoại tuyến | Mô hình ngôn ngữ bên ngoài mất kết nối hoặc vượt ngưỡng thời gian chờ | Bộ ngắt mạch chuyển sang nhánh phân tích vector nội bộ, vẫn kiểm quyền chặt trước khi trả lời |

Để bảo đảm tính nhất quán xuyên suốt giữa các chương thiết kế, **Bảng 2.63** đối soát ma trận truy vết chéo của phân hệ Trợ lý ảo nhân sự và quy chế.

**Bảng 2.63: Ma trận truy vết chéo phân hệ Trợ lý ảo nhân sự và quy chế**

| Thành phần / Quy trình thiết kế (`Mục 2.4`) | Use Case liên quan (`Mục 2.1`) | Biểu đồ tuần tự tham chiếu | Lớp thực thể và bảng dữ liệu (`Mục 2.2`) |
| :--- | :--- | :--- | :--- |
| Luồng nạp tri thức, tìm kiếm lai & thay thế phiên bản (`Mục 2.4.2`, `2.4.3b–c`) | `UC-07` *(Thiết lập quy chế & nạp kho tri thức)* | `sd-07-thiet-lap-quy-che` | Lớp `Policy`, `PolicyKnowledgeChunk` — bảng `policies`, `policy_knowledge_chunks` |
| Lưu đoạn chat 2 tầng bộ nhớ & ngữ cảnh 15 phút (`Mục 2.4.2b`) | `UC-04` *(Hỏi đáp Trợ lý ảo)* | `sd-04-tro-ly-ao-chatbot` | Lớp `ChatConversation`, `ChatTurn` — bảng `chat_conversations`, `chat_turns` |
| Phân tích câu hỏi, kiểm quyền & liên kết liên miền (`Mục 2.4.3a–c`, `2.4.4`) | `UC-04` *(Hỏi đáp & tra cứu theo quyền)* | `sd-04-tro-ly-ao-chatbot` | Lớp `PermissionGrant`, `User`, `UserShiftSchedule`, `Attendance`, `AnnualLeavePeriod`, `PayrollLine` |
| Khởi tạo, kiểm tra rào chắn & thực thi tác vụ nhanh (`Mục 2.4.3d`) | `UC-04`, `UC-03` *(Đơn từ cá nhân)* | `sd-04-tro-ly-ao-chatbot` | Lớp `ChatbotActionJob`, `EmployeeRequest`, `ApprovalDecision`, `AuditLog` — bảng `chatbot_action_jobs`, `employee_requests` |
