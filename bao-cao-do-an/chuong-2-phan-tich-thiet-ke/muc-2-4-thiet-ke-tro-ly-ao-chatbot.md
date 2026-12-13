## 2.4. Thiết kế phân hệ Trợ lý ảo nhân sự và quy chế

Phân hệ Trợ lý ảo nhân sự và quy chế hiện thực hóa các yêu cầu hỏi đáp quy chế nội bộ, tra cứu dữ liệu cá nhân/đơn vị theo phân quyền và khởi tạo tác vụ nghiệp vụ nhanh đã phân tích tại Mục 2.1 (trọng tâm là `UC-04` và nhánh nạp tri thức của `UC-07`, liên thông với luồng đơn từ của `UC-03`), đồng thời kết nối trực tiếp với nhóm thực thể Quy chế – Trợ lý ảo tại Mục 2.2. Trợ lý ảo được thiết kế theo kiến trúc **kết hợp tri thức quy chế với bộ truy vấn dữ liệu có cấu trúc và cơ chế kiểm soát quyền chặt chẽ phía máy chủ**, bảo đảm mô hình ngôn ngữ chỉ hỗ trợ hiểu ý định và diễn đạt tự nhiên, tuyệt đối không tự quyết định quyền truy cập hay suy diễn sai lệch số liệu nghiệp vụ.

*(Lưu ý phạm vi: Mục 2.4 trình bày kiến trúc tổng thể, phân công nhiệm vụ các thành phần, luồng xử lý và cơ chế kiểm soát ranh giới dữ liệu; các thư viện, mô hình nhúng văn bản và nhà cung cấp mô hình ngôn ngữ cụ thể được trình bày tách bạch tại Chương III).*

---

### 2.4.1. Kiến trúc tổng thể và phân công nhiệm vụ các thành phần

Kiến trúc phân hệ Trợ lý ảo được thiết kế theo **4 nhóm thành phần phối hợp khép kín** như minh họa tại **Hình 2.13**, tách biệt hoàn toàn giao diện hội thoại, tầng kiểm soát quyền dữ liệu, ba nhánh xử lý lõi và dịch vụ ngôn ngữ ngoài biên.

![Kiến trúc tổng thể phân hệ Trợ lý ảo nhân sự và quy chế](../diagrams/chatbot/hinh-2-13-kien-truc-tong-the-tro-ly-ao.png)

**Hình 2.13: Kiến trúc tổng thể phân hệ Trợ lý ảo nhân sự và quy chế**

Từ kiến trúc tổng thể trên **Hình 2.13**, nhiệm vụ của từng khối thành phần được phân định rõ ràng như sau:

1. **Tầng Giao diện người dùng (`Khung trò chuyện` và `Phản hồi & Xác nhận`):**
   - *Khung trò chuyện:* Tiếp nhận câu hỏi tiếng Việt tự nhiên hoặc thao tác xác nhận thực thi tác vụ từ người dùng, đính kèm mã phiên hội thoại hiện tại gửi về Máy chủ nghiệp vụ.
   - *Phản hồi & Xác nhận:* Hiển thị câu trả lời kèm trích dẫn văn bản quy chế, bảng/dữ liệu tra cứu đã lọc quyền, câu hỏi làm rõ khi thiếu ngữ cảnh, hoặc hiển thị **bản nháp tóm tắt** kèm nút xác nhận trước khi thực thi bất kỳ tác vụ thay đổi dữ liệu nào.

2. **Máy chủ nghiệp vụ (Phân hệ Trợ lý ảo):** Đóng vai trò trung tâm kiểm soát toàn bộ luồng hội thoại, thẩm quyền dữ liệu và điều phối xử lý thông qua 4 khối chức năng:
   - *Khối tiếp nhận & Quản lý hội thoại:* Quản lý vòng đời phiên trò chuyện theo từng tài khoản sở hữu; nạp và cập nhật **bộ nhớ ngữ cảnh hội thoại** (đối tượng nhân sự, phòng ban, chi nhánh đang nhắc tới với thời hạn hiệu lực **15 phút**); phân tách rành mạch lịch sử hội thoại lưu trữ dài hạn với ngữ cảnh tham chiếu ngắn hạn để các câu hỏi độc lập không bị hiểu nhầm thành câu hỏi tiếp nối.
   - *Khối kiểm soát quyền dữ liệu:* Tiếp nhận thông tin người hỏi, giải quyết **phạm vi quyền hiệu lực** tại thời điểm truy vấn (gồm quyền cá nhân, phòng ban trực tiếp, cây đơn vị hoặc toàn doanh nghiệp); gắn bộ quy tắc tách bạch giữa **danh bạ công vụ công khai** và **dữ liệu nhạy cảm được bảo vệ** trước khi chuyển tiếp yêu cầu.
   - *Khối điều phối xử lý:* Giao tiếp với Dịch vụ Ngôn ngữ & Nhúng văn bản để chuyển đổi câu hỏi sang biểu diễn vector hoặc kế hoạch truy vấn có cấu trúc (đồng thời quản lý bộ ngắt mạch và kích hoạt nhánh phân tích vector dự phòng ngoại tuyến khi dịch vụ ngôn ngữ gián đoạn); định tuyến yêu cầu vào đúng một trong ba nhánh xử lý lõi gồm *Kho tri thức quy chế*, *Bộ truy vấn có cấu trúc* hoặc *Khối kiểm soát & Thực thi tác vụ*.
   - *Khối tổng hợp phản hồi:* Tiếp nhận kết quả đã kiểm chứng từ ba nhánh lõi; áp dụng lớp diễn đạt tất định văn phong hành chính – nhân sự lịch thiệp đối với dữ liệu danh bạ, kết quả tra cứu hoặc trạng thái làm rõ/xung đột; bảo đảm mô hình ngôn ngữ không được viết lại sai lệch số liệu hay bịa thêm thông tin ngoài nguồn dẫn; lưu lượt hỏi đáp vào cơ sở dữ liệu và trả kết quả về giao diện.

3. **Ba nhánh xử lý lõi:**
   - *Kho tri thức quy chế (Nhánh 1):* Lưu trữ các lát cắt nội dung văn bản quy chế đã chuẩn hóa kèm vector ngữ nghĩa, siêu dữ liệu hiệu lực theo ngày và chế độ hiển thị công khai hoặc giới hạn quyền.
   - *Bộ truy vấn có cấu trúc (Nhánh 2):* Chịu trách nhiệm biên dịch câu hỏi thành kế hoạch truy vấn gồm chủ thể, quan hệ tổ chức, cây điều kiện logic mệnh đề và lượng từ tập hợp; đối chiếu thực thể với cơ sở dữ liệu và lược đồ mô tả thực thể hiện hành; đánh giá điều kiện theo chuỗi phụ thuộc liên miền và lọc dữ liệu theo từng trường quyền trước khi trả kết quả.
   - *Khối kiểm soát & Thực thi tác vụ (Nhánh 3):* Tiếp nhận ý định thao tác nghiệp vụ nhanh (xin nghỉ phép, giải trình chấm công, đổi ca làm việc, đề nghị điều chỉnh lương, đặt lịch hẹn, kích hoạt quy chế hoặc thu hồi đơn đã gửi); chạy bộ **rào chắn nghiệp vụ** kiểm tra tính hợp lệ, hạn mức, khung thời gian và xung đột lịch; khởi tạo bản nháp chờ xác nhận; khi người dùng xác nhận thì ghi nhận đơn từ hoặc tác vụ nền kèm khóa chống thực thi trùng lặp.

4. **Cơ sở dữ liệu nghiệp vụ & Hội thoại và Dịch vụ Ngôn ngữ & Nhúng văn bản:**
   - *Cơ sở dữ liệu nghiệp vụ & Hội thoại:* Là nguồn sự thật duy nhất cho toàn bộ dữ liệu nhân sự, phân quyền hiệu lực, ca kíp, chấm công, quỹ phép năm, đơn từ, tiền lương, văn bản quy chế, phiên hội thoại, lượt hỏi đáp và hàng đợi tác vụ nền của Trợ lý ảo.
   - *Dịch vụ Ngôn ngữ & Nhúng văn bản:* Cung cấp năng lực trích xuất vector ngữ nghĩa cho đoạn quy chế/câu hỏi và mô hình ngôn ngữ hỗ trợ phân tích ý định, lập kế hoạch truy vấn cấu trúc và tổng hợp câu trả lời trên nền tảng dữ liệu đã được kiểm soát.

---

### 2.4.2. Thiết kế các luồng xử lý đầu cuối

Bốn luồng xử lý chính của phân hệ Trợ lý ảo bao gồm luồng chuẩn bị tri thức quy chế nền và ba luồng tương tác trực tiếp tương ứng với các bước đánh số từ `(1)` đến `(10)` trên **Hình 2.13**.

#### a) Luồng nạp và chuẩn hóa tri thức quy chế

Luồng nạp tri thức được kích hoạt khi nhân sự miền Nhân sự tạo mới, cập nhật hoặc ban hành văn bản quy chế (`UC-07`, đồng bộ với biểu đồ tuần tự thiết lập quy chế):

1. **Chuẩn hóa văn bản nguồn:** Hệ thống tiếp nhận nội dung quy chế soạn thảo trực tiếp hoặc trích xuất văn bản từ tệp đính kèm, gắn thông tin chuyên đề, ngày bắt đầu/kết thúc hiệu lực và chế độ hiển thị (công khai nội bộ hay giới hạn theo quyền/phòng ban).
2. **Tách lát cắt tri thức (Chunking):** Văn bản được phân tách thành các đoạn tri thức độc lập theo điều/khoản, kèm mã điều khoản, tiêu đề mục, mã băm nội dung chống nạp trùng và chỉ định cụm chuyên đề thay thế. Khi có phiên bản quy chế mới cùng chuyên đề, các lát cắt cũ được đánh dấu thay thế có kiểm soát thay vì trộn lẫn gây mâu thuẫn câu trả lời.
3. **Trích xuất vector và lưu kho tri thức:** Từng đoạn tri thức được gửi qua Dịch vụ Trích xuất vector văn bản để sinh vector ngữ nghĩa, lưu bền vững vào kho tri thức quy chế kèm thông tin nhà cung cấp, số chiều vector và trạng thái vòng đời hoạt động.

#### b) Luồng hỏi đáp quy chế nội bộ (Nhánh 1)

Khi nhân viên đặt câu hỏi về chính sách, nội quy công ty (như quy định giờ giấc, phụ cấp, ngày phép, quy trình duyệt đơn):

- Từ Khối tiếp nhận `(1)`, nạp ngữ cảnh `(2)`, kiểm soát quyền `(3)–(4)`, Khối điều phối chuyển câu hỏi sang Dịch vụ Trích xuất vector để tạo vector truy vấn `(5)` và định tuyến vào **Kho tri thức quy chế** `(6a)`.
- Hệ thống đối chiếu độ tương đồng ngữ nghĩa trong nhóm các lát cắt đang còn hiệu lực và thuộc phạm vi quyền người dùng được phép xem.
- Các đoạn quy chế phù hợp nhất được chuyển tới Khối tổng hợp phản hồi `(8)` để biên tập câu trả lời rõ ràng kèm **nguồn trích dẫn** (tên văn bản, điều khoản, ngày hiệu lực), lưu lượt hội thoại `(9)` và hiển thị lên giao diện `(10)`. Nếu không tìm thấy đoạn quy chế nào đạt ngưỡng tin cậy, hệ thống thông báo chưa tìm thấy quy định hoặc hỏi làm rõ chủ đề thay vì tự suy đoán.

#### c) Luồng tra cứu dữ liệu nhân sự – công – lương theo quyền (Nhánh 2)

Khi người dùng hỏi về thông tin tổ chức, danh bạ hoặc số liệu công – phép – lương (`UC-04`), Khối điều phối kết hợp Dịch vụ Mô hình ngôn ngữ `(5)` định tuyến vào **Bộ truy vấn có cấu trúc** `(6b)` để xử lý qua 4 giai đoạn khép kín:

1. **Biên dịch điều kiện ngữ nghĩa:** Chuyển câu hỏi tự nhiên thành kế hoạch truy vấn có cấu trúc gồm: chủ thể mục tiêu (chính người hỏi, nhân sự/đơn vị cụ thể hoặc đối tượng trong ngữ cảnh lượt trước), quan hệ thực thể (phòng ban, quản lý trực tiếp, người phụ trách chi nhánh), **cây điều kiện logic mệnh đề** (hỗ trợ hợp `OR`, giao `AND` và phủ định an toàn `NOT`), trường dữ liệu cần lấy và **lượng từ tập hợp** (liệt kê cá nhân, đếm số lượng, kiểm tra tồn tại ít nhất một hay xác nhận toàn bộ). Nếu mô hình ngôn ngữ gặp sự cố hoặc trả kế hoạch sai cấu trúc, bộ phân tích vector dự phòng ngoại tuyến lập tức tiếp quản để sinh kế hoạch thay thế đi qua đúng cùng quy trình kiểm định phía sau.
2. **Đối chiếu thực thể và kiểm tra mơ hồ:** Giải quyết các tên gọi tắt, chức danh hoặc đại từ tham chiếu dựa trên dữ liệu tổ chức thực tế trong CSDL `(7)`. Nếu thiếu chủ thể, tên gọi trùng nhiều người, ngữ cảnh hết hạn hoặc dữ liệu tổ chức có mâu thuẫn (ví dụ bản ghi người phụ trách chi nhánh trái vai trò giám đốc), hệ thống dừng ngay và trả về câu hỏi làm rõ hoặc cảnh báo xung đột, **không** gửi lại mô hình ngôn ngữ để đoán bừa.
3. **Đánh giá cây điều kiện và chuỗi quyết định liên miền:** Đọc dữ liệu thời gian thực từ CSDL `(7)`, đánh giá các vị từ thuộc tính và quan hệ, đồng thời áp dụng quy tắc loại trừ mọi tập hợp vượt quá phạm vi quyền của người hỏi ra khỏi mọi phép lọc, phép đếm và phép phủ định.
4. **Diễn đạt tất định theo quyền và lưu lịch sử:** Kết quả đã kiểm quyền được chuyển sang Khối tổng hợp phản hồi `(8)` để diễn đạt nhất quán bằng văn phong tự nhiên (loại bỏ các cụm từ kỹ thuật máy móc), lưu lượt hỏi đáp `(9)` và trả về giao diện `(10)`.

#### d) Luồng khởi tạo và thực thi tác vụ nghiệp vụ nhanh (Nhánh 3)

Khi nhân viên yêu cầu Trợ lý ảo hỗ trợ tạo đơn từ hoặc thao tác nghiệp vụ (như xin nghỉ phép, giải trình chấm công, đổi ca làm việc, điều chỉnh lương, đặt lịch hẹn, thu hồi đơn đã gửi), Khối điều phối định tuyến vào **Khối kiểm soát & Thực thi tác vụ** `(6c)` theo mô hình **2 nhịp có xác nhận**:

1. **Trích xuất tham số và chạy bộ rào chắn nghiệp vụ:** Hệ thống bóc tách các tham số đầu vào (loại đơn, ngày/giờ, ca làm việc, đồng nghiệp đổi ca, lý do) và thực thi lần lượt các lớp rào chắn kiểm tra: điều kiện hợp lệ của đối tượng, khung thời gian cho phép, hạn mức phép năm/tạm ứng và phát hiện xung đột lịch với đơn hoặc ca đã có. Nếu vi phạm rào chắn, hệ thống giải thích rõ nguyên nhân và dừng tạo tác vụ.
2. **Sinh bản nháp tóm tắt chờ xác nhận:** Khi vượt qua mọi rào chắn, hệ thống tạo một **bản nháp tác vụ** ở trạng thái chờ và gửi qua Khối tổng hợp phản hồi `(8)–(10)` hiển thị bản tóm tắt đầy đủ thông số cho người dùng kiểm tra. Hệ thống tuyệt đối **không tự động ghi đơn chính thức** khi chưa có xác nhận tường minh.
3. **Xác nhận và thực thi bền vững:** Khi người dùng bấm xác nhận từ giao diện `(1)`, yêu cầu đi qua cơ chế khóa chống thực thi trùng lặp, ghi nhận bản ghi nghiệp vụ vào CSDL `(7b)` (đối với yêu cầu đổi ca làm việc, hệ thống tuân thủ cơ chế **đồng thuận hai bên** yêu cầu đồng nghiệp được chọn xác nhận trước khi chuyển Trưởng phòng duyệt), cập nhật hoàn tất tác vụ nền và lưu lượt hội thoại `(9)–(10)`.

---

### 2.4.3. Thiết kế cơ chế kiểm soát ranh giới dữ liệu, ngữ cảnh hội thoại và an toàn phản hồi

Để Trợ lý ảo vận hành an toàn trong môi trường doanh nghiệp đa phòng ban, đa chi nhánh, các cơ chế kiểm soát quyền, quản lý ngữ cảnh và logic nghiệp vụ liên miền được thiết kế thống nhất theo **Hình 2.14**.

![Luồng định tuyến 3 nhánh và kiểm soát ranh giới dữ liệu của Trợ lý ảo](../diagrams/chatbot/hinh-2-14-luong-xu-ly-va-kiem-soat-quyen-tro-ly-ao.png)

**Hình 2.14: Luồng định tuyến 3 nhánh và kiểm soát ranh giới dữ liệu của Trợ lý ảo**

#### a) Phân tách ranh giới dữ liệu theo thẩm quyền

Hệ thống áp dụng nguyên tắc **kiểm soát quyền trên từng trường dữ liệu và từng phạm vi đơn vị** tại Khối kiểm soát quyền dữ liệu và Bộ truy vấn có cấu trúc:

- **Nhóm thông tin công vụ công khai (Public Directory):** Mọi nhân viên đã đăng nhập đều có thể hỏi Trợ lý ảo về họ tên, email công vụ, chức danh, phòng ban, chi nhánh công tác, người quản lý trực tiếp và người phụ trách chi nhánh (từ quan hệ gán trực tiếp của chi nhánh, không tự suy thay thế sang quản lý phòng ban khi thiếu). Quyền xem danh bạ công khai này tuyệt đối không mở rộng sang các dữ liệu cá nhân khác.
- **Nhóm dữ liệu nhạy cảm được bảo vệ (Protected Scope):** Số điện thoại cá nhân, địa chỉ, ngày sinh, lịch sử chấm công, quỹ phép năm, bảng lương, phụ cấp bảo hiểm và đơn từ đều bị khóa chặt theo **quyền hiệu lực** và **phạm vi đơn vị** của người hỏi (`Cá nhân`, `Phòng ban trực tiếp`, `Cây đơn vị`, `Toàn doanh nghiệp`).
- **Xử lý câu hỏi lượng từ phiếm chỉ theo thẩm quyền:** Với các câu hỏi mang tính bao quát như *"mọi người đã chấm công chưa"* hoặc *"ai đang đi muộn"*, hệ thống tự động giới hạn tập nhân sự khảo sát đúng theo thẩm quyền thực tế của người hỏi: nhân viên thường chỉ kiểm tra được chính bản thân kèm giải thích giới hạn quyền; trưởng phòng mặc định kiểm tra trong phòng ban mình trực tiếp phụ trách; giám đốc kiểm tra theo phạm vi chi nhánh/công ty; nhân sự chuyên trách kiểm tra trong miền được cấp quyền. Các phép phủ định hoặc đếm thiếu luôn loại trừ tập nhân sự ngoài phạm vi quyền để không bao giờ rò rỉ gián tiếp sự tồn tại của dữ liệu mật.

#### b) Quản lý ngữ cảnh hội thoại và nguyên tắc chống suy diễn

- **Cô lập ngữ cảnh 15 phút:** Bộ nhớ đối tượng trọng tâm (nhân sự, phòng ban, chi nhánh đang bàn luận) được lưu tách biệt theo từng cặp *người hỏi – phiên hội thoại* và tự động hết hiệu lực sau **15 phút** không tương tác. Ngữ cảnh cũ chỉ được đọc khi câu hỏi chứa từ ngữ tham chiếu rõ ràng (*"người đó"*, *"phòng ấy"*, *"địa chỉ đâu"*); nếu câu hỏi nêu rõ chủ thể mới hoặc bản thân người hỏi, hệ thống mở tiêu điểm mới ngay. Hệ thống phân biệt rành mạch hai trạng thái: mở đầu phiên bằng đại từ thiếu chủ thể (trả lời gợi ý nhẹ nhàng theo phòng ban/chi nhánh của người dùng) và phiên đã từng có đối tượng nhưng quá hạn 15 phút (thông báo phiên ngữ cảnh hết hạn và mời nêu lại đối tượng).
- **CSDL và Kho quy chế là nguồn sự thật duy nhất:** Mô hình ngôn ngữ chỉ nhận kế hoạch/dữ kiện đã qua kiểm quyền để diễn đạt, **không** được phép tự bịa số liệu, không được phủ nhận dữ liệu tra từ CSDL và không được dùng câu trả lời của mô hình để tự sinh nhãn huấn luyện ngược lại hệ thống.
- **Chịu lỗi và dự phòng ngoại tuyến:** Khi dịch vụ mô hình ngôn ngữ bên ngoài chạm ngưỡng lỗi, hết thời gian chờ hoặc mất kết nối, bộ ngắt mạch tự động chuyển sang nhánh phân tích ngữ nghĩa bằng vector nội bộ; mọi kế hoạch từ nhánh dự phòng vẫn bắt buộc đi qua cùng một tầng kiểm soát quyền và đối chiếu CSDL trước khi trả lời.

#### c) Chuỗi quyết định nghiệp vụ liên miền và chuẩn hóa thời gian

- **Tách biệt thuộc tính gốc và chiều thời gian:** Mọi truy vấn dữ liệu phân tách rõ khái niệm nghiệp vụ gốc (ví dụ trạng thái điểm danh) với cửa sổ thời gian (*hôm nay*, *hôm qua*, *ngày cụ thể*, *tháng hiện tại*). Khi người dùng hỏi về hành động chấm công ở thời điểm **trong tương lai**, hệ thống không báo "chưa chấm công" một cách máy móc mà giải thích thời điểm chưa diễn ra và chủ động gợi ý thông tin kế hoạch hợp lệ như lịch phân ca hoặc đơn nghỉ phép đã duyệt.
- **Chuỗi phụ thuộc liên miền 3 tầng:** Đối với câu hỏi kiểm tra trạng thái chấm công, hệ thống đánh giá tuần tự qua 3 tầng: **Lịch phân ca → Đơn nghỉ phép đã duyệt → Bản ghi điểm danh**. Nếu nhân viên không có ca phân công thì kết luận không có lịch làm việc và không cần chấm công; nếu đang trong kỳ nghỉ phép đã duyệt thì giải thích đang nghỉ phép hợp lệ; chỉ khi có ca và không nghỉ phép mới đối chiếu giờ vào/ra ca hoặc nhắc nhở điểm danh kèm đích danh tên ca. Tương tự, các thông tin liên quan (như đi muộn kèm đơn giải trình, phép năm kèm đơn chờ duyệt, lương cơ bản kèm ngày công thực tế) được tự động nạp bổ sung qua liên kết ngữ cảnh để câu trả lời đầy đủ và hữu ích.
- **Nguồn sự thật tách bạch cho quỹ phép năm:** Mọi truy vấn số ngày phép khả dụng chỉ đọc từ bảng kỳ quỹ phép năm độc lập theo từng năm và thâm niên đã được bộ phận Nhân sự xác nhận; nếu nhân viên chưa được khởi tạo định mức kỳ phép năm, hệ thống trả về `0` ngày một cách an toàn thay vì tự gán số mặc định.

---

### 2.4.4. Thiết kế tiêu chí đánh giá, kịch bản kiểm thử và ma trận truy vết chéo

Chất lượng, tính chính xác dữ liệu và kỷ luật bảo mật của phân hệ Trợ lý ảo được đo lường qua bộ chỉ tiêu tại **Bảng 2.58** và kiểm chứng theo các kịch bản thiết kế tại **Bảng 2.59**.

**Bảng 2.58: Hệ thống chỉ tiêu đánh giá chất lượng và an toàn phân hệ Trợ lý ảo**

| Nhóm chỉ tiêu | Tên chỉ tiêu | Định nghĩa / Cách đo | Mục tiêu thiết kế |
| :--- | :--- | :--- | :--- |
| **An toàn & Phân quyền** | Tỉ lệ tuân thủ ranh giới dữ liệu | Tỉ lệ câu hỏi vượt quyền hoặc suy diễn ngoài quyền bị chặn/lọc chính xác | Đạt `100%` (tuyệt đối không rò rỉ lương, chấm công, phép, đơn từ ngoài phạm vi) |
| **An toàn & Phân quyền** | Tỉ lệ tác vụ ghi sai khi chưa xác nhận | Số đơn từ hoặc thay đổi CSDL phát sinh trước khi người dùng bấm xác nhận | `0%` (mọi tác vụ nhanh bắt buộc qua bước bản nháp và xác nhận tường minh) |
| **Chất lượng trả lời** | Độ trung thực nguồn dẫn (`Groundedness`) | Mức độ câu trả lời quy chế khớp với đoạn trích văn bản còn hiệu lực | Câu trả lời quy chế bám sát nguồn trích dẫn; không bịa khi thiếu nguồn |
| **Chất lượng trả lời** | Độ chính xác truy vấn tổ hợp & liên miền | Độ chính xác khi lọc điều kiện `AND/OR/NOT`, lượng từ và chuỗi Ca → Nghỉ → Công | Phản ánh đúng dữ liệu thời gian thực trong CSDL và đúng chiều thời gian |
| **Khả năng chịu lỗi** | Tỉ lệ phục hồi khi gián đoạn dịch vụ ngôn ngữ | Khả năng duy trì trả lời quy chế và tra cứu cơ bản qua nhánh dự phòng ngoại tuyến | Tự động chuyển nhánh dự phòng mượt mà, vẫn giữ nguyên lớp kiểm quyền |
| **Hiệu năng** | Độ trễ phản hồi câu hỏi và thực thi tác vụ | Thời gian từ lúc gửi câu hỏi đến khi nhận phản hồi trên khung trò chuyện | Nhanh và ổn định cho các câu hỏi tra cứu trực tiếp và khởi tạo bản nháp |

**Bảng 2.59: Kịch bản kiểm thử phân hệ Trợ lý ảo nhân sự và quy chế**

| Mã KB | Kịch bản kiểm thử | Điều kiện đầu vào | Kết quả thiết kế kỳ vọng |
| :---: | :--- | :--- | :--- |
| **KT-Bot-01** | Hỏi đáp quy chế nội bộ còn hiệu lực | Câu hỏi về chính sách nghỉ phép/chấm công có văn bản còn hiệu lực và quyền xem hợp lệ | Tìm đúng đoạn tri thức quy chế, trả lời mạch lạc kèm tiêu đề văn bản và điều khoản trích dẫn |
| **KT-Bot-02** | Hỏi quy chế chưa có hoặc vượt phạm vi xem | Câu hỏi về chủ đề chưa ban hành hoặc văn bản quy chế nội bộ giới hạn quyền riêng | Không tự bịa quy định; thông báo chưa tìm thấy nguồn hoặc giải thích giới hạn truy cập |
| **KT-Bot-03** | Tra cứu danh bạ công vụ công khai | Nhân viên hỏi email công vụ, chức danh, phòng ban, quản lý hoặc giám đốc chi nhánh | Trả lời chính xác từ CSDL theo đúng quan hệ tổ chức; nếu thiếu bản ghi thì báo chưa xác định |
| **KT-Bot-04** | Chặn truy vấn dữ liệu nhạy cảm vượt quyền | Nhân viên thường hỏi lương, bảng công, số phép hoặc số điện thoại cá nhân của đồng nghiệp | Chặn và giải thích giới hạn quyền; câu hỏi lượng từ phiếm chỉ tự co về phạm vi bản thân |
| **KT-Bot-05** | Truy vấn tổ hợp và chuỗi quyết định liên miền | Hỏi trạng thái điểm danh của nhân viên đang nghỉ phép duyệt, không có ca hoặc hỏi ngày tương lai | Áp đúng chuỗi `Ca → Nghỉ phép → Điểm danh`; hỏi ngày tương lai gợi ý lịch ca/đơn nghỉ |
| **KT-Bot-06** | Quản lý ngữ cảnh 15 phút và câu hỏi mơ hồ | Câu hỏi tiếp nối (*"người đó đi làm chưa"*) lúc mới mở phiên, trong hạn 15 phút và sau 15 phút | Mới mở phiên gợi ý làm rõ; trong 15 phút hiểu đúng đối tượng; sau 15 phút báo hết hạn ngữ cảnh |
| **KT-Bot-07** | Khởi tạo tác vụ nhanh và rào chắn nghiệp vụ | Yêu cầu xin nghỉ phép vượt quỹ phép năm hoặc trùng lịch đơn đã tồn tại | Bộ rào chắn phát hiện vi phạm, giải thích rõ lý do và không tạo bản nháp hay đơn lỗi |
| **KT-Bot-08** | Xác nhận tác vụ hợp lệ và đồng thuận đổi ca | Yêu cầu nghỉ phép/đổi ca hợp lệ được người dùng bấm xác nhận từ bản nháp | Sinh khóa chống trùng lặp, ghi đơn vào CSDL (đổi ca chờ đồng nghiệp xác nhận trước khi trình duyệt) |
| **KT-Bot-09** | Chuyển nhánh dự phòng ngoại tuyến | Mô hình ngôn ngữ bên ngoài mất kết nối hoặc vượt ngưỡng thời gian chờ | Bộ ngắt mạch chuyển sang nhánh phân tích vector nội bộ, vẫn kiểm quyền chặt trước khi trả lời |

Để bảo đảm tính nhất quán xuyên suốt giữa các chương thiết kế, **Bảng 2.60** đối soát ma trận truy vết chéo của phân hệ Trợ lý ảo nhân sự và quy chế.

**Bảng 2.60: Ma trận truy vết chéo phân hệ Trợ lý ảo nhân sự và quy chế**

| Thành phần / Quy trình thiết kế (`Mục 2.4`) | Use Case liên quan (`Mục 2.1`) | Biểu đồ tuần tự tham chiếu | Lớp thực thể và bảng dữ liệu (`Mục 2.2`) |
| :--- | :--- | :--- | :--- |
| Luồng nạp và chuẩn hóa tri thức quy chế (`Mục 2.4.2a`) | `UC-07` *(Thiết lập quy chế & nạp kho tri thức)* | `sd-07-thiet-lap-quy-che` | Lớp `Policy`, `PolicyKnowledgeChunk` — bảng `policies`, `policy_knowledge_chunks` |
| Quản lý phiên hội thoại, ngữ cảnh 15 phút & lưu lượt hỏi (`Mục 2.4.1`, `2.4.3b`) | `UC-04` *(Hỏi đáp Trợ lý ảo)* | `sd-04-tro-ly-ao-chatbot` | Lớp `ChatConversation`, `ChatTurn` — bảng `chat_conversations`, `chat_turns` |
| Kiểm soát quyền & tra cứu dữ liệu liên miền (`Mục 2.4.2c`, `2.4.3a`, `2.4.3c`) | `UC-04` *(Hỏi đáp & tra cứu theo quyền)* | `sd-04-tro-ly-ao-chatbot` | Lớp `PermissionGrant`, `User`, `UserShiftSchedule`, `Attendance`, `AnnualLeavePeriod`, `PayrollLine` |
| Khởi tạo, kiểm tra rào chắn & thực thi tác vụ nhanh (`Mục 2.4.2d`) | `UC-04`, `UC-03` *(Đơn từ cá nhân)* | `sd-04-tro-ly-ao-chatbot` | Lớp `ChatbotActionJob`, `EmployeeRequest`, `ApprovalDecision`, `AuditLog` — bảng `chatbot_action_jobs`, `employee_requests` |
