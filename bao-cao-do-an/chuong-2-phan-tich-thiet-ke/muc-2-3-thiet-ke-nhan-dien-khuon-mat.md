## 2.3. Thiết kế phân hệ Nhận diện khuôn mặt và Chống giả mạo

Phân hệ Nhận diện khuôn mặt và Chống giả mạo chịu trách nhiệm hiện thực hóa các yêu cầu xác thực sinh trắc học đã phân tích tại Mục 2.1 (trọng tâm là `UC-02: Điểm danh khuôn mặt`, nhánh đăng ký khuôn mặt thuộc `UC-07` và hậu kiểm sự cố thuộc `UC-13`), đồng thời liên kết trực tiếp với các lớp thực thể và bảng dữ liệu đã chuẩn hóa tại Mục 2.2. Thay vì xử lý đồng bộ nặng nề trên một nút thắt duy nhất, phân hệ được thiết kế theo kiến trúc tách lớp bất đồng bộ kết hợp mẫu trung gian *Claim-Check*, bảo đảm vừa phản hồi tức thì tại thời điểm nhân viên thao tác, vừa chống nghẽn vào giờ cao điểm đầu/cuối ca và giữ vững kỷ luật chống giả mạo phía máy chủ.

*(Lưu ý phạm vi: Mục 2.3 tập trung trình bày kiến trúc tổng thể, phân công nhiệm vụ, luồng nghiệp vụ đầu cuối và thuật toán điều phối xử lý; các công nghệ, thư viện và mô hình học sâu cụ thể dùng để cài đặt phân hệ được trình bày tách bạch tại Chương III).*

---

### 2.3.1. Kiến trúc tổng thể và phân công nhiệm vụ các thành phần

Để tách biệt hoàn toàn giao dịch nghiệp vụ chấm công với tác vụ tính toán thị giác máy tính tốn tài nguyên, kiến trúc phân hệ được tổ chức thành **5 khối thành phần chính** phối hợp theo vòng khép kín như minh họa tại **Hình 2.11**.

![Kiến trúc tổng thể phân hệ Nhận diện khuôn mặt và Chống giả mạo](../diagrams/face-ai/hinh-2-11-kien-truc-tong-the-nhan-dien-khuon-mat.png)

**Hình 2.11: Kiến trúc tổng thể phân hệ Nhận diện khuôn mặt và Chống giả mạo**

Từ kiến trúc tổng thể trên **Hình 2.11**, vai trò và nhiệm vụ cụ thể của từng thành phần được phân định rạch ròi theo nguyên tắc đơn trách nhiệm như sau:

1. **Tầng Giao diện người dùng (Phía Khách – `Tiếp nhận` và `Phản hồi`):**
   - *Khối `Tiếp nhận`:* Thu thập tọa độ định vị địa lý của thiết bị; thực hiện bộ lọc chất lượng ảnh tiền kỳ ngay trên thiết bị trước khi gửi (đo độ sáng vùng mặt trung tâm, phát hiện ngược sáng mạnh và đo độ sắc nét biên nhằm loại sớm ảnh quá tối, quá chói hoặc nhòe chuyển động); tự động chụp chuỗi **3 khung hình độc lập** liên tiếp cách nhau **100 ms** với kích thước giới hạn phù hợp; sinh khóa chống gửi trùng lặp cho mỗi lượt bấm nút và gửi yêu cầu điểm danh hoặc ảnh đăng ký mẫu về máy chủ.
   - *Khối `Phản hồi`:* Nhận xác nhận đã tiếp nhận ngay sau khi gửi (kèm mã phiên xác thực và mốc giờ chụp gốc); lắng nghe thông báo kết quả theo cơ chế đẩy thời gian thực kết hợp kênh hỏi trạng thái dự phòng; hiển thị kết quả cuối cùng cùng hướng dẫn khắc phục cụ thể cho từng tình huống (thành công, tháo phụ kiện che mặt, cảnh báo giả mạo hoặc lỗi hệ thống tạm thời).
   - *Ranh giới tin cậy:* Tầng giao diện chỉ đóng vai trò thu nhận và lọc chất lượng sơ bộ nhằm cải thiện trải nghiệm người dùng, **không** tham gia quyết định người thật hay khớp danh tính.

2. **Máy chủ nghiệp vụ (Core Backend):** Đóng vai trò nhạc trưởng kiểm soát toàn bộ quy tắc nghiệp vụ, phân quyền và tính toàn vẹn dữ liệu, gồm 3 khối chức năng chính:
   - *Khối tiếp nhận:* Xác thực phiên người dùng; kiểm tra hợp lệ vị trí địa lý theo hàng rào địa lý hoặc dải mạng chi nhánh; kiểm tra nhân viên đã đăng ký mẫu khuôn mặt gốc hay chưa; kiểm tra điều kiện đủ 3 khung hình có nội dung khác biệt hoàn toàn (chặn ảnh tĩnh lặp lại ngay ở cửa tiếp nhận); đối chiếu khóa chống gửi trùng lặp; **chốt mốc thời gian điểm danh thực tế** ngay tại thời điểm tiếp nhận; kiểm tra máy trạng thái ca làm việc (xác định đúng ca hợp lệ, nằm trong khung giờ cho phép vào/ra ca, chặn gửi đồng thời nhiều phiên cho cùng một ca và chặn lượt ra ca khi lượt vào ca của ca đó vẫn đang xử lý); tải 3 khung hình lên kho lưu trữ ảnh; lưu yêu cầu xác thực kèm thông điệp hộp thư đi vào cơ sở dữ liệu trong cùng một giao dịch rồi trả ngay xác nhận đã tiếp nhận cho giao diện.
   - *Khối điều phối:* Đóng vai trò cầu nối bất đồng bộ giữa Cơ sở dữ liệu, Hệ thống hàng đợi và Khối ghi nhận kết quả. Ở chiều gửi đi, khối này đọc các thông điệp hộp thư đi chờ gửi từ Cơ sở dữ liệu (ngay sau khi giao dịch tiếp nhận hoàn tất và qua cơ chế quét bù định kỳ nếu kết nối hàng đợi gián đoạn tạm thời) rồi đẩy thông điệp tham chiếu nhẹ sang **Hàng đợi yêu cầu**. Ở chiều nhận về, khối này đọc kết quả từ **Hàng đợi kết quả** (và tiếp nhận thông báo từ **Hàng đợi kết quả lỗi**), khử trùng lặp theo mã thông điệp, cập nhật trạng thái phiên xác thực trong Cơ sở dữ liệu (tuyệt đối không ghi đè phiên đã hoàn tất hoặc đã xử lý thủ công), rồi chuyển tiếp kết quả sang **Khối ghi nhận kết quả**.
   - *Khối ghi nhận kết quả:* Tiếp nhận kết quả hợp lệ từ Khối điều phối để ghi nhận bảng chấm công ngày và nhật ký lượt quẹt **theo đúng mốc thời gian chụp ban đầu** (giúp nhân viên không bị tính đi muộn oan nếu hàng đợi xử lý chậm vài giây); gắn đường dẫn ảnh khung hình khớp tốt nhất làm ảnh bằng chứng đối soát; đẩy thông báo kết quả về khối `Phản hồi` trên giao diện người dùng (cả khi thành công lẫn khi từ chối/lỗi); vận hành các tác vụ nền gồm khôi phục phiên treo quá hạn (mặc định quá **60 giây**, cho phép thử lại tối đa **3 lần**), dọn dẹp 2 khung hình dư thừa sau **7 ngày** lưu giữ (luôn giữ lại ảnh bằng chứng của phiên thành công và giữ trọn bộ 3 ảnh đối với phiên lỗi hoặc nghi giả mạo), đồng thời phục vụ quản trị viên hậu kiểm, thử lại hoặc phê duyệt thủ công các ca ngoại lệ có ghi nhật ký kiểm toán.

3. **Kho lưu trữ ảnh và Hệ thống hàng đợi (Mẫu Claim-Check):**
   - *Kho lưu trữ ảnh:* Lưu trữ 3 khung hình nhị phân của từng phiên xác thực tách biệt khỏi hàng đợi thông điệp, tránh làm phình bộ nhớ và nghẽn băng thông hàng đợi khi hàng trăm nhân viên điểm danh cùng lúc; đồng thời lưu giữ lâu dài ảnh bằng chứng đối soát và ảnh đại diện hồ sơ.
   - *Hệ thống hàng đợi:* Gồm **Hàng đợi yêu cầu** (chỉ truyền thông điệp tham chiếu nhẹ gồm mã phiên, danh sách khóa 3 ảnh, vector đặc trưng mẫu 512 chiều đã đăng ký và mốc thời gian chụp), **Hàng đợi kết quả** (truyền kết luận chuẩn hóa, khóa ảnh bằng chứng tốt nhất, khoảng cách đối sánh, điểm tin cậy sống và mã lỗi nếu có) và **Hàng đợi kết quả lỗi** (cách ly các thông điệp hỏng định dạng hoặc xử lý thất bại sau ngưỡng thử lại để không làm tắc nghẽn luồng chính).

4. **Dịch vụ Xử lý Nhận diện khuôn mặt và Chống giả mạo (Phi trạng thái):**
   - Vận hành hoàn toàn phi trạng thái (*stateless*), không lưu trữ dữ liệu cá nhân hay hình ảnh lâu dài; có thể mở rộng ngang nhiều tiến trình xử lý song song đọc chung từ hàng đợi yêu cầu.
   - Đảm nhiệm hai năng lực cốt lõi: (i) cung cấp nhánh xử lý đồng bộ phục vụ **đăng ký mẫu khuôn mặt gốc** (bắt buộc một khuôn mặt trần, không che khuất, trích xuất vector 512 chiều); và (ii) thực thi **đường ống xác thực 2 tầng ngắt sớm** cho các phiên điểm danh bất đồng bộ đọc từ hàng đợi rồi phát hành kết quả vào hàng đợi kết quả.

5. **Cơ sở dữ liệu nghiệp vụ và Kiểm toán:**
   - Lưu trữ bền vững vector đặc trưng khuôn mặt 512 chiều trên hồ sơ nhân sự (tương ứng thực thể Tài khoản người dùng ở Mục 2.2), trạng thái vòng đời các phiên xác thực khuôn mặt và nhật ký hộp thư đi/đến phục vụ đảm bảo toàn vẹn, bảng chấm công tổng hợp và chi tiết từng lượt chấm công kèm đường dẫn ảnh bằng chứng, cùng nhật ký kiểm toán cho mọi thao tác phê duyệt thủ công hay cảnh báo giả mạo.

---

### 2.3.2. Thiết kế các luồng nghiệp vụ đầu cuối

Dựa trên kiến trúc phân tầng ở Mục 2.3.1, hai luồng nghiệp vụ trọng tâm của phân hệ được thiết kế chặt chẽ nhằm bảo đảm tính nhất quán giữa dữ liệu mẫu gốc và dữ liệu kiểm tra thực tế tại thời điểm điểm danh.

#### a) Luồng đăng ký mẫu khuôn mặt gốc (Enrollment)

Luồng đăng ký mẫu khuôn mặt được thực hiện khi tiếp nhận nhân sự mới hoặc cập nhật lại mẫu sinh trắc học cho nhân viên (`UC-07`), tuân thủ 5 bước tuần tự:

1. **Tiếp nhận ảnh chân dung đầu vào:** Nhân sự phụ trách tải ảnh chân dung chính diện rõ nét của nhân viên lên giao diện quản trị; máy chủ nghiệp vụ kiểm tra định dạng tệp hợp lệ và giới hạn dung lượng (tối đa **4 MB**) trước khi chuyển sang dịch vụ xử lý ảnh.
2. **Tiền xử lý đồng nhất:** Dịch vụ xử lý chuẩn hóa hướng ảnh dựa theo siêu dữ liệu xoay ảnh (EXIF) và chuyển đổi về không gian màu chuẩn RGB. Quy trình tiền xử lý này được thiết kế dùng chung thống nhất với luồng điểm danh để loại bỏ sai lệch góc xoay và kênh màu giữa ảnh hồ sơ và ảnh máy ảnh trực tiếp.
3. **Kiểm tra đơn khuôn mặt và rào cản che phủ nghiêm ngặt:** Hệ thống phát hiện khuôn mặt và 5 điểm mốc hình học. Nếu không tìm thấy khuôn mặt hoặc phát hiện từ 2 khuôn mặt trở lên, hệ thống từ chối ngay nhằm tránh ghi nhận nhầm đặc trưng của người khác vào hồ sơ. Đặc biệt, theo chính sách an toàn dữ liệu mẫu gốc, ảnh có dấu hiệu che phủ ở vùng mắt hoặc vùng miệng đều bị từ chối cứng, tuyệt đối không lưu mẫu đeo khẩu trang hoặc kính râm làm mẫu chuẩn đối sánh về sau.
4. **Căn chỉnh và trích xuất vector đặc trưng 512 chiều:** Từ 5 điểm mốc (hai tâm mắt, đầu mũi, hai khóe miệng), khuôn mặt được biến đổi đồng dạng đưa về khung chuẩn kích thước **112 × 112 điểm ảnh**, thực hiện chuẩn hóa độ sáng cục bộ trên vùng mặt và trích xuất vector đặc trưng **512 chiều** đã chuẩn hóa độ dài đơn vị, đồng thời trả kèm ảnh khuôn mặt đã cắt gọn để nhân sự xem trước đối chiếu.
5. **Lưu hồ sơ và ảnh đại diện:** Khi nhân sự xác nhận lưu hồ sơ, máy chủ nghiệp vụ trích xuất lại (hoặc đối soát tính toàn vẹn 512 chiều của vector đặc trưng), lưu chuỗi vector vào hồ sơ nhân sự và lưu ảnh chân dung vào kho đối tượng để làm ảnh đại diện hệ thống.

#### b) Luồng điểm danh xác thực khuôn mặt 1:1 (Check-in / Check-out Verification)

Luồng điểm danh xác thực 1:1 (`UC-02`, khớp với biểu đồ tuần tự chi tiết của chức năng Điểm danh khuôn mặt) vận hành bất đồng bộ theo đúng **12 bước** được đánh số từ `(1)` đến `(12)` trên **Hình 2.11**:

- **Bước `(1)` – Thu nhận, tiền kiểm phía khách và gửi yêu cầu:** Nhân viên chọn ca làm việc và thao tác vào ca hoặc ra ca. Khối `Tiếp nhận` trên giao diện thu thập tọa độ định vị hiện tại, chụp khung hình đầu tiên để chạy bộ lọc chất lượng tiền kỳ (độ sáng trung tâm vùng mặt trong ngưỡng `[35, 230]`, không ngược sáng, độ sắc nét Laplacian đạt tối thiểu `65,0`). Nếu đạt, giao diện tự động chụp liên tiếp chuỗi **3 khung hình** cách nhau **100 ms**, tạo khóa chống gửi trùng lặp và gửi yêu cầu kèm tọa độ về Máy chủ nghiệp vụ.
- **Bước `(2)` – Kiểm tra điều kiện tiên quyết và lưu 3 ảnh xác thực:** `Khối tiếp nhận` của Máy chủ nghiệp vụ kiểm tra danh tính người dùng, hàng rào địa lý / dải mạng hợp lệ tại chi nhánh, xác nhận nhân viên đã có vector đặc trưng 512 chiều, kiểm tra 3 khung hình có nội dung khác biệt hoàn toàn theo mã băm, **chốt mốc thời gian điểm danh thực tế**, xác nhận trạng thái ca làm việc hợp lệ và không có phiên xác thực nào đang xử lý dở dang trên cùng ca, sau đó tải song song 3 ảnh xác thực lên **Kho lưu trữ ảnh**.
- **Bước `(3)` – Lưu yêu cầu xác thực, giờ điểm danh và hộp thư đi:** `Khối tiếp nhận` lưu bản ghi phiên xác thực mới ở trạng thái chờ phát hành (cùng mốc thời gian chụp đã chốt) kèm một bản ghi thông điệp hộp thư đi chứa tham chiếu nhẹ (mã phiên, khóa 3 ảnh, vector mẫu 512 chiều và mốc thời gian chụp) vào **Cơ sở dữ liệu** trong cùng một giao dịch, rồi **trả ngay thông báo đã tiếp nhận** cho giao diện người dùng.
- **Bước `(4)` – Đọc yêu cầu chờ gửi từ Cơ sở dữ liệu:** `Khối điều phối` lấy các bản ghi thông điệp hộp thư đi đang chờ phát hành từ **Cơ sở dữ liệu** (được kích hoạt ngay sau khi giao dịch Bước `(3)` hoàn tất, kèm cơ chế quét bù định kỳ để bảo đảm không thất thoát yêu cầu khi mạng gián đoạn).
- **Bước `(5)` – Đẩy thông điệp tham chiếu sang hàng đợi yêu cầu:** `Khối điều phối` phát hành thông điệp tham chiếu nhẹ vào **Hàng đợi yêu cầu** thuộc Hệ thống hàng đợi và đánh dấu trạng thái đang chờ xử lý.
- **Bước `(6)` và `(7)` – Dịch vụ Xử lý AI nhận yêu cầu và tải 3 ảnh xác thực:** Một tiến trình phi trạng thái của **Dịch vụ Xử lý AI** lấy thông điệp yêu cầu từ **Hàng đợi yêu cầu** (`6`) và tải đồng thời 3 ảnh tương ứng từ **Kho lưu trữ ảnh** về bộ nhớ xử lý (`7`), thực hiện tiền xử lý chuẩn hóa hướng ảnh và không gian màu.
- **Bước `(8)` – Thực thi đường ống 2 tầng và trả kết quả:** Dịch vụ Xử lý AI chạy đường ống xác thực 2 tầng ngắt sớm (chi tiết tại Mục 2.3.3), xác định mã kết quả cuối cùng, khoảng cách đối sánh, điểm tin cậy sống nhỏ nhất trong chuỗi và chỉ số khung hình khớp tốt nhất, sau đó đẩy thông điệp kết quả về **Hàng đợi kết quả** (hoặc chuyển sang **Hàng đợi kết quả lỗi** nếu thông điệp gặp sự cố xử lý không thể phục hồi).
- **Bước `(9)` – Tiếp nhận kết quả từ hàng đợi:** `Khối điều phối` đọc thông điệp từ **Hàng đợi kết quả** (và giám sát **Hàng đợi kết quả lỗi**), kiểm tra chống trùng lặp theo mã thông điệp, cập nhật trạng thái phiên xác thực vào **Cơ sở dữ liệu** nhưng tuyệt đối không ghi đè phiên đã hoàn tất hoặc đã được xử lý thủ công.
- **Bước `(10)` – Chuyển kết quả xử lý sang Khối ghi nhận kết quả:** `Khối điều phối` bàn giao kết quả xác thực đã chuẩn hóa cho `Khối ghi nhận kết quả` để thực thi bước nghiệp vụ cuối cùng.
- **Bước `(11)` – Ghi nhận bảng chấm công và ảnh bằng chứng:** Đối với phiên khớp hợp lệ, `Khối ghi nhận kết quả` đối chiếu đúng loại sự kiện vào ca hoặc ra ca, **lưu bản ghi chấm công và nhật ký lượt quẹt vào Cơ sở dữ liệu theo đúng mốc thời gian chụp ban đầu** (chốt tại Bước 3), gắn đường dẫn khung hình tốt nhất làm ảnh bằng chứng và đánh dấu phiên hoàn tất. Đối với phiên thất bại hoặc nghi giả mạo, dữ liệu chấm công không bị tạo ra.
- **Bước `(12)` – Trả kết quả điểm danh về giao diện người dùng:** `Khối ghi nhận kết quả` đẩy kết quả cuối cùng (thành công, từ chối nghiệp vụ hoặc cảnh báo lỗi) qua kênh thời gian thực về khối `Phản hồi` trên giao diện của nhân viên. Tác vụ nền định kỳ sau **7 ngày** sẽ dọn dẹp 2 ảnh phụ dư thừa của phiên thành công trên Kho lưu trữ ảnh nhằm tối ưu dung lượng.

Để giao tiếp giữa Dịch vụ Xử lý AI, Máy chủ nghiệp vụ và Tầng Giao diện được nhất quán ở mọi nhánh xử lý, hệ thống chuẩn hóa **8 trạng thái kết quả xác thực** như **Bảng 2.54**.

**Bảng 2.54: Chuẩn hóa mã trạng thái kết quả xác thực khuôn mặt**

| Mã trạng thái | Ý nghĩa nghiệp vụ | Điều kiện kích hoạt | Hành động hệ thống và phản hồi tới người dùng |
| :--- | :--- | :--- | :--- |
| **Khớp hợp lệ (`MATCH`)** | Xác thực người thật và đúng danh tính | Chuỗi khung hình qua tầng chống giả mạo và đạt tối thiểu `2/3` khung hình có khoảng cách Cosine ≤ `0,70` | Chọn ảnh tốt nhất làm bằng chứng, ghi công theo giờ chụp gốc và thông báo điểm danh thành công |
| **Không khớp (`MISMATCH`)** | Người thật nhưng không đúng chủ tài khoản | Đạt chống giả mạo trên khuôn mặt không bị che phủ nhưng số khung hình khớp `< 2/3` | Từ chối ghi nhận chấm công, hiển thị thông báo khuôn mặt không trùng khớp với hồ sơ |
| **Nghi ngờ giả mạo (`SPOOF_SUSPECTED`)** | Phát hiện ảnh chụp, màn hình phát lại hoặc khung hình lặp | Chỉ cần **1 khung hình** bị bộ phân loại chống giả mạo kết luận giả mạo, hoặc 3 khung hình gửi lên trùng lặp nội dung | Ngắt sớm toàn phiên ngay lập tức, đánh dấu từ chối giả mạo, giữ nguyên cả 3 ảnh để quản trị viên đối soát |
| **Bị che phủ (`OCCLUDED`)** | Khuôn mặt bị che khuất không đủ đặc trưng | Che đồng thời cả mắt và miệng; hoặc không thấy mặt nhưng tỉ lệ da `≥ 0,03`; hoặc che 1 vùng và đạt chống giả mạo nhưng trượt đối sánh | Từ chối ghi công và hướng dẫn cụ thể người dùng tháo khẩu trang, kính che mắt hoặc vật cản rồi thử lại |
| **Không thấy mặt (`NO_FACE`)** | Khung hình trống hoặc khuôn mặt lệch khỏi vùng chụp | Không phát hiện khuôn mặt và tỉ lệ vùng da `< 0,03` trên quá ngưỡng khung hình cho phép | Từ chối ghi công và yêu cầu nhân viên đưa khuôn mặt vào chính giữa khung hình, đủ ánh sáng |
| **Nhiều khuôn mặt (`MULTI_FACE`)** | Có từ 2 khuôn mặt trở lên trong cùng khung hình | Phát hiện nhiều hơn 1 khuôn mặt tại bước phân tích khung hình | Từ chối cả phiên để chống trà trộn ảnh/người lạ, yêu cầu chỉ một người đứng trước máy ảnh |
| **Dữ liệu không hợp lệ (`INVALID_INPUT`)** | Thiếu dữ liệu hoặc sai quy cách vector mẫu | Vector đặc trưng mẫu không đúng 512 chiều hoặc thiếu tập khung hình đầu vào | Chuyển trạng thái lỗi hệ thống, yêu cầu quản trị viên kiểm tra hoặc đăng ký lại mẫu khuôn mặt |
| **Gián đoạn dịch vụ (`AI_DOWN` / quá hạn)** | Dịch vụ xử lý tạm thời không phản hồi hoặc quá tải | Quá thời gian chờ (`60 giây`) sau tối đa `3 lần` thử lại hoặc thông điệp rơi vào hàng đợi lỗi | Thông báo tạm gián đoạn xác thực khuôn mặt, hỗ trợ quản trị viên hậu kiểm hoặc chấm công bổ sung |

---

### 2.3.3. Thiết kế cơ chế xử lý che phủ, chống giả mạo và đường ống 2 tầng ngắt sớm

Phần cốt lõi quyết định độ chính xác, khả năng chống gian lận và thông lượng chịu tải của phân hệ nằm ở cách tổ chức các lớp kiểm soát bên trong Dịch vụ Xử lý AI, được minh họa chi tiết tại **Hình 2.12**.

![Đường ống xác thực khuôn mặt 2 tầng có cơ chế Ngắt sớm](../diagrams/face-ai/hinh-2-12-duong-ong-xac-thuc-2-tang.png)

**Hình 2.12: Đường ống xác thực khuôn mặt 2 tầng có cơ chế Ngắt sớm**

#### a) Chính sách xử lý che phủ khuôn mặt (Occlusion Policy)

Thực tế vận hành cho thấy nhân viên thường đeo kính mắt hoặc khẩu trang khi di chuyển vào sảnh chấm công. Nếu từ chối cứng mọi trường hợp che phủ nhẹ sẽ gây tỉ lệ từ chối sai cao; ngược lại, nếu bỏ qua kiểm tra chất lượng và chống giả mạo sẽ tạo lỗ hổng an ninh. Vì vậy, phân hệ áp dụng chính sách che phủ cân bằng theo 3 nhánh quyết định:

1. **Nhánh không phát hiện được khuôn mặt (Che kín cực đoan vs. Khung trống):** Khi bộ phát hiện trả về `0` khuôn mặt, dịch vụ không vội kết luận trống khung hình mà tính thêm tỉ lệ điểm ảnh màu da trong không gian màu `YCbCr`. Nếu tỉ lệ da đạt tối thiểu **`0,03`** (dấu hiệu có khuôn mặt nhưng bị khẩu trang kín hoặc tay che làm mất cấu trúc phát hiện), hệ thống phân loại đúng bản chất là **Bị che phủ**; ngược lại mới kết luận **Không thấy mặt**.
2. **Nhánh che phủ đồng thời cả hai vùng mắt và miệng:** Khi phát hiện đúng 1 khuôn mặt có kích thước vùng mặt tối thiểu từ `60 × 60` điểm ảnh trở lên, vùng khuôn mặt được chia thành **3 dải ngang đều nhau** (trên: mắt/trán, giữa: mũi, dưới: miệng/cằm), chuẩn hóa độ sáng từng dải để tránh báo nhầm khi ngược sáng, rồi so sánh độ biến thiên nét cục bộ (phương sai Laplacian) giữa dải trên và dải dưới so với hai dải còn lại. Nếu cả điểm che phủ vùng miệng và điểm che phủ vùng mắt cùng đạt ngưỡng **`0,60`**, khuôn mặt không còn đủ thông tin sinh trắc học tin cậy nên bị **từ chối sớm** ngay ở Tầng 1 với trạng thái **Bị che phủ** trước khi chạy chống giả mạo và đối sánh.
3. **Nhánh chỉ che một vùng (đeo kính hoặc đeo khẩu trang):** Khung hình vẫn được phép đi qua bước chống giả mạo thụ động và đối sánh 1:1 (vẫn lưu lại điểm che phủ phục vụ kiểm toán). Nếu vượt qua chống giả mạo nhưng đối sánh danh tính thất bại do phụ kiện làm biến dạng đặc trưng, kết quả cuối cùng được quy về **Bị che phủ** để hướng dẫn người dùng tháo phụ kiện và chụp lại. Tuyệt đối **không bỏ qua bước chống giả mạo** khi có che phủ một phần.

#### b) Cơ chế chống giả mạo thụ động phía máy chủ (Passive PAD)

Toàn bộ quyết định thật/giả được thực thi **bắt buộc phía máy chủ**, không chấp nhận bất kỳ phán quyết chống giả mạo nào gửi từ trình duyệt phía khách. Quy trình chống giả mạo thụ động đánh giá mỗi khung hình theo hai lớp tín hiệu bổ trợ:

- **Lớp phân tích hình thái học sâu vùng mở rộng:** Thay vì cắt sát khuôn mặt, hệ thống mở rộng khung cắt theo hệ số **`2,7` lần** quanh tâm khuôn mặt (co giãn tỉ lệ nếu chạm biên ảnh để giữ nguyên hình học) và đưa về kích thước **`80 × 80` điểm ảnh** kênh màu BGR. Vùng nền mở rộng này giữ lại các dấu vết đặc trưng ở rìa tấn công như mép giấy in, khung viền điện thoại/máy tính bảng và nhiễu lưới điểm ảnh (moiré) của màn hình phát lại, từ đó xuất ra xác suất ảnh sống ban đầu (so với ngưỡng cơ sở `0,50`).
- **Lớp tổng hợp đặc trưng đa chiều và quyết định cuối:** Kết hợp xác suất ảnh sống của lớp hình thái cùng bộ đặc trưng vật lý và màu sắc trích xuất trực tiếp trên khung hình gồm độ nét tổng thể, điểm che phủ mắt/miệng, lược đồ phân bố màu 16 khoảng trên 3 kênh màu đỏ–lục–lam (`48` chiều), độ sáng trung bình, độ tương phản và tỉ lệ diện tích khuôn mặt trên khung hình (tổng hợp thành vector **56 đặc trưng**). Bộ phân lớp tổng hợp xuất ra **điểm tin cậy sống cuối cùng**; khung hình chỉ được công nhận là người thật khi điểm này đạt tối thiểu **`0,70`** (ưu tiên siết chặt để giảm thiểu nguy cơ lọt ảnh in và màn hình giả mạo).

#### c) Cơ chế đường ống 2 tầng ngắt sớm và bỏ phiếu đa số 3 khung hình

Đường ống xử lý giải quyết triệt để lỗi nghịch đảo thứ tự từng tồn tại ở kiến trúc cũ (nơi bước chống giả mạo chạy trước bước kiểm tra che phủ khiến người đeo khẩu trang dễ bị gắn nhầm nhãn giả mạo), đồng thời tối ưu mạnh chi phí tính toán theo **2 tầng tuần tự**:

- **Tầng 1 – Phát hiện, Che phủ và Chống giả mạo từng khung hình (kèm Ngắt sớm):**
  - Mỗi khung hình lần lượt đi qua thứ tự bất biến: *Phát hiện khuôn mặt và 5 điểm mốc → Kiểm tra đơn mặt → Kiểm tra che phủ → Chống giả mạo thụ động*.
  - **Quy tắc phủ quyết giả mạo tuyệt đối:** Chỉ cần **1 khung hình** trong chuỗi 3 khung hình bị kết luận nghi giả mạo, đường ống **ngắt sớm ngay lập tức** toàn bộ phiên với kết luận **Nghi ngờ giả mạo**, tiêu tốn **0 ms** cho các khung hình còn lại và toàn bộ Tầng 2 (kể cả trong kịch bản 2 khung hình khác có thể khớp mặt, nhằm chặn tấn công ghép xen kẽ khung hình giả).
  - **Quy tắc ngắt sớm mất đa số:** Đối với 3 khung hình yêu cầu tối thiểu `2/3` khung hình hợp lệ, nếu số khung hình gặp lỗi ở Tầng 1 vượt quá `1` (tức không còn khả năng đạt `2/3`), đường ống lập tức dừng Tầng 1 và trả về mã lỗi đầu tiên phát hiện được.

- **Tầng 2 – Xếp hạng chất lượng, Đối sánh theo lô và Bỏ phiếu đa số:**
  - Các khung hình vượt qua Tầng 1 (tối thiểu 2 ứng viên) được sắp xếp thứ tự ưu tiên theo 4 tiêu chí giảm dần: *(1) không bị che phủ (mặt trần ưu tiên trước) → (2) góc nhìn thẳng nhất (trị tuyệt đối tỉ lệ lệch ngang từ mắt và mũi nhỏ nhất) → (3) điểm tin cậy sống cao nhất → (4) độ nét Laplacian cao nhất*.
  - Từng ứng viên được căn chỉnh hình học dựa trên 5 điểm mốc về khung chuẩn **`112 × 112` điểm ảnh**, chuẩn hóa độ sáng cục bộ trên vùng mặt, trích xuất vector đặc trưng **512 chiều** chuẩn hóa độ dài đơn vị và tính **khoảng cách Cosine** (`1 - độ tương đồng Cosine`, nằm trong đoạn `[0, 2]`) so với vector mẫu đã đăng ký (khớp khi khoảng cách `≤ 0,70`).
  - **Chiến lược đối sánh theo lô Top-2 trước (Early Accept / Early Reject):** Hệ thống chỉ chạy trích xuất đặc trưng theo lô trên **2 ứng viên xếp hạng cao nhất** trước: nếu cả `2/2` khớp thì **chấp nhận sớm** ngay (không cần trích xuất khung hình thứ 3); nếu `0/2` khớp thì **từ chối sớm** ngay (vì không thể đạt `2/3`); chỉ khi kết quả là `1/2` mới xử lý bổ sung ứng viên thứ 3 để phân thắng bại.
  - Khi đạt tối thiểu `2/3` khung hình khớp, hệ thống chọn **khung hình khớp có chất lượng tổng hợp cao nhất** (ưu tiên không che phủ, góc nhìn thẳng, khoảng cách nhỏ nhất và độ nét cao nhất) làm **ảnh bằng chứng đối soát** lưu vào nhật ký lượt chấm công.

#### d) Phân tích ranh giới an toàn thiết kế

Với đặc thù phần cứng phổ thông là máy ảnh màu 2D thông thường (không có cảm biến hồng ngoại hoặc đo chiều sâu 3D), bản thiết kế xác định rõ hai giới hạn vật lý không thể giải quyết tuyệt đối chỉ bằng thuật toán thị giác đơn thuần: (i) **cặp song sinh cùng trứng** có cấu trúc khuôn mặt gần như đồng nhất khiến khoảng cách đặc trưng nhỏ hơn ngưỡng phân tách thông thường; và (ii) **tấn công giả mạo sâu tinh vi** hoặc thiết bị phát màn hình độ phân giải siêu cao trong điều kiện ánh sáng kiểm soát đặc biệt.

Để khép kín lỗ hổng này, hệ thống áp dụng **chiến lược phòng vệ đa lớp**: kết hợp bắt buộc xác thực khuôn mặt với hàng rào địa lý / dải mạng chi nhánh, chặn phát lại khung hình tĩnh trùng lặp, lưu giữ toàn bộ chuỗi 3 khung hình đối với các phiên lỗi hoặc nghi giả mạo để phục vụ hậu kiểm, lưu vết nhật ký kiểm toán và hỗ trợ rà soát đối chiếu ảnh bằng chứng định kỳ bởi cấp quản lý.

---

### 2.3.4. Thiết kế tiêu chí đánh giá và kịch bản kiểm thử phân hệ

Chất lượng và hiệu năng của phân hệ Nhận diện khuôn mặt và Chống giả mạo được lượng hóa thông qua hệ thống chỉ tiêu tại **Bảng 2.55** và được kiểm chứng theo bộ kịch bản thiết kế chuẩn tại **Bảng 2.56**.

**Bảng 2.55: Hệ thống chỉ tiêu đánh giá chất lượng và hiệu năng phân hệ**

| Nhóm chỉ tiêu | Tên chỉ tiêu | Công thức / Định nghĩa | Mục tiêu thiết kế |
| :--- | :--- | :--- | :--- |
| **Chính xác sinh trắc học** | Tỉ lệ chấp nhận sai (`FAR`) | Tỉ lệ cặp khác người bị nhận nhầm là khớp tại ngưỡng vận hành | Càng thấp càng tốt (`< 0,1%` khi hiệu chuẩn trên tập người dùng thực tế) |
| **Chính xác sinh trắc học** | Tỉ lệ từ chối sai (`FRR`) | Tỉ lệ cặp cùng người bị từ chối sai tại ngưỡng vận hành | Thấp và ổn định ngay cả khi đeo kính hoặc khẩu trang một phần |
| **Chính xác sinh trắc học** | Tỉ lệ lỗi nửa tổng (`HTER`) và `ROC-AUC` | Trung bình cộng của `FAR` và `FRR`; diện tích dưới đường cong `ROC` | Đạt ngưỡng phân tách cao cho cả nhánh đối sánh 512 chiều và nhánh chống giả mạo |
| **Chống giả mạo** | Tỉ lệ lọt giả mạo theo loại tấn công | Tỉ lệ ảnh in, màn hình điện thoại/máy tính bảng bị nhận nhầm là người thật | Ngắt sớm 100% phiên khi có tối thiểu 1 khung hình vượt ngưỡng cảnh báo giả mạo |
| **Hiệu năng hệ thống** | Thời gian phản hồi tiếp nhận yêu cầu | Từ lúc người dùng bấm điểm danh đến khi nhận xác nhận tiếp nhận | Trả kết quả tiếp nhận tức thì (`< 1 giây`), không chờ suy luận thị giác |
| **Hiệu năng hệ thống** | Độ trễ xử lý xác thực đầu cuối | Tổng thời gian qua hàng đợi, suy luận 2 tầng, ghi công và đẩy thông báo | Phản hồi trọn vẹn trong vài giây dưới tải đồng thời đầu/cuối ca |

**Bảng 2.56: Kịch bản kiểm thử phân hệ Nhận diện khuôn mặt và Chống giả mạo**

| Mã KB | Kịch bản kiểm thử | Điều kiện đầu vào | Kết quả thiết kế kỳ vọng |
| :---: | :--- | :--- | :--- |
| **KT-Face-01** | Đăng ký mẫu khuôn mặt trần hợp lệ | 1 ảnh chính diện rõ nét, không che phụ kiện, đúng 1 khuôn mặt | Trích xuất thành công vector 512 chiều, lưu hồ sơ và ảnh đại diện |
| **KT-Face-02** | Đăng ký mẫu bị che phủ hoặc nhiều mặt | Ảnh đeo khẩu trang/kính râm, không có mặt hoặc có ≥ 2 người | Từ chối ngay lập tức kèm thông báo đúng nguyên nhân, không ghi đè mẫu |
| **KT-Face-03** | Điểm danh hợp lệ trong phạm vi chi nhánh | Nhân viên đúng ca, trong hàng rào địa lý, 3 khung hình người thật khác nhau | Tiếp nhận ngay, Tầng 1 đạt, Tầng 2 khớp ≥ 2/3, ghi công đúng giờ bấm nút và lưu ảnh tốt nhất |
| **KT-Face-04** | Điểm danh có che một vùng (đeo kính / khẩu trang) | 3 khung hình người thật có đeo kính hoặc khẩu trang hợp lệ | Cho phép đi qua Tầng 1 tới PAD & đối sánh; khớp thì cho qua, đạt PAD nhưng trượt khớp thì trả `Bị che phủ` |
| **KT-Face-05** | Điểm danh bị che cả mắt và miệng hoặc che kín | Khung hình có điểm che phủ cả 2 vùng `≥ 0,60`, hoặc 0 mặt nhưng tỉ lệ da `≥ 0,03` | Ngắt sớm tại Tầng 1 với mã `Bị che phủ` trước bước PAD và trích xuất đặc trưng |
| **KT-Face-06** | Tấn công giả mạo ảnh in hoặc màn hình | Giơ ảnh chân dung in giấy hoặc phát video trên điện thoại (kể cả xen kẽ 1 khung giả) | Ngắt sớm toàn phiên với kết luận `Nghi ngờ giả mạo`, 0 ms cho Tầng 2, giữ trọn 3 ảnh đối soát |
| **KT-Face-07** | Tấn công gửi lặp khung hình tĩnh hoặc ngoài vùng | Gửi 3 khung hình giống hệt nhau; hoặc tọa độ nằm ngoài hàng rào địa lý chi nhánh | Bị chặn ngay tại Khối Tiếp nhận của Máy chủ nghiệp vụ trước khi đưa vào hàng đợi |
| **KT-Face-08** | Điểm danh nhầm người hoặc có người thứ hai | Người thật khác danh tính; hoặc khung hình xuất hiện từ 2 khuôn mặt trở lên | Trả về `Không khớp` hoặc `Nhiều khuôn mặt`, tuyệt đối không chọn 1 mặt để đối sánh |
| **KT-Face-09** | Đứt gãy hàng đợi hoặc gián đoạn dịch vụ xử lý | Dịch vụ Xử lý AI ngừng hoạt động quá 60 giây hoặc thông điệp hỏng vào DLQ | Tự động thử lại tối đa 3 lần; quá ngưỡng chuyển lỗi hệ thống để quản trị viên hậu kiểm |

Để bảo đảm tính nhất quán xuyên suốt giữa phân tích nghiệp vụ, thiết kế dữ liệu và thiết kế phân hệ, **Bảng 2.57** thiết lập ma trận truy vết chéo của phân hệ Nhận diện khuôn mặt và Chống giả mạo.

**Bảng 2.57: Ma trận truy vết chéo phân hệ Nhận diện khuôn mặt và Chống giả mạo**

| Thành phần / Quy trình thiết kế (`Mục 2.3`) | Use Case liên quan (`Mục 2.1`) | Biểu đồ tuần tự tham chiếu | Lớp thực thể và bảng dữ liệu (`Mục 2.2`) |
| :--- | :--- | :--- | :--- |
| Luồng đăng ký mẫu khuôn mặt gốc (`Mục 2.3.2a`) | `UC-07` *(Tiếp nhận hồ sơ nhân sự)* | `sd-07b-tiep-nhan-ho-so-nhan-su` | Lớp `User` (thuộc tính vector khuôn mặt và ảnh đại diện) — bảng `users` |
| Khối Tiếp nhận điểm danh, kiểm tra địa lý & ca (`Mục 2.3.1`, `2.3.2b`) | `UC-02` *(Điểm danh khuôn mặt)* | `sd-02-diem-danh-khuon-mat` | Lớp `Branch`, `UserShiftSchedule`, `Attendance` — bảng `branches`, `user_shift_schedules`, `attendances` |
| Đường ống xác thực 2 tầng ngắt sớm & chọn ảnh tốt nhất (`Mục 2.3.3`) | `UC-02` *(Điểm danh khuôn mặt)* | `sd-02-diem-danh-khuon-mat` | Lớp `User`, `Attendance`, `AttendanceLog` (ảnh đối soát) — bảng `users`, `attendances`, `attendance_logs` |
| Xử lý ngoại lệ, khôi phục phiên treo & quản trị viên hậu kiểm (`Mục 2.3.1`, `2.3.2b`) | `UC-02`, `UC-13` *(Quản trị kỹ thuật & kiểm toán)* | `sd-02-diem-danh-khuon-mat`, `sd-13-quan-tri-he-thong` | Lớp `AuditLog`, `SystemMetadata` — bảng `audit_logs`, `system_metadata` *(cùng hạ tầng phiên xác thực và hộp thư đi/đến)* |
