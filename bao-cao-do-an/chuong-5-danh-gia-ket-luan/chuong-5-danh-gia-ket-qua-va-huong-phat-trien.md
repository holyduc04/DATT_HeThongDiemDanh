# CHƯƠNG 5: ĐÁNH GIÁ KẾT QUẢ VÀ HƯỚNG PHÁT TRIỂN

Sau quá trình tìm hiểu bài toán thực tế, phân tích thiết kế hệ thống, lựa chọn công nghệ, cài đặt và kiểm thử sản phẩm, chương này trình bày phần đánh giá tổng thể kết quả đạt được của đồ án so với mục tiêu ban đầu. Đồng thời, chương cũng phân tích những ưu điểm nổi bật, thẳng thắn nhìn nhận các hạn chế còn tồn tại và đề xuất hướng phát triển phù hợp cho hệ thống trong tương lai.

---

## 5.1. Đánh giá kết quả đạt được

Đối chiếu với mục tiêu và phạm vi đề ra từ đầu đồ án, hệ thống chấm công thông minh tích hợp nhận diện khuôn mặt, quản trị nhân sự – tiền lương và trợ lý ảo nội bộ đã được xây dựng hoàn chỉnh và vận hành ổn định. Kết quả đạt được thể hiện rõ qua các khía cạnh sau:

**Về mặt phân tích và thiết kế hệ thống:**
Đồ án đã hoàn thiện quy trình phân tích yêu cầu bài toán cho mô hình doanh nghiệp nhiều chi nhánh và nhiều phòng ban chuyên môn. Các yêu cầu chức năng và phi chức năng được xác định rõ ràng, thống nhất xuyên suốt từ mô hình ca sử dụng, phân cấp tác nhân, biểu đồ lớp, lược đồ cơ sở dữ liệu cho đến các kịch bản tương tác giữa các thành phần. Thiết kế tổng thể bảo đảm sự gắn kết chặt chẽ giữa các phân hệ nghiệp vụ truyền thống với hai phân hệ ứng dụng trí tuệ nhân tạo là nhận diện khuôn mặt và trợ lý ảo hỗ trợ nhân viên.

**Về mặt xây dựng và hoàn thiện chức năng:**
Hệ thống đã đáp ứng đầy đủ quy trình vận hành khép kín trong quản trị nhân sự và chấm công tại doanh nghiệp, bao gồm:
- *Quản lý tổ chức và phân quyền:* Thiết lập được cơ cấu chi nhánh, phòng ban phân cấp, danh mục chức danh và hồ sơ nhân sự. Cơ chế phân quyền chặt chẽ theo vai trò kết hợp với chức năng chuyên môn của từng phòng ban và phạm vi quản lý dữ liệu giúp phân tách rõ trách nhiệm giữa nhân viên, trưởng phòng, khối nhân sự, khối tiền lương, ban giám đốc và bộ phận quản trị kỹ thuật.
- *Chấm công sinh trắc học và quản lý ca làm việc:* Triển khai thành công quy trình đăng ký khuôn mặt mẫu và điểm danh vào ca, ra ca trực tuyến thông qua máy ảnh trên thiết bị người dùng, kết hợp kiểm tra người thật chống giả mạo và xác nhận vị trí địa lý hợp lệ tại chi nhánh. Hệ thống hỗ trợ linh hoạt nhiều loại ca làm việc khác nhau (bao gồm cả ca đêm và lịch làm bù), lưu giữ ảnh đối soát và phản hồi kết quả tức thời cho người dùng.
- *Quản lý đơn từ, chốt công và tính lương:* Xây dựng hoàn chỉnh luồng gửi, theo dõi, thu hồi và phê duyệt các loại đơn từ hành chính như nghỉ phép, làm thêm giờ, giải trình chấm công, đổi ca và làm việc từ xa. Dữ liệu công sau khi được xác nhận theo từng phòng ban và khóa kỳ sẽ tự động liên thông sang phân hệ tính lương, quản lý bảo hiểm, tạm ứng, điều chỉnh sau kỳ và lập lệnh chi trả, kèm theo khả năng xuất báo cáo phục vụ đối soát.
- *Trợ lý ảo hỗ trợ nội bộ:* Hoàn thiện công cụ hỏi đáp bằng tiếng Việt tự nhiên cho phép nhân viên tra cứu quy chế, nội quy đã ban hành, xem nhanh thông tin công vụ, lịch làm việc, ngày công, phép năm hay thu nhập trong phạm vi quyền hạn của mình, đồng thời hỗ trợ khởi tạo hoặc thu hồi nhanh một số loại đơn từ sau khi có xác nhận trực tiếp từ người dùng.

**Về mặt triển khai và kiểm thử:**
Các thành phần của hệ thống đã được đóng gói đồng bộ, dễ dàng cài đặt và vận hành thống nhất trên cùng một môi trường triển khai. Hệ thống trải qua quá trình kiểm thử theo từng chức năng nghiệp vụ, kiểm thử phân quyền bảo mật theo từng nhóm người dùng và kiểm thử thực tế hai phân hệ trí tuệ nhân tạo. Kết quả cho thấy các luồng nghiệp vụ chính hoạt động đúng thiết kế, giao diện nhất quán, thân thiện và sử dụng thuận tiện trên cả máy tính lẫn thiết bị di động.

---

## 5.2. Ưu điểm của hệ thống

Qua quá trình xây dựng và thử nghiệm, hệ thống thể hiện một số ưu điểm đáng chú ý sau:

- **Khép kín và đồng bộ hóa quy trình nghiệp vụ:** Thay vì để chấm công, quản lý đơn từ và tính lương vận hành rời rạc trên nhiều công cụ khác nhau, hệ thống kết nối xuyên suốt từ khâu phân ca, ghi nhận công hằng ngày cho tới chốt công cuối tháng, tính lương và đối soát chi trả. Nhờ đó, doanh nghiệp giảm đáng kể thao tác nhập liệu thủ công và hạn chế tối đa sai lệch số liệu giữa các bộ phận.
- **Tăng cường tính minh bạch và chống gian lận chấm công:** Việc kết hợp đồng thời nhận diện khuôn mặt, kiểm tra người thật chống giả mạo phía máy chủ, xác thực vị trí địa lý tại chi nhánh và lưu ảnh đối soát giúp ngăn chặn hiệu quả tình trạng điểm danh hộ hoặc dùng ảnh chụp, màn hình điện thoại để qua mặt hệ thống. Cơ chế xử lý bất đồng bộ còn giúp ghi nhận đúng thời điểm nhân viên thao tác, tránh tình trạng bị tính đi muộn oan vào giờ cao điểm.
- **Phân quyền chặt chẽ và bảo đảm tính toàn vẹn dữ liệu:** Mọi thao tác kiểm tra quyền truy cập đều được thực thi trực tiếp tại máy chủ thay vì phụ thuộc vào giao diện hiển thị. Hệ thống tuân thủ nguyên tắc tách bạch nhiệm vụ, không cho phép tự phê duyệt hay truy cập vượt cấp, đồng thời ghi nhận đầy đủ nhật ký thao tác trên các dữ liệu nhạy cảm như bảng công, bảng lương, lệnh chi và cấu hình hệ thống để phục vụ kiểm toán khi cần.
- **Trợ lý ảo thiết thực, an toàn và bám sát dữ liệu thực tế:** Trợ lý ảo không trả lời cảm tính mà dựa trên kho quy chế nội bộ còn hiệu lực và dữ liệu thực tế của doanh nghiệp theo đúng quyền hạn của người hỏi. Các yêu cầu có thể làm thay đổi dữ liệu đều phải qua bước hiển thị bản nháp để người dùng xác nhận rõ ràng trước khi thực thi, giúp tăng sự tiện lợi mà vẫn giữ được độ tin cậy cao.
- **Tối ưu chi phí triển khai và dễ mở rộng:** Hệ thống được tổ chức tách biệt rõ giữa phần xử lý nghiệp vụ và phần xử lý trí tuệ nhân tạo, có thể vận hành ổn định trên cấu hình máy chủ phổ thông mà không đòi hỏi phần cứng đồ họa chuyên dụng đắt tiền. Giao diện tiếng Việt thống nhất, trực quan và khả năng đóng gói gọn nhẹ giúp doanh nghiệp thuận tiện triển khai cũng như bảo trì về sau.

---

## 5.3. Hạn chế của hệ thống

Bên cạnh những kết quả đạt được, do giới hạn về thời gian thực hiện, trang thiết bị thử nghiệm và phạm vi của một đồ án cuối kỳ, hệ thống vẫn còn một số hạn chế cần tiếp tục khắc phục:

- **Giới hạn của công nghệ nhận diện trên máy ảnh phổ thông:** Do hệ thống tận dụng máy ảnh thông thường trên máy tính và điện thoại (không có cảm biến chiều sâu hay hồng ngoại chuyên dụng), khả năng phòng chống giả mạo vẫn tồn tại giới hạn nhất định trước các hình thức tấn công tinh vi như sử dụng video giả mạo chất lượng rất cao trong điều kiện ánh sáng đặc biệt, mặt nạ mô phỏng khuôn mặt hoặc trường hợp đặc biệt là cặp song sinh cùng trứng.
- **Chưa có tập dữ liệu thực tế quy mô lớn để hiệu chuẩn tối ưu:** Các ngưỡng đánh giá nhận diện và chống giả mạo hiện nay chủ yếu dựa trên mô hình tiền huấn luyện kết hợp với bộ mẫu kiểm thử ở quy mô vừa và nhỏ. Hệ thống chưa có điều kiện thu thập dữ liệu vận hành phong phú tại một doanh nghiệp thực tế với nhiều điều kiện ánh sáng, thiết bị và góc chụp khác nhau để tinh chỉnh độ cân bằng tối ưu giữa tỉ lệ nhận nhầm và tỉ lệ từ chối sai.
- **Cấu trúc cơ sở dữ liệu cài đặt còn phát sinh sự phân mảnh:** Trong quá trình phát triển và bổ sung dần các nghiệp vụ phức tạp, cơ sở dữ liệu cài đặt thực tế xuất hiện một số bảng bị tách nhỏ và tồn đọng một phần cấu trúc cũ so với mô hình thiết kế tinh gọn đã chuẩn hóa. Dù hệ thống đã bước đầu dọn dẹp các thành phần không còn sử dụng, việc hợp nhất triệt để toàn bộ lược đồ dữ liệu vẫn cần thêm thời gian để bảo đảm an toàn cho các chức năng đang hoạt động.
- **Khâu thanh toán ngân hàng mới dừng ở mức mô phỏng:** Quy trình lập lệnh chi và đối soát kết quả chuyển khoản hiện mới được kiểm chứng thông qua dịch vụ giả lập ngân hàng nội bộ, chưa thể kết nối trực tiếp tới hệ thống ngân hàng thương mại thực tế hay tích hợp chứng thư số pháp lý do những ràng buộc về tài khoản doanh nghiệp và quy định triển khai thực tế.
- **Chưa có ứng dụng di động riêng và chưa kiểm thử tải ở quy mô lớn:** Người dùng di động hiện truy cập hệ thống thông qua trình duyệt web nên vẫn phụ thuộc vào kết nối mạng ổn định và chính sách cấp quyền máy ảnh, định vị của từng trình duyệt. Bên cạnh đó, hệ thống mới dừng ở mức kiểm thử chức năng và hiệu năng trên môi trường đơn máy chủ, chưa thực hiện thử nghiệm chịu tải phân tán với hàng nghìn người dùng truy cập đồng thời.
- **Mức độ phụ thuộc vào dịch vụ ngôn ngữ bên ngoài đối với câu hỏi phức tạp:** Mặc dù trợ lý ảo đã có nhánh dự phòng nội bộ để duy trì tra cứu cơ bản khi mất kết nối bên ngoài, khả năng xử lý các câu hỏi dài, đa điều kiện hoặc hội thoại tự nhiên phức tạp vẫn đạt hiệu quả tốt nhất khi kết nối tới các dịch vụ mô hình ngôn ngữ lớn bên ngoài, kéo theo chi phí vận hành và yêu cầu cân nhắc về bảo mật dữ liệu tại các đơn vị có chính sách cô lập mạng nghiêm ngặt.

---

## 5.4. Hướng phát triển trong tương lai

Để khắc phục các hạn chế đã nêu và từng bước hoàn thiện sản phẩm hướng tới triển khai thực tế tại doanh nghiệp, hệ thống có thể được phát triển mở rộng theo các hướng sau:

- **Tái cấu trúc và chuẩn hóa hoàn toàn cơ sở dữ liệu thực tế:** Thực hiện từng bước lộ trình hợp nhất cơ sở dữ liệu cài đặt về đúng mô hình thiết kế tinh gọn đã đề xuất, đặc biệt là gom nhóm các loại đơn từ cùng bản chất, tinh giản cấu trúc phân quyền và tách bạch hoàn toàn nhật ký lượt chấm công với bảng tổng hợp ngày. Điều này sẽ giúp nâng cao hiệu năng truy vấn, giảm độ phức tạp mã nguồn và thuận tiện cho việc bảo trì lâu dài.
- **Nâng cao độ chính xác và an toàn sinh trắc học:** Tiến hành thu thập dữ liệu thử nghiệm đa dạng hơn trong môi trường doanh nghiệp thực tế để hiệu chuẩn các ngưỡng nhận diện phù hợp cho từng ca làm việc và điều kiện ánh sáng. Đồng thời, bổ sung cơ chế kiểm tra tương tác chủ động kết hợp thụ động đối với các trường hợp nghi ngờ, hỗ trợ kết nối thiết bị chấm công chuyên dụng có cảm biến hồng ngoại hoặc chiều sâu, và nghiên cứu cơ chế tự động cập nhật mẫu khuôn mặt có kiểm duyệt khi nhân viên thay đổi ngoại hình theo thời gian.
- **Xây dựng ứng dụng di động gốc và hỗ trợ chấm công ngoại tuyến:** Phát triển ứng dụng di động chuyên biệt nhằm tối ưu trải nghiệm sử dụng máy ảnh, tăng cường khả năng phát hiện giả lập vị trí, gửi thông báo đẩy trực tiếp và cho phép lưu tạm dữ liệu chấm công khi nhân viên làm việc ở khu vực sóng yếu để tự động đồng bộ lại khi có kết nối mạng.
- **Tích hợp thực tế với ngân hàng và hệ sinh thái phần mềm doanh nghiệp:** Thay thế thành phần giả lập bằng kết nối trực tiếp tới cổng thanh toán doanh nghiệp của các ngân hàng thương mại, tích hợp chữ ký số hợp chuẩn cho quy trình duyệt chi, đồng thời mở rộng liên kết với hệ thống đăng nhập tập trung, phần mềm kế toán và cổng kê khai bảo hiểm xã hội điện tử.
- **Phát triển trợ lý ảo tự chủ và phân tích dữ liệu quản trị nhân sự:** Nghiên cứu triển khai các mô hình ngôn ngữ mã nguồn mở gọn nhẹ vận hành ngay trên hạ tầng nội bộ của doanh nghiệp nhằm chủ động hoàn toàn về dữ liệu và giảm chi phí dịch vụ bên ngoài. Song song đó, mở rộng phân hệ thống kê và phân tích dữ liệu nhân sự giúp ban lãnh đạo theo dõi sớm xu hướng đi muộn, biến động tăng ca, quỹ lương và nhu cầu nhân lực theo từng phòng ban.
- **Hoàn thiện quy trình tự động hóa triển khai và mở rộng quy mô:** Xây dựng quy trình tích hợp, kiểm thử và triển khai tự động trên hạ tầng điện toán đám mây có khả năng tự động mở rộng năng lực xử lý vào các khung giờ cao điểm đầu và cuối ca, kết hợp hệ thống giám sát tập trung và kiểm thử chịu tải định kỳ để sẵn sàng phục vụ các doanh nghiệp có quy mô nhân sự lớn.

---

## Kết luận chương

Chương 5 đã tổng kết và đánh giá khách quan những kết quả mà đồ án đạt được trên các phương diện phân tích thiết kế, cài đặt chức năng, kiểm thử và đóng gói triển khai. Hệ thống đã hoàn thành mục tiêu xây dựng một giải pháp quản trị nhân sự, chấm công sinh trắc học, tính lương khép kín và hỗ trợ tra cứu qua trợ lý ảo, mang lại tính minh bạch, bảo mật và tự động hóa cao trong vận hành doanh nghiệp. Bên cạnh đó, những hạn chế mang tính thực tế về thiết bị thu nhận hình ảnh phổ thông, dữ liệu hiệu chuẩn, độ phân mảnh của cơ sở dữ liệu cài đặt, phạm vi mô phỏng ngân hàng cũng như khả năng chịu tải quy mô lớn đã được chỉ rõ làm cơ sở đề xuất lộ trình cải tiến cụ thể, có tính khả thi cao cho các giai đoạn phát triển tiếp theo của hệ thống.
