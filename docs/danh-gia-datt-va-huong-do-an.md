# Hệ thống điểm danh DATT: đã có gì, thiếu gì, làm tiếp gì

> Rà soát mã nguồn · Đồ án tốt nghiệp · 2 thành viên

Rà soát toàn bộ `core-backend` và `ai-face-service`, đối chiếu với tiêu chí chấm đồ án tốt nghiệp, rồi xếp hạng năm hướng phát triển theo mức độ phù hợp thực tế.

| Chỉ số | Giá trị |
|---|---|
| Mã Java | 5.011 dòng, 52 file |
| Mã frontend | 5.897 dòng, 14 trang |
| Entity JPA | 8 |
| REST endpoint | ~40 |
| **Unit test** | **0** |
| **Lớp chống giả mạo** | **0** |

---

## 01 · Kết luận nhanh

Base này **mạnh hơn mặt bằng đồ án thông thường** về độ phủ nghiệp vụ. Nó chạy thật, có workflow duyệt đơn nhiều loại, có cron chốt công, có xuất Excel nhiều sheet, có audit log, đóng gói Docker gọn gàng. Nếu chỉ cần "một hệ thống hoạt động", nó đã xong.

Vấn đề là hội đồng không chấm độ phủ tính năng. Họ chấm **đóng góp kỹ thuật đo được**. Và ở đúng chỗ đó, base đang trống: phần "AI" thực chất là gọi một thư viện có sẵn với một ngưỡng cố định, phần "chống gian lận" chưa chống được kiểu tấn công đơn giản nhất, và không có một con số đánh giá nào để đưa vào báo cáo.

> **Cần phân biệt hai loại việc.** Nhóm việc thứ nhất là sửa lỗi và bù nợ kỹ thuật — bắt buộc phải làm, nhưng viết vào luận văn không được điểm. Nhóm thứ hai là đóng góp mới có thí nghiệm và số liệu — đây mới là phần được chấm.
>
> Phần lớn thời gian nên dồn vào nhóm thứ hai. Nhóm thứ nhất làm vừa đủ để hệ thống không sập khi demo và không bị hỏi khó.

---

## 02 · Điểm mạnh đã có

Đây là những thứ không cần làm lại. Ghi nhận đúng để khỏi phí thời gian viết lại thứ đã tốt.

**Tách microservice hợp lý** — Java lo nghiệp vụ, Python lo thị giác máy tính. Giao tiếp qua REST có API key. Đây là ranh giới đúng, và nó cho phép nâng cấp mô hình AI mà không đụng backend.

**Logic ca đêm xuyên ngày** — `calculateActualWorkingMinutes` xử lý ca 22:00–06:00 bằng cách dời mốc chặn qua ngày hôm sau. Nhiều đồ án bỏ qua ca đêm hoàn toàn.

**Ca hiệu lực theo ngày** — `getEffectiveShift` ưu tiên lịch xếp riêng rồi mới rơi về ca mặc định của nhân viên. Mô hình này đúng và mở rộng được.

**Phân quyền chi tiết** — `SecurityConfig` khai báo quyền theo từng method và path, không dùng một luật chung. Manager còn bị chặn thao tác ngoài phòng ban ở tầng controller.

**Audit log có old/new value** — Ghi cả giá trị trước và sau khi sửa, kèm người thực hiện. Đủ để truy vết tranh chấp công.

**Bốn loại đơn từ** — Nghỉ phép, tăng ca, làm từ xa, giải trình sai giờ; mỗi loại có luồng duyệt riêng.

**Báo cáo Excel nhiều sheet** — Sheet tổng quan cộng sheet chi tiết theo từng phòng ban, có tô màu trạng thái, tự canh độ rộng cột.

**Hạ tầng đóng gói sẵn** — Docker Compose có healthcheck, biến môi trường tách bạch, seed admin, hỗ trợ cả MySQL trong container lẫn ngoài host.

---

## 03 · Thiếu sót và lỗi thực tế

Tất cả đều đối chiếu được với mã nguồn. Mức độ: 🔴 sai kết quả hoặc thủng bảo mật · 🟠 nợ kỹ thuật sẽ bị hỏi khi bảo vệ · ⚪ chất lượng mã.

### A · Tính đúng đắn nghiệp vụ

#### 🔴 Nhánh tính lương chết, phạt sai tiền

Trong `ReportService.java:87`, điều kiện `status.contains("LATE")` khớp luôn cả giá trị `LATE_AND_EARLY_LEAVE`. Nhánh xử lý riêng cho trạng thái đó ở **dòng 93–96** vì vậy không bao giờ chạy được.

*Hậu quả:* Nhân viên vừa đi muộn vừa về sớm chỉ bị tính một lỗi. Biến `earlyLeaveDays` không tăng, tiền phạt thiếu 50.000đ mỗi lần. Bảng lương xuất ra sai số tiền thật.

#### 🔴 Tăng ca được duyệt nhưng không vào lương

`AttendanceService.java:191` có tính giờ OT — khi có đơn OT được duyệt thì bỏ chặn giờ ra. Nhưng `generateMonthlyPayroll` chỉ đếm *số ngày công*, không hề đọc tới trường `totalHours`.

*Hậu quả:* Toàn bộ luồng đăng ký và duyệt tăng ca không ảnh hưởng gì tới tiền lương. Nhân viên OT 40 giờ trong tháng nhận đúng bằng người không OT.

#### 🔴 Nhân viên ca đêm không bao giờ bị chốt vắng

`AttendanceScheduler.java:71` chỉ tạo bản ghi `VẮNG MẶT` khi `!isOvernight`. Người làm ca đêm nghỉ không phép sẽ không có bản ghi nào trong tháng.

*Hậu quả:* Khi tính lương, người đó có `paidDays = 0` và `absentDays = 0` — lương về 0 một cách âm thầm mà bảng lương không hiện lý do. Không ai biết là do nghỉ hay do lỗi hệ thống.

#### 🔴 Hai chỗ tính giờ công cho ra hai kết quả khác nhau

Cột "Tổng Giờ" trong file Excel ở `ReportService.java:287` lấy hiệu số thô giữa giờ ra và giờ vào. Trong khi `totalHours` lưu trong CSDL do `AttendanceService.java:164` tính, có chặn theo khung ca và trừ một giờ nghỉ trưa.

*Hậu quả:* Báo cáo Excel và dữ liệu gốc mâu thuẫn nhau. Người đến sớm 30 phút sẽ thấy Excel cộng thêm 30 phút đó, còn hệ thống thì không.

#### 🟠 Tiền lương tính bằng số nguyên và số thực

`ReportService.java:106` dùng `baseSalary / standardDays` — phép chia số nguyên cắt cụt phần lẻ. Dòng 109 rồi nhân với `paidDays` kiểu `double`.

*Hậu quả:* Sai số tích lũy trên mỗi nhân viên mỗi tháng. Nguyên tắc bất di bất dịch của mọi hệ thống tài chính là dùng `BigDecimal` với quy tắc làm tròn khai báo tường minh. Đây là câu hỏi hội đồng rất hay hỏi.

#### 🟠 Trạng thái là chuỗi tự do, trộn hai ngôn ngữ

`Attendance.java` khai báo `private String status`, không enum, không ràng buộc CSDL. Giá trị thực tế trộn lẫn `ON_TIME`, `LATE_AND_EARLY_LEAVE` với `VẮNG MẶT`, `QUÊN CHECK-OUT`, `CÓ PHÉP`, `TỪ CHỐI`.

*Hậu quả:* Đây là gốc rễ của ba lỗi phía trên. Mọi nơi so sánh trạng thái đều phải viết chuỗi `contains` hoặc `equalsIgnoreCase` dài dằng dặc, và sai thứ tự là sinh lỗi ngay. **Chuyển sang `enum` là việc sửa nền tảng đáng làm sớm nhất.**

#### 🟠 Điểm danh trùng do tranh chấp đồng thời

`AttendanceService.java:43` kiểm tra đã tồn tại rồi mới ghi, nhưng phương thức không có `@Transactional` và bảng `attendances` không có ràng buộc duy nhất trên cặp `(user_id, date)` — ràng buộc kiểu này chỉ được khai báo cho `UserShiftSchedule`.

*Hậu quả:* Bấm nút hai lần nhanh, hoặc mạng chập chờn khiến trình duyệt gửi lại, là sinh hai bản ghi cho cùng một ngày. Ngày công bị đếm gấp đôi.

### B · Bảo mật và chống gian lận

#### 🔴 Không có phát hiện thực thể sống

`app.py:135` nhận ảnh base64, trích đặc trưng, so khoảng cách, trả kết quả khớp. Không có bước nào phân biệt người thật với ảnh in hoặc màn hình điện thoại đang hiển thị khuôn mặt.

*Hậu quả:* Giơ ảnh đồng nghiệp trước camera là điểm danh thành công. README tuyên bố "chống gian lận" nhưng cơ chế duy nhất là lưu ảnh cho quản trị viên tự soi bằng mắt sau đó. **Đây vừa là lỗ hổng lớn nhất, vừa là cơ hội làm đồ án tốt nhất.**

#### 🔴 GPS tin client vô điều kiện

`LocationService.java:31` đọc thẳng `lat` và `lng` từ payload do trình duyệt gửi lên, tính khoảng cách Haversine rồi kết luận.

*Hậu quả:* Mở DevTools ghi đè `navigator.geolocation.getCurrentPosition`, hoặc gọi thẳng API bằng curl với tọa độ bịa, là điểm danh được từ nhà. Hàng rào địa lý hiện tại chỉ ngăn được người dùng vô tình, không ngăn được người cố ý.

#### 🟠 Lộ thông báo lỗi nội bộ ra client

`CheckInController.java:83` và `:114` bắt `Exception` rồi trả về `"Lỗi Server: " + e.getMessage()`. Toàn dự án không có `@ControllerAdvice` nào.

*Hậu quả:* Một lỗi JDBC sẽ đẩy nguyên thông điệp chứa tên bảng, tên cột, đôi khi cả câu SQL ra cho người dùng cuối. Cần một trình xử lý ngoại lệ tập trung và một cây ngoại lệ nghiệp vụ riêng.

#### 🟠 Khóa Cloudinary nằm thẳng trong repo

`docker-compose.yml:81` đặt giá trị mặc định cho `CLOUDINARY_URL` là một chuỗi kết nối đầy đủ, kèm cả API secret.

*Hậu quả:* Bí mật đã bị commit thì coi như đã lộ. Cần thu hồi khóa đó bên Cloudinary, chuyển sang `.env`, và bỏ giá trị mặc định đi. Hội đồng nhìn thấy chỗ này là trừ điểm chắc chắn.

#### 🟠 CORS mở toang khi thiếu biến môi trường

`SecurityConfig.java:47` rơi về `List.of("*")` nếu danh sách origin rỗng, trong khi `setAllowCredentials(true)` ở dòng 51. Ngoài ra `CheckInController.java:27` còn khai thêm `@CrossOrigin` chồng lên cấu hình trung tâm.

*Hậu quả:* Cấu hình sai một biến môi trường là mở đường cho mọi origin gửi request kèm cookie. Nên bỏ hẳn `@CrossOrigin` rải rác và làm cho ứng dụng từ chối khởi động nếu thiếu origin hợp lệ.

#### ⚪ Khuôn mặt chỉ là yếu tố thứ hai, không phải bằng chứng danh tính

`FaceAiClient.java:114` truyền `knownEncoding` của người *đã đăng nhập* xuống dịch vụ AI. Nghĩa là hệ thống chỉ hỏi "mặt này có khớp tài khoản đang mở phiên không" (đối sánh 1:1), chứ không tự nhận ra người đó là ai (nhận dạng 1:N).

*Hậu quả:* Không phải lỗi, mà là giới hạn thiết kế. Nó chặn mất kịch bản kiosk "bước tới camera là xong", và khiến toàn bộ đảm bảo an toàn phụ thuộc vào việc token JWT không bị chia sẻ.

### C · Chất lượng mã và vận hành

#### 🔴 Không có một dòng test nào

Thư mục `src/test` không tồn tại. 5.011 dòng Java, trong đó có logic tính lương và tính giờ ca đêm, hoàn toàn không được kiểm thử.

*Hậu quả:* Đây là câu hỏi gần như chắc chắn sẽ bị hỏi khi bảo vệ. Cũng chính vì không có test mà bốn lỗi tính toán phía trên tồn tại mà không ai phát hiện.

#### 🟠 Cron chốt công: truy vấn lặp và giao dịch dài

`AttendanceScheduler.java:95` gọi `findActiveCheckInForCheckOut` bên trong vòng lặp qua toàn bộ nhân viên — dù chú thích ở dòng 49 nói là đã "lấy dữ liệu một lần lên RAM". Tệ hơn, việc gửi email SMTP ở dòng 83 và 110 nằm đồng bộ ngay trong phương thức có `@Transactional`.

*Hậu quả:* Với 500 nhân viên là 500 truy vấn thừa, và giao dịch cơ sở dữ liệu bị giữ mở suốt thời gian chờ máy chủ mail phản hồi. Một máy chủ SMTP chậm là đủ làm nghẽn kết nối CSDL.

#### ⚪ Không kiểm tra dữ liệu đầu vào

Toàn dự án không dùng `@Valid` hay bean validation. Các endpoint điểm danh nhận `Map<String, String>` thay vì một DTO có kiểu rõ ràng.

#### ⚪ Tham số cứng nằm rải rác trong mã

Ân hạn đi muộn 5 phút ở `AttendanceService.java:71`. Trừ một giờ nghỉ trưa khi làm quá 240 phút ở **dòng 200**. Tọa độ công ty và bán kính 100m ở `LocationService.java:10`. Lương mặc định 10 triệu và phạt 50.000đ ở `ReportService.java:105`.

*Hậu quả:* Muốn đổi quy định công ty phải sửa mã và biên dịch lại. Cũng chặn luôn khả năng hỗ trợ nhiều chi nhánh với tọa độ khác nhau.

#### ⚪ Frontend: 14 trang HTML rời, không có phần dùng chung

5.897 dòng trải trên 14 file độc lập, riêng `admin_dashboard.html` đã 961 dòng gồm cả HTML, CSS và JavaScript viết thẳng trong trang. Việc kiểm tra token, hàm gọi API, xử lý lỗi bị chép lại ở cả 14 trang.

#### ⚪ Vài thói quen mã nguồn nên chỉnh

Tiêm phụ thuộc qua trường với `@Autowired` thay vì qua hàm khởi tạo, khiến việc viết test khó hơn. Tên lớp đầy đủ viết thẳng giữa mã như `com.attendance.service.LocationService`. Dùng `System.out.println` thay cho logger trong scheduler. Trộn ba API thời gian `java.util.Calendar`, `java.sql.Date` và `java.time.LocalDate` trong cùng một file.

---

## 04 · Năm hướng phát triển, xếp theo mức phù hợp

Mỗi hướng chấm trên năm tiêu chí mà hội đồng thực sự quan tâm.

### 01 · Phát hiện giả mạo khuôn mặt — ✅ RẤT PHÙ HỢP

> *Làm sao phân biệt người thật đứng trước camera với một tấm ảnh hoặc một màn hình đang phát video?*

Đây là hướng mạnh nhất, vì nó vá đúng lỗ hổng lớn nhất của base và tự thân là một bài toán thị giác máy tính có thể đo đạc được. Hệ thống hiện tại tuyên bố chống gian lận mà chưa chống được kiểu tấn công rẻ tiền nhất — khoảng cách giữa lời tuyên bố và thực tế chính là chỗ để đặt đóng góp.

**Nội dung thực hiện**

- **Hướng thụ động:** huấn luyện mô hình nhẹ phân loại thật/giả dựa trên kết cấu bề mặt và vân moiré của màn hình. MiniFASNet hoặc các biến thể Silent-Face chạy được trên CPU, phù hợp với hạ tầng hiện có.
- **Hướng chủ động:** yêu cầu ngẫu nhiên — chớp mắt, quay trái, quay phải — và kiểm tra chuỗi khung hình có đáp ứng đúng thử thách không.
- **Tự thu tập dữ liệu tấn công:** ảnh in trên giấy A4, ảnh phát lại trên màn hình điện thoại và laptop, video quay lại. Đây là phần thí nghiệm của luận văn.
- **Báo cáo chỉ số chuẩn:** APCER, BPCER, ACER theo ISO/IEC 30107-3, kèm đường cong ROC và so sánh hai hướng thụ động với chủ động.

**Cần cải thiện gì để làm được**

- Frontend hiện chỉ chụp một khung hình tĩnh. Phải sửa để gửi được chuỗi khung hình hoặc đoạn video ngắn — kéo theo việc nới giới hạn `AI_SERVICE_MAX_IMAGE_BYTES` đang đặt 4MB.
- `app.py` cần thêm endpoint riêng cho kiểm tra thực thể sống, và phải chạy trước bước đối sánh chứ không phải sau.
- Sửa `@app.errorhandler(Exception)` ở `app.py:57` — nó đang nuốt cả lỗi 4xx của Flask và biến mọi thứ thành 500.
- Cần một bảng lưu kết quả kiểm tra thực thể sống kèm điểm tin cậy, để phân tích thống kê sau này.

**Đánh giá**

| Tiêu chí | |
|---|---|
| Bài toán khoa học rõ ràng | ●●●●● |
| Có phương pháp, thuật toán | ●●●●● |
| Đánh giá được bằng số liệu | ●●●●● |
| Khối lượng đủ cho một người | ●●●●○ |
| Tính mới so với base | ●●●●● |

---

### 02 · Phát hiện gian lận từ hành vi điểm danh — ✅ RẤT PHÙ HỢP

> *Dữ liệu điểm danh tự nó có tố cáo được hành vi bất thường không, kể cả khi từng lần điểm danh đều hợp lệ?*

Bổ sung hoàn hảo cho hướng 01, và quan trọng là nó nghiêng về Java cùng phân tích dữ liệu, nên hai người gần như không đụng vào cùng file. Ý tưởng cốt lõi: một lần điểm danh có thể qua được mọi kiểm tra, nhưng đặt cạnh lịch sử thì lộ ra bất thường.

**Nội dung thực hiện**

- **Di chuyển bất khả thi:** 08:00 điểm danh ở Hà Nội, 08:30 điểm danh ở TP.HCM. Suy ra vận tốc ngầm định và cảnh báo khi vượt ngưỡng vật lý.
- **Nhận biết GPS giả:** tọa độ chính xác đến từng chữ số thập phân một cách bất thường, độ chính xác báo về không đổi qua nhiều lần, cờ mock provider, đối chiếu chéo với dải IP và BSSID WiFi.
- **Điểm danh hộ:** nhiều tài khoản khác nhau điểm danh từ cùng thiết bị, cùng tọa độ, cách nhau vài chục giây.
- **Học máy không giám sát:** Isolation Forest trên véc-tơ đặc trưng hành vi — giờ vào trung bình, độ lệch chuẩn, tần suất gửi đơn giải trình, khoảng cách tới điểm danh trước đó.
- **Bảng điều khiển cảnh báo** cho quản lý, có xếp hạng mức độ nghi ngờ và giải thích lý do gắn cờ.

**Cần cải thiện gì để làm được**

- Bảng `attendances` hiện **không lưu tọa độ GPS** — chỉ dùng để kiểm tra rồi vứt đi. Đây là việc phải sửa đầu tiên, không có dữ liệu thì không phân tích được gì.
- Cần bổ sung thêm: dấu vân thiết bị, địa chỉ IP, độ chính xác GPS do trình duyệt báo, và cờ mock location.
- Phải có dữ liệu đủ lớn để huấn luyện. Nên viết trình sinh dữ liệu mô phỏng có chèn sẵn các ca gian lận đã biết nhãn, để đo được độ chính xác phát hiện.
- Chuyển `status` sang enum trước, nếu không mọi truy vấn phân tích sẽ phải lọc chuỗi tiếng Việt.

**Đánh giá**

| Tiêu chí | |
|---|---|
| Bài toán khoa học rõ ràng | ●●●●○ |
| Có phương pháp, thuật toán | ●●●●○ |
| Đánh giá được bằng số liệu | ●●●●○ |
| Khối lượng đủ cho một người | ●●●●● |
| Tính mới so với base | ●●●●● |

---

### 03 · Nâng cấp lõi nhận dạng lên 1:N — ⚠️ PHÙ HỢP CÓ ĐIỀU KIỆN

> *Đổi sang mô hình nhúng hiện đại và tìm kiếm véc-tơ thì độ chính xác cùng độ trễ thay đổi thế nào khi số nhân viên tăng?*

Thư viện `face_recognition` dựa trên mô hình dlib từ 2017, véc-tơ 128 chiều, và tập huấn luyện thiên lệch về khuôn mặt phương Tây nên sai số cao hơn trên người Việt. Chuyển sang ArcFace hoặc InsightFace với véc-tơ 512 chiều, cộng thêm chỉ mục véc-tơ FAISS hay pgvector, mở ra chế độ nhận dạng 1:N.

**Điều kiện kèm theo:** chỉ đổi mô hình thôi thì **chưa đủ làm đồ án**. Đó là thay một thư viện bằng thư viện khác. Nó chỉ thành đóng góp khi có phần đo đạc nghiêm túc đi kèm, và tốt nhất là ghép làm hướng phụ cho 01 chứ không đứng riêng.

**Phần biến nó thành đóng góp thực sự**

- So sánh dlib với ArcFace **trên cùng một tập kiểm thử tự thu gồm khuôn mặt người Việt** — đây mới là phần có giá trị, vì các con số công bố sẵn đều đo trên tập LFW phương Tây.
- Đo độ trễ tra cứu theo quy mô N bằng 50, 500, 5.000 nhân viên: quét tuyến tính so với chỉ mục FAISS. Vẽ đồ thị.
- Phân tích ngưỡng quyết định. Hiện `FACE_TOLERANCE` ở `app.py:25` là hằng số 0.45 áp cho tất cả mọi người, không có cơ sở nào. Dựng đường cong FAR/FRR, tìm điểm cân bằng EER, và thử ngưỡng thích ứng theo từng người.
- Đo suy giảm độ chính xác trong điều kiện thực tế: đeo khẩu trang, thiếu sáng, nghiêng mặt.

**Cần cải thiện gì để làm được**

- Cột lưu véc-tơ hiện là chuỗi JSON được đọc lại bằng `objectMapper.readValue` ở `CheckInController.java:61` — không tra cứu theo véc-tơ được. Cần đổi kiểu lưu trữ.
- Nếu làm 1:N thì luồng đăng nhập phải thiết kế lại: điểm danh không còn xuất phát từ phiên có sẵn, nên cần cơ chế xác thực thiết bị kiosk thay cho JWT của người dùng.
- Phải chuẩn bị tập kiểm thử có nhãn. Đây là phần tốn công nhất và nên bắt đầu sớm.

**Đánh giá**

| Tiêu chí | |
|---|---|
| Bài toán khoa học rõ ràng | ●●●○○ |
| Có phương pháp, thuật toán | ●●●○○ |
| Đánh giá được bằng số liệu | ●●●●● |
| Khối lượng đủ cho một người | ●●●○○ |
| Tính mới so với base | ●●○○○ |

---

### 04 · Máy tính lương theo quy định thật — ⚠️ PHÙ HỢP CÓ ĐIỀU KIỆN

> *Làm sao biểu diễn quy tắc tính lương phức tạp mà không phải sửa mã mỗi khi công ty đổi chính sách?*

Phần tính lương hiện tại đang ở mức sơ khai và có bốn lỗi đã nêu ở mục 03. Nâng nó lên thành một máy quy tắc thật sự — hệ số tăng ca theo luật lao động, bảo hiểm xã hội, thuế thu nhập cá nhân lũy tiến, phụ cấp, ngày lễ — là khối lượng công việc đáng kể và rất thực tế.

**Điều kiện kèm theo:** hướng này **nặng nghiệp vụ, nhẹ kỹ thuật**. Nếu chỉ là viết thêm công thức thì đó là lập trình ứng dụng, không phải nghiên cứu. Nó chỉ đủ tầm đồ án khi trọng tâm chuyển sang *cách biểu diễn quy tắc*: xây ngôn ngữ mô tả quy tắc lương có thể cấu hình, hoặc tích hợp một rule engine như Drools, kèm bộ kiểm thử chứng minh tính đúng đắn đối chiếu với quy định pháp luật.

**Cần cải thiện gì để làm được**

- Sửa toàn bộ bốn lỗi tính toán ở mục 03A trước — không thể xây tiếp trên nền sai.
- Chuyển mọi phép tính tiền sang `BigDecimal` với quy tắc làm tròn khai báo tường minh.
- Tách `totalHours` thành giờ trong ca và giờ tăng ca lưu riêng, vì hai loại có hệ số nhân khác nhau.
- Bảng lương phải lưu lại kết quả đã chốt kèm phiên bản quy tắc áp dụng, chứ không tính lại mỗi lần mở trang — nếu không thì đổi quy tắc là lương tháng cũ đổi theo.
- Đây là hướng bắt buộc phải có bộ test đầy đủ, vì nó đụng tới tiền.

**Đánh giá**

| Tiêu chí | |
|---|---|
| Bài toán khoa học rõ ràng | ●●○○○ |
| Có phương pháp, thuật toán | ●●○○○ |
| Đánh giá được bằng số liệu | ●●○○○ |
| Khối lượng đủ cho một người | ●●●●○ |
| Tính mới so với base | ●●●○○ |

---

### 05 · Viết lại frontend thành ứng dụng một trang — ❌ KHÔNG NÊN LÀM TRỌNG TÂM

> *Gom 14 trang HTML rời thành một ứng dụng React hoặc Vue có kiến trúc rõ ràng.*

Nói thẳng: đây là việc kỹ thuật, không phải đóng góp khoa học. Chuyển 5.897 dòng HTML thuần sang React sẽ ngốn của hai người ít nhất sáu tuần, và kết quả là hệ thống làm đúng những việc nó đã làm được, chỉ khác cách tổ chức mã. Hội đồng sẽ hỏi "điểm mới ở đâu" và câu trả lời sẽ rất yếu.

Tệ hơn, nó cạnh tranh trực tiếp thời gian với các hướng có đóng góp thật. Sáu tuần đó đủ để hoàn thành gần trọn hướng 01.

> **Nếu vẫn muốn cải thiện frontend** thì làm bản rút gọn: tách phần dùng chung — hàm gọi API, kiểm tra token, xử lý lỗi, thành phần giao diện lặp lại — ra một file JavaScript chung mà 14 trang cùng nạp. Mất khoảng ba ngày, giải quyết được vấn đề trùng lặp nghiêm trọng nhất, và không tiêu tốn quỹ thời gian dành cho phần được chấm điểm.

**Đánh giá**

| Tiêu chí | |
|---|---|
| Bài toán khoa học rõ ràng | ●○○○○ |
| Có phương pháp, thuật toán | ●○○○○ |
| Đánh giá được bằng số liệu | ●○○○○ |
| Khối lượng đủ cho một người | ●●●●● |
| Tính mới so với base | ●○○○○ |

---

## 05 · Việc nền bắt buộc, chọn hướng nào cũng phải làm

Không viết được thành chương luận văn, nhưng thiếu là bị hỏi khó khi bảo vệ. Ước tính cho cả nhóm, nên làm gọn trong hai đến ba tuần đầu.

| Việc | Vì sao bắt buộc | Công |
|---|---|---|
| Sửa 4 lỗi tính lương ở mục 03A | Đang cho ra số tiền sai. Demo trước hội đồng mà bị bắt lỗi số liệu là mất điểm nặng nhất | 3 ngày |
| Chuyển `status` sang enum | Gốc rễ của ba lỗi trên, và chặn mọi truy vấn phân tích về sau | 2 ngày |
| Lưu GPS, IP, thiết bị vào bản ghi điểm danh | Điều kiện tiên quyết của hướng 02. Không có dữ liệu thì không có gì để phân tích | 2 ngày |
| Thu hồi khóa Cloudinary, đưa vào `.env` | Bí mật đã commit coi như đã lộ. Hội đồng nhìn thấy là trừ điểm | 2 giờ |
| Ràng buộc duy nhất `(user_id, date)` và thêm `@Transactional` | Chặn bản ghi trùng do bấm hai lần | 0,5 ngày |
| Trình xử lý ngoại lệ tập trung | Ngừng đẩy thông điệp lỗi nội bộ ra cho người dùng | 1 ngày |
| Đưa tham số cứng ra cấu hình | Ân hạn muộn, giờ nghỉ trưa, tọa độ, mức phạt. Mở đường cho đa chi nhánh | 2 ngày |
| Test cho phần tính giờ và tính lương | Chỉ cần phủ phần tính toán, không cần phủ hết. Đây là câu hỏi gần như chắc chắn bị hỏi | 4 ngày |
| Sửa truy vấn lặp và giao dịch dài trong cron | Đưa việc gửi email ra ngoài giao dịch, gộp truy vấn | 1 ngày |
| Tài liệu API bằng Swagger | Sinh tự động, dùng làm phụ lục luận văn rất nhanh | 1 ngày |

---

## 06 · Khuyến nghị và phân công

Chọn **hướng 01 và hướng 02** làm hai trụ, gộp lại thành một đề tài thống nhất: *nâng cao khả năng chống gian lận cho hệ thống điểm danh sinh trắc học*. Hướng 03 làm phần phụ cho người thứ nhất nếu còn thời gian.

Lý do chọn cặp này: chúng vá đúng khoảng cách giữa những gì hệ thống tuyên bố và những gì nó làm được, mỗi hướng có bộ số liệu riêng để viết thành một chương, và quan trọng về mặt tổ chức — chúng nằm ở hai dịch vụ khác nhau nên hai người hầu như không giẫm chân nhau khi làm.

| Nội dung | Thành viên 1 · Python, thị giác máy tính | Thành viên 2 · Java, dữ liệu |
|---|---|---|
| Trọng tâm | Phát hiện giả mạo khuôn mặt, cả hướng thụ động và chủ động | Phát hiện gian lận từ hành vi, kiểm chứng tính toàn vẹn GPS |
| Phần phụ | Nâng ArcFace, chỉ mục FAISS, phân tích ngưỡng FAR/FRR | Bảng điều khiển cảnh báo, hỗ trợ đa chi nhánh, máy quy tắc lương |
| Mã nguồn chính | `ai-face-service/` | `core-backend/` |
| Chương luận văn | Phát hiện tấn công trình diễn trong xác thực khuôn mặt | Phát hiện bất thường trong dữ liệu chấm công |
| Số liệu để báo cáo | APCER, BPCER, ACER, đường cong ROC, so sánh hai phương pháp | Độ chính xác, độ bao phủ, tỉ lệ báo động giả trên tập mô phỏng có nhãn |

### Lộ trình ba tháng

**Tuần 1–3 · Dọn nền và chuẩn bị dữ liệu**
Cả hai cùng làm bảng việc nền ở mục 05. Song song, bắt đầu thu tập ảnh tấn công và viết trình sinh dữ liệu điểm danh mô phỏng — hai việc này tốn thời gian thực tế nên phải khởi động sớm nhất có thể.

**Tuần 4–7 · Xây dựng phần lõi**
Người 1 dựng và huấn luyện mô hình phát hiện giả mạo, tích hợp vào luồng điểm danh. Người 2 xây bộ quy tắc phát hiện gian lận và mô hình học máy không giám sát trên dữ liệu hành vi.

**Tuần 8–10 · Thí nghiệm và đo đạc**
Giai đoạn quan trọng nhất về mặt điểm số. Chạy toàn bộ thí nghiệm, lập bảng số liệu, vẽ đồ thị. Đây là phần mà đa số nhóm làm vội vào phút chót và mất điểm oan.

**Tuần 11–12 · Hoàn thiện và viết báo cáo**
Ghép hai phần thành một hệ thống chạy thông, viết luận văn, chuẩn bị kịch bản demo. Nên dựng sẵn một kịch bản tấn công trực tiếp trước hội đồng để chứng minh hệ thống chặn được — đây là điểm nhấn hiệu quả nhất khi bảo vệ.

> **Một lưu ý về thứ tự.** Việc thu thập dữ liệu — cả ảnh tấn công lẫn tập kiểm thử khuôn mặt — phải bắt đầu từ tuần đầu tiên, không phải khi đã code xong mô hình. Đây là sai lầm phổ biến nhất: mô hình xong từ tuần 7 nhưng không có dữ liệu để đánh giá, và chương thí nghiệm bị viết dựa trên vài chục mẫu thu vội.

---

*Rà soát dựa trên mã nguồn tại `D:\DATN\DATT_HeThongDiemDanh` · core-backend 52 file Java, ai-face-service 1 file Python. Mọi phát hiện đều dẫn chiếu tới file và số dòng cụ thể để đối chiếu lại.*
