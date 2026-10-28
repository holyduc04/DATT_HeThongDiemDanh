# Quy trình đơn từ → bảng công → bảng lương → chi trả

> Trạng thái: đặc tả nghiệp vụ mục tiêu và đối chiếu triển khai đến V59 ngày 2026-10-27. Các bước đã có trong mã nguồn/OpenAPI vẫn cần nghiệm thu runtime theo vai trò, dữ liệu MySQL và chứng từ thực tế trước khi được coi là hoàn tất.

Tài liệu bao phủ các yêu cầu đang có lối vào và các chế độ nghỉ cần bổ sung: **nghỉ phép hưởng lương, nghỉ không lương, nghỉ chế độ, làm thêm giờ, đổi ca, giải trình giờ công, điểm danh từ xa và tạm ứng lương**. Quy trình HR → giám đốc → kế toán → ngân hàng được đặc tả chi tiết tại mục 5.

## 1. Kiến trúc và nguồn dữ liệu

```mermaid
flowchart LR
    A[Nhân viên gửi yêu cầu] --> B[Người có quyền xử lý theo phạm vi]
    B -->|Duyệt| C[Lịch / chấm công / chứng từ tạm ứng]
    B -->|Từ chối| R[Lưu lý do và thông báo]
    C --> D[Phòng ban xác nhận bảng công]
    D --> E[HR khóa bảng công và tạo snapshot]
    E --> F[Tính bản lương]
    F --> G[HR xác nhận bảng lương]
    G --> H[Giám đốc phê duyệt]
    H --> I[Kế toán lập và gửi lệnh đã ký]
    I --> J[Ngân hàng trả kết quả từng khoản]
    J --> K[Kế toán đối soát, ghi nhận đã chi]
```

| Thành phần | Việc chịu trách nhiệm |
| --- | --- |
| Giao diện tự phục vụ | Gửi, theo dõi đơn của chính mình; đồng nghiệp xác nhận đề xuất đổi ca nhắm tới mình |
| Bộ xử lý đơn | Kiểm quyền và phạm vi, chống tự duyệt, kiểm trạng thái, ghi quyết định và audit |
| Lịch và chấm công | Chỉ nhận tác động sau khi đơn hợp lệ được duyệt; tính lại dữ liệu công khi có sửa đổi |
| Bảng công kỳ | Chụp dữ liệu theo ngày và phiên bản sau xác nhận phòng ban/khóa công ty |
| Bảng lương | Tính theo bản công đã khóa, chính sách có hiệu lực và khoản tạm ứng đã thực chi |
| Lệnh chi và ngân hàng | Chi đúng bản lương được duyệt; giữ chứng từ cho từng lần gửi, từng khoản và kết quả đối soát |

**Quy tắc chung cho mọi yêu cầu:** lưu người nộp, người xử lý, thời điểm, loại yêu cầu, đối tượng/ngày/ca, trạng thái và lý do từ chối; người nộp không tự duyệt; quyết định chỉ xử lý từ trạng thái chờ; xử lý lặp không tạo tác động kép. Quyền thao tác và phạm vi dữ liệu phải kiểm ở backend. Trạng thái hiển thị trên UI phải dùng nhãn tiếng Việt thống nhất.

Các điều kiện số ngày phép, hạn mức tạm ứng, hạn nộp đơn hay đơn giá OT phải lấy từ chính sách có hiệu lực; tài liệu này không tự đặt con số hoặc suy diễn quy định pháp luật.

## 2. Danh mục và tác động cuối cùng

| Loại đơn hoặc lý do/chế độ trong đơn nghỉ | Người xử lý mục tiêu | Tác động sau duyệt | Tác động bảng lương |
| --- | --- | --- | --- |
| Nghỉ phép hưởng lương | Quản lý/HR có quyền trong scope | Trừ quỹ phép; ghi nghỉ có hưởng lương vào công | Tính giờ/ngày nghỉ được hưởng theo chính sách |
| Nghỉ không lương | Quản lý/HR có quyền trong scope | Ghi ngày không hưởng lương | Giảm phần lương tương ứng; xét hồ sơ bảo hiểm tháng |
| Nghỉ ốm/chăm con ốm, thai sản, dưỡng sức | HR xác minh điều kiện và chứng từ | Ghi mã nghỉ riêng; làm hồ sơ BHXH khi đủ điều kiện; không trừ phép năm | Tách lương doanh nghiệp, trợ cấp BHXH và hỗ trợ theo chính sách |
| Nghỉ việc riêng hưởng lương theo luật | HR xác minh sự kiện | Ghi ngày nghỉ có lương; không trừ phép năm | Doanh nghiệp trả lương theo luật, không lập hồ sơ trợ cấp BHXH |
| Làm thêm giờ (OT) | Người có quyền duyệt OT trong scope | Đối chiếu đơn và giờ làm thực tế | Chỉ tính giờ hợp lệ theo đơn giá OT có hiệu lực |
| Đổi ca | Đồng nghiệp được mời, rồi quản lý có quyền | Cập nhật lịch của các bên, kiểm định biên | Tác động gián tiếp qua công theo lịch mới |
| Giải trình giờ công | Quản lý/HR có quyền | Sửa bản chấm công và tính lại giờ | Tác động qua bản công mới được khóa |
| Điểm danh từ xa | Người có quyền duyệt chấm công từ xa | Chấp nhận/từ chối bản ghi điểm danh; hoàn tất ca | Tác động qua số giờ công hợp lệ, không tự tạo phụ cấp |
| Tạm ứng lương | Người có quyền duyệt, kế toán chi | Ghi riêng quyết định và chứng từ tiền đã chuyển | Chỉ khoản đã chi thành công mới được khấu trừ một lần |

## 3. Flow theo đơn và chế độ tính công/lương

Nhân viên gửi **một loại đơn xin nghỉ** với lý do tự viết. Các tên phép năm, không lương, ốm đau, chăm con ốm, thai sản, dưỡng sức và việc riêng hưởng lương chỉ là cách HR xác định nguồn chi, quyền lợi hoặc hồ sơ BHXH theo căn cứ; không phải enum lý do do nhân viên chọn. OT là đơn đăng ký làm thêm giờ với khoảng giờ và ca riêng. Nghỉ không phép là vắng mặt không có đơn được duyệt, được xác định ở bảng công. Các mục 3.1–3.3 mô tả nhánh xử lý của đơn xin nghỉ.

### 3.1. Nghỉ phép hưởng lương

**Nguồn quyền lợi.** Nghỉ phép năm là nghỉ hằng năm có hưởng lương, được tính theo năm và số ngày làm việc, nhưng không mặc định mọi nhân viên có 12 ngày: mức cơ bản là 12/14/16 ngày tùy điều kiện, đối tượng; cứ đủ 5 năm làm việc cho cùng người sử dụng lao động thêm 1 ngày; làm chưa đủ 12 tháng thì tính theo tỷ lệ thời gian làm việc. Công ty có thể có chế độ có lợi hơn và thỏa thuận nghỉ gộp theo luật. Nghỉ việc riêng có hưởng lương theo Điều 115 là **quyền lợi khác**, không trừ vào quỹ phép năm. Căn cứ: [Bộ luật Lao động 2019, Điều 113–115](https://vanban.chinhphu.vn/?docid=198540&pageid=27160), [văn bản hợp nhất 2026](https://datafiles.chinhphu.vn/cpp/files/vbpq/2026/02/18-vbhn-vpqh.pdf), [Nghị định 145/2020/NĐ-CP, Điều 66](https://congbao.chinhphu.vn/van-ban/nghi-dinh-so-145-2020-nd-cp-32732/33806.htm).

**Số dư được phép dùng** phải được tính từ hạn mức của kỳ phép áp dụng + phép chuyển sang có căn cứ + điều chỉnh được duyệt − ngày đã dùng − phần đang được giữ chỗ bởi đơn chờ duyệt. Giữ sổ theo kỳ phép, nguồn cấp và ngày hiệu lực; đơn đi qua hai kỳ phải phân bổ từng ngày vào đúng kỳ. Ngày nghỉ hằng tuần, ngày lễ và ngày không phải làm việc theo lịch của nhân viên không được tự trừ như ngày phép. Việc cho ứng phép của kỳ tương lai chỉ có thể mở nếu công ty ban hành quy định rõ; mặc định không cho số dư âm.

1. Nhân viên chọn ngày và lý do. UI hiển thị **số ngày làm việc đề nghị nghỉ, số ngày phép hưởng lương còn dùng được và số ngày vượt** trước khi gửi.
2. Nếu đủ quỹ, gửi đơn nghỉ phép hưởng lương. Người có quyền trong scope duyệt/từ chối; khi duyệt trừ đúng số ngày phép, ghi nghỉ có hưởng lương vào công và lưu nguồn quỹ. Khi từ chối, giải phóng ngày đã giữ chỗ.
3. **Nếu xin vượt quỹ:** không tự đổi loại đơn, không cho phép số dư âm và không mặc nhiên trả lương cho phần vượt. UI đề nghị nhân viên chọn rõ: giảm số ngày xin nghỉ, hoặc xác nhận phương án **phần còn quỹ là nghỉ phép có lương; phần vượt là nghỉ không lương**. Nghỉ không lương ngoài các trường hợp luật định cần sự thỏa thuận của người lao động và người sử dụng lao động; người duyệt có thể chấp nhận hoặc từ chối phương án. Nếu nhân viên không đồng ý phần không lương, không gửi đơn hỗn hợp.
4. Ví dụ: còn **3 ngày**, xin nghỉ **5 ngày làm việc** → trình rõ **3 ngày phép có lương + 2 ngày nghỉ không lương**. Hai phần phải liên kết cùng một yêu cầu và được quyết định nhất quán; không được duyệt 3 ngày rồi âm thầm ghi thêm 2 ngày không lương. Nếu quỹ bằng 0, toàn bộ yêu cầu phải đi qua flow nghỉ không lương với sự đồng ý tương ứng.
5. Trước lúc duyệt, hệ thống kiểm lại quỹ trong giao dịch để xử lý nhiều đơn đồng thời; không duyệt hai đơn cùng tiêu một ngày phép. Nếu quỹ đã thay đổi so với lúc gửi, trả đơn để nhân viên xác nhận lại cách chia, không tự sửa loại ngày nghỉ.
6. Bảng công ghi riêng giờ/ngày có lương và không lương; bảng lương lấy bản công đã khóa để trả đúng phần có lương và giảm phần không lương. Nghỉ không lương được xét riêng khi tính hồ sơ bảo hiểm tháng.
7. **Hủy sau duyệt:** chủ đơn hoặc HR có quyền theo phạm vi gửi lý do hủy. Hệ thống giữ khóa nhân viên và kỳ công, từ chối khi phòng ban đã xác nhận hoặc kỳ đã khóa; HR phải mở lại kỳ để tạo bản công mới. Với đơn duyệt sau V54, hệ thống dùng dấu vết phê duyệt để đảo các bản chấm công do đơn thay đổi, rồi đổi trạng thái đơn sang hủy để trả lại đúng ngày phép đã giữ. Đơn cũ không có dấu vết, bản chấm công đã bị sửa, hoặc hồ sơ bảo hiểm đã nộp/duyệt phải qua quy trình điều chỉnh thủ công trước khi hủy. Không sửa bản công hoặc bảng lương đã khóa/duyệt; sau khi tiền đã chi phải xử lý kỳ điều chỉnh riêng.

**Hiện trạng mã nguồn:** V42 lưu quỹ phép theo năm và phân bổ từng ngày có lương/không lương trong một đơn, yêu cầu nhân viên xác nhận rõ phần vượt quỹ. V44 yêu cầu HR xác minh mốc thâm niên, nhóm định mức 12/14/16, số tháng đủ điều kiện và số dư legacy. Với kỳ được chuyển đổi từ V42, hệ thống dùng số dư cũ đã xác nhận mà không cộng định mức thêm lần nữa; kỳ mới cấp theo định mức đã tính. `users.leave_balance` chỉ giữ để tương thích dữ liệu cũ. V54 lưu dấu vết tác động chấm công để hủy đơn đã duyệt khi kỳ công còn mở. Đối chiếu phép chuyển kỳ và quy trình điều chỉnh công/lương đã chốt vẫn cần triển khai riêng.

### 3.2. Nghỉ không hưởng lương

1. Nhân viên gửi khoảng ngày và lý do tự viết trong đơn xin nghỉ chung; HR hoặc người có quyền xác định phương án không hưởng lương theo căn cứ và scope.
2. Khi duyệt, hệ thống ghi ngày nghỉ không lương theo ca/ngày; không trừ quỹ phép hưởng lương.
3. Bản công ghi giờ không được trả lương; bảng lương giảm phần lương tương ứng và áp dụng quy tắc bảo hiểm tháng dựa trên toàn bộ dữ liệu công/hồ sơ tham gia. Khi từ chối, không thay đổi công/lương.
4. Đơn duyệt muộn sau khóa công phải mở kỳ và tạo bản công mới trước khi tính lại lương; sau khi chi tiền cần luồng điều chỉnh độc lập.

### 3.3. Nghỉ chế độ và nghỉ việc riêng theo luật

**Phân loại.** Nghỉ ốm đau (gồm chăm con dưới 7 tuổi bị ốm), thai sản và dưỡng sức sau ốm đau/thai sản là các trường hợp xét hưởng BHXH nếu đáp ứng điều kiện. Nghỉ việc riêng hưởng nguyên lương (kết hôn, con kết hôn, thân nhân thuộc diện luật định qua đời) do doanh nghiệp trả lương theo Bộ luật Lao động. Ngày lễ, tết theo lịch pháp luật; tai nạn lao động/bệnh nghề nghiệp cần hồ sơ riêng. **Không loại nào tự động trừ quỹ phép năm.** Căn cứ: [Luật BHXH 41/2024/QH15](https://baohiemxahoi.gov.vn/vanban/Pages/default.aspx?ItemID=4973), [Bộ luật Lao động hợp nhất 2026, Điều 112 và 115](https://vanban.chinhphu.vn/?classid=0&docid=217002&pageid=27160).

1. Nhân viên gửi một đơn xin nghỉ với khoảng ngày, lý do bằng văn bản tự do và chứng từ nếu có; không chọn mã lý do hay loại nghỉ chế độ. Có thể bổ sung chứng từ sau khi phát sinh đột xuất; trạng thái chờ bổ sung tách khỏi từ chối quyền nghỉ.
2. HR kiểm điều kiện, thời gian tham gia BHXH, chứng từ và thời hạn theo quy định có hiệu lực lúc phát sinh; sau đó xác định `pay_policy` và ghi căn cứ riêng. Quản lý bố trí ca và bàn giao, không quyết định tùy nghi quyền nghỉ luật định. Nếu không đủ điều kiện trợ cấp, HR ghi lý do và xác định cách xử lý ngày nghỉ/lương theo căn cứ riêng.
3. Bảng công ghi mã vắng mặt theo từng chế độ. Với nhóm hưởng BHXH, HR lập hồ sơ gửi cơ quan BHXH, theo dõi tiếp nhận, yêu cầu bổ sung và kết quả giải quyết. **Xác nhận nghỉ** và **giải quyết trợ cấp** có trạng thái độc lập. Với nghỉ việc riêng hưởng lương, HR xác minh sự kiện rồi ghi ngày doanh nghiệp trả lương; không gửi hồ sơ trợ cấp BHXH.
4. Bảng lương tách lương doanh nghiệp, trợ cấp BHXH và khoản hỗ trợ thêm theo chính sách công ty nếu có. Chỉ ghi nhận trợ cấp theo kết quả cơ quan BHXH; không coi duyệt đơn là đã chi trợ cấp. Việc đóng bảo hiểm tháng phải xét trên toàn bộ hồ sơ công và quy định có hiệu lực.
5. Hồ sơ bị yêu cầu bổ sung hoặc từ chối phải thông báo lý do và cho xử lý tiếp. Nếu kỳ công/lương đã khóa, điều chỉnh bằng phiên bản mới. Kết quả chi trợ cấp cần đối soát theo người, kỳ, loại chế độ và chứng từ.

```mermaid
sequenceDiagram
    participant NV as Nhân viên
    participant HR
    participant QL as Quản lý
    participant BH as Cơ quan BHXH
    participant BC as Bảng công/lương
    NV->>HR: Gửi ngày nghỉ, lý do tự nhập và chứng từ
    HR->>HR: Kiểm hồ sơ, xác định chế độ tính công/lương và căn cứ
    HR-->>QL: Thông báo bố trí công việc
    HR->>BC: Ghi ngày nghỉ theo mã chế độ
    alt Hưởng BHXH
        HR->>BH: Nộp hồ sơ
        BH-->>HR: Kết quả hoặc yêu cầu bổ sung
        HR->>BC: Ghi trợ cấp riêng với lương
    else Nghỉ việc riêng hưởng lương
        HR->>BC: Ghi lương doanh nghiệp
    end
```

**Hiện trạng:** API nhận `reason` là văn bản tự do; `requestKind` tách đơn xin nghỉ với đăng ký OT. HR có quyền `leave:policy_manage` xác định chế độ tính công/lương theo hồ sơ và căn cứ trước khi duyệt; đơn đang chờ có thể bổ sung chứng từ. Trạng thái hồ sơ BHXH hiện do HR cập nhật thủ công, chưa có kết nối xác minh hoặc chi trả trực tiếp với cơ quan BHXH.

### 3.4. Làm thêm giờ (OT)

1. Nhân viên đề nghị ngày, ca, khoảng giờ và lý do. Người có quyền OT duyệt/từ chối theo scope; bản đã duyệt là **cho phép làm thêm**, chưa phải tiền lương.
2. Sau ca, đối chiếu giờ làm thực tế, đơn OT đã duyệt và loại ngày. Chỉ phần giờ xác thực, không trùng giờ công thường, mới vào bản công.
3. Khi tính lương, lấy chính sách đơn giá OT có hiệu lực cho loại ngày/giờ; thiếu chính sách thì dừng tính và nêu lý do, không tự dùng hệ số mặc định.
4. **Trạng thái triển khai:** Đơn OT có ngày neo lịch ca, giờ bắt đầu/kết thúc thực và `requestKind=OVERTIME`; lý do là văn bản tự nhập. Khoảng OT có thể sang ngày kế tiếp, tối đa 4 giờ theo giới hạn hiện hành. Khi nộp và duyệt, kiểm trùng đơn nghỉ, đơn OT, ca khác đã phân và kỳ công đã xác nhận/khóa; ngày nghỉ/lễ chỉ nhận OT trong ca được phân. Chính sách hệ số có `dayType` và `timeBand=DAY|NIGHT` theo ngày lịch thực; thiếu chính sách của bất kỳ đoạn nào thì dừng, không tự đặt hệ số đêm.
5. **Đối soát và trả lương OT qua ngày:** Giao của `otStartAt/otEndAt` đã duyệt với check-in/out được tách tại 00:00, 06:00 và 22:00. Mỗi đoạn giữ ngày lịch, phút chính xác, ca/ngày neo, chấm công và đơn nguồn, `dayType`, `timeBand` và ID chính sách. Phần giờ sang tháng sau thuộc kỳ công/lương sau. Bảng lương dùng mức lương và chính sách có hiệu lực theo ngày lịch của từng đoạn; thiếu mức DAY/NIGHT thì dừng. V58 không tạo sẵn hệ số NIGHT; chính sách cũ thuộc DAY.

### 3.5. Đổi ca

1. Nhân viên chọn ca hiện tại, ngày, ca mong muốn, lý do; nếu đổi với đồng nghiệp phải chỉ rõ người đó.
2. Đồng nghiệp được mời xác nhận hoặc từ chối. Chỉ sau khi đồng ý mới chuyển cho quản lý xét duyệt; đổi một người không cần bước đồng nghiệp.
3. Quản lý duyệt khi lịch và định biên các phòng ban vẫn hợp lệ. Hệ thống cập nhật lịch trong cùng giao dịch; từ chối không đổi lịch.
4. Chấm công sau đó đối chiếu lịch mới; bảng lương chỉ bị ảnh hưởng thông qua dữ liệu công, không có khoản tiền “đổi ca” mặc định.
5. **Trạng thái triển khai:** đồng nghiệp được mời nay thấy và có thể xác nhận/từ chối đơn; đổi ca với một người vẫn yêu cầu ca hiện tại. Đăng ký ca mới là nghiệp vụ khác và chưa có flow riêng.

### 3.6. Giải trình sai giờ chấm công

1. Nhân viên chọn bản chấm công của chính mình, giờ đề nghị sửa và lý do.
2. Quản lý/HR trong scope duyệt hoặc từ chối, có lý do từ chối và audit. Duyệt chỉ từ trạng thái chờ, cấm tự duyệt.
3. Khi duyệt, tính lại giờ vào/ra, trạng thái và số giờ công; bản công kỳ kế tiếp dùng dữ liệu đã sửa. Khi từ chối, bản chấm công giữ nguyên.
4. Nếu kỳ đã khóa, phải xử lý qua mở kỳ/bản sửa đổi trước khi sửa dữ liệu ảnh hưởng lương. Nếu lương đã chi, chuyển luồng điều chỉnh.
5. **Trạng thái triển khai:** API đã nhận và lưu lý do từ chối, kiểm quyền `correction:approve` theo phạm vi. Chưa kiểm nghiệm thực tế sau migration V41.

### 3.7. Điểm danh từ xa

1. Nhân viên chọn ca và gửi điểm danh từ xa kèm lý do; bản ghi ở trạng thái chờ duyệt.
2. Người có quyền trong scope duyệt hoặc từ chối đúng một lần; chỉ chấp nhận trạng thái chờ và không tự duyệt.
3. Nếu duyệt, hoàn tất giờ ra ca/đối soát thời gian làm thực tế rồi đưa vào bản công. Nếu từ chối, không tính giờ từ yêu cầu đó và cho xử lý lại theo chính sách.
4. Không tự phát sinh tiền lương chỉ vì làm từ xa; tiền lương đi qua giờ công hợp lệ trong bản công đã khóa.
5. **Trạng thái triển khai:** UI và API đã thống nhất mã quyết định; backend kiểm trạng thái đang chờ trước khi xử lý. Chưa kiểm nghiệm luồng thực tế sau migration V41.

### 3.8. Tạm ứng lương

1. Nhân viên gửi số tiền, kỳ dự kiến và lý do. Hệ thống kiểm điều kiện theo chính sách công ty, kỳ lương chưa chốt, khoản còn được ứng và các đơn trước đó.
2. Người có quyền trong scope duyệt/từ chối; không tự duyệt. **Duyệt chỉ tạo nghĩa vụ chi tạm ứng**, chưa xác nhận nhân viên đã nhận tiền.
3. Kế toán lập yêu cầu chi sau khi tài khoản nhận đã được khai báo. Hệ thống chụp tên chủ tài khoản, ngân hàng, BIN và hash số tài khoản vào yêu cầu. Phản hồi có chữ ký ngân hàng phải khớp toàn bộ dữ liệu đó cùng đơn, người nhận, số tiền và mã yêu cầu chi. Sự kiện cũ hoặc `PENDING` sau `FAILED` không đảo trạng thái.
4. Khi tính bảng lương, chỉ khấu trừ tạm ứng có phản hồi `SUCCESS` xác thực. Bước giám đốc duyệt bảng lương chặn nếu còn khoản chi tạm ứng `PROCESSING` hoặc `UNVERIFIED` trong kỳ và kiểm lại số đã chi dưới cùng khóa giao dịch. Sau khi bảng lương đã duyệt, không nhận `SUCCESS` cho kỳ đó hoặc sửa bản lương đã duyệt; trường hợp ngân hàng thực tế vẫn chuyển tiền muộn phải được đối soát và xử lý bằng quy trình điều chỉnh riêng có chứng cứ trước khi khấu trừ.
5. **Trạng thái triển khai:** hạn mức lấy từ chính sách công ty; yêu cầu chi ở `PROCESSING` cho đến khi có kết quả ký số khớp snapshot tài khoản. Chưa tích hợp kênh ngân hàng thực hoặc quy trình điều chỉnh tự động cho giao dịch thành công sau khi kỳ lương đã duyệt. Yêu cầu chi cũ thiếu snapshot được cách ly để đối soát riêng.

## 4. Cổng đóng kỳ và xử lý sau khóa

1. Mọi đơn ảnh hưởng công có ngày thuộc kỳ phải được xử lý hoặc đưa vào danh sách ngoại lệ được giải quyết trước khi phòng ban xác nhận.
2. Quản lý xác nhận công phòng ban; HR chỉ khóa công ty khi tất cả phòng ban đã xác nhận. Hệ thống tạo bản chụp ngày và tổng hợp theo phiên bản.
3. Bản lương chỉ được tính từ kỳ công đã khóa. HR xác nhận bảng lương, giám đốc duyệt, kế toán chi và ngân hàng trả kết quả theo flow chi lương ? m?c 5.
4. Khi phát hiện đơn/sai công sau khóa nhưng chưa chi, phải mở công, tạo phiên bản mới, tính bản lương mới và xin xác nhận/duyệt lại. Khi đã gửi hoặc đã chi, không sửa bản cũ; cần quy trình điều chỉnh với nghĩa vụ chi hoặc thu hồi riêng. Kỳ điều chỉnh chưa được backend hỗ trợ đầy đủ.

## 5. Quy trình xác nhận bảng lương và chi trả

> Ph?m vi: m?t doanh nghi?p, m?t k? l??ng v? m?t b?n s?a ??i b?ng l??ng. ??y l? lu?ng m?c ti?u sau khi ??n t? v? b?ng c?ng ???c x? l?; c?c b??c ch?a ho?n t?t ???c ??i chi?u ? m?c 5.5.

### 5.1. Mục tiêu và ranh giới

Luồng được chốt về mặt nghiệp vụ là **HR xác nhận bảng lương → Giám đốc phê duyệt → Kế toán thực hiện lệnh chi → Ngân hàng chuyển tiền → Kế toán đối soát**. Đơn nghỉ, đổi ca, giải trình, OT và điểm danh từ xa phải được xử lý trước khi khóa bảng công; tài liệu này bắt đầu từ dữ liệu công đã được chốt.

Phê duyệt bảng lương, ký lệnh chi, gửi lệnh cho ngân hàng và ngân hàng chuyển tiền là các sự kiện khác nhau. Không sự kiện nào tự chứng minh sự kiện tiếp theo đã xảy ra.

### 5.2. Kiến trúc và trách nhiệm

| Thành phần / vai trò | Trách nhiệm | Bằng chứng cần lưu |
| --- | --- | --- |
| Quản lý phòng ban | Xác nhận hoặc trả bảng công của phòng ban sau khi xử lý đơn từ | Người xử lý, thời điểm, bản công, lý do trả |
| HR | Khóa bảng công; kiểm tra và **xác nhận riêng bảng lương** so với công, đơn từ, hợp đồng, phụ cấp, bảo hiểm, tạm ứng | ID bản lương, phiên bản nguồn, tổng tiền, số nhân viên, người xác nhận, thời điểm |
| Bộ máy tính lương / người lập | Tính bản lương từ bảng công đã khóa và chính sách có hiệu lực | Bản sửa đổi, dòng lương, căn cứ tính, dấu vết người lập |
| Giám đốc | Phê duyệt hoặc trả lại đúng bản lương HR đã xác nhận; ký lệnh chi nếu lệnh được lập sau khi duyệt bảng lương | Quyết định, lý do trả, chữ ký gắn với nội dung bất biến |
| Kế toán | Lập lệnh chi từ bản đã duyệt, kiểm tra tài khoản và số tiền, gửi lệnh đã được ký, đối soát kết quả | Mã lệnh, danh sách khoản chi, mã giao dịch ngân hàng, chứng từ gửi/nhận |
| Ngân hàng | Tiếp nhận, thực hiện hoặc từ chối từng khoản chuyển; trả trạng thái có thể kiểm chứng | Mã giao dịch, kết quả từng người nhận, thời điểm, dữ liệu phản hồi gốc |

UI chỉ mở thao tác khi tài khoản có grant hiệu lực và phạm vi dữ liệu phù hợp. Người lập bảng lương không tự xác nhận HR hoặc tự phê duyệt bản mình lập; người lập lệnh chi không tự ký lệnh. Việc giám đốc phê duyệt bảng lương không đồng nghĩa ngân hàng đã nhận hay đã chi tiền.

### 5.3. Luồng chính

1. **Chốt nguồn công.** Các phòng ban xác nhận bảng công. HR khóa kỳ công và hệ thống tạo bản chụp theo phiên bản. Không tính lương từ dữ liệu công đang mở.
2. **Tính bản lương.** Hệ thống tạo bản sửa đổi mới từ bản công đã khóa, quyết định lương, phụ cấp, bảo hiểm và tạm ứng hợp lệ. Mỗi dòng giữ căn cứ tính và tổng thực lĩnh; số âm hoặc thiếu chính sách bắt buộc phải dừng.
3. **HR xác nhận bảng lương.** HR đối chiếu chênh lệch với kỳ trước, tổng nhân sự, ngày công/nghỉ/OT, các khoản cộng trừ và tài khoản thụ hưởng. Nếu sai, trả về người lập kèm lý do. Nếu đúng, xác nhận đúng ID và nội dung bản sửa đổi; mọi thay đổi sau đó làm xác nhận hết hiệu lực.
4. **Giám đốc phê duyệt.** Chỉ bản đã được HR xác nhận và chưa thay đổi mới được trình duyệt. Giám đốc xem tổng quỹ lương, số người nhận, các khoản bất thường và căn cứ của bản. Từ chối phải có lý do; phê duyệt khóa bản lương làm nguồn duy nhất cho lệnh chi.
5. **Kế toán lập lệnh chi.** Từ bản lương được duyệt, hệ thống tạo khoản phải trả và lệnh chi với danh sách người nhận, ngân hàng, số tài khoản, số tiền. Tổng lệnh phải bằng tổng khoản phải trả hợp lệ; không tạo hai nghĩa vụ chi cho cùng một dòng lương.
6. **Ký và gửi lệnh.** Theo mô hình hiện có, giám đốc/người có thẩm quyền ký lệnh chi nháp sau khi kế toán lập; kế toán chỉ gửi lệnh đã ký tới ngân hàng. Phải lưu nội dung được ký, mã yêu cầu duy nhất và bằng chứng ngân hàng đã **tiếp nhận**. Tiếp nhận chưa phải chuyển thành công.
7. **Ngân hàng xử lý, kế toán đối soát.** Nhận kết quả cho từng khoản từ ngân hàng và đối chiếu mã lệnh, tài khoản, số tiền. Chỉ khoản có bằng chứng thành công mới chuyển sang **đã chi**. Bản lương chỉ chuyển sang **đã trả hết** khi mọi khoản phải trả đã chi hoặc có quyết định xử lý riêng được ghi nhận.

```mermaid
sequenceDiagram
    participant Dept as Quản lý phòng ban
    participant HR as HR
    participant System as Hệ thống lương
    participant CEO as Giám đốc
    participant ACC as Kế toán
    participant Bank as Ngân hàng
    Dept->>HR: Xác nhận bảng công và đơn từ
    HR->>System: Khóa bảng công
    System-->>HR: Bản lương đã tính và căn cứ
    alt HR phát hiện sai
        HR-->>System: Trả về kèm lý do
        System-->>HR: Bản sửa đổi mới để kiểm tra
    else HR xác nhận
        HR->>System: Xác nhận bản lương cụ thể
        System-->>CEO: Trình bản đã được HR xác nhận
        alt Giám đốc trả lại
            CEO-->>System: Từ chối kèm lý do
        else Giám đốc phê duyệt
            CEO->>System: Phê duyệt bản lương
            ACC->>System: Lập lệnh chi từ bản đã duyệt
            CEO->>System: Ký lệnh chi
            ACC->>Bank: Gửi lệnh đã ký
            Bank-->>ACC: Biên nhận tiếp nhận
            Bank-->>ACC: Kết quả từng khoản chuyển
            ACC->>System: Đối soát bằng chứng ngân hàng
        end
    end
```

### 5.4. Trạng thái và nhánh ngoại lệ

| Đối tượng | Chuyển trạng thái mục tiêu | Điều kiện |
| --- | --- | --- |
| Bảng lương | Đã tính → HR xác nhận → Giám đốc duyệt → Đang chi → Đã trả hết | Mọi quyết định gắn với cùng bản sửa đổi; bản thay đổi phải duyệt lại |
| Bảng lương bị trả | Đã tính/HR xác nhận → Trả về → Bản sửa đổi mới | Có lý do, giữ lịch sử bản và quyết định cũ |
| Lệnh chi | Nháp → Đã ký → Ngân hàng tiếp nhận → Đang xử lý → Thành công/Thất bại một phần/Thất bại | Không gửi bản nháp, không đánh dấu thành công khi chỉ mới gửi |
| Khoản chi từng nhân viên | Chờ chi → Đang xử lý → Đã chi hoặc Thất bại | Kết quả gắn mã tham chiếu ngân hàng; xử lý lại không tạo khoản chi trùng |

- **Ngân hàng từ chối hoặc hết thời gian chờ:** tra cứu trạng thái bằng mã yêu cầu trước khi gửi lại. Không suy luận thất bại chỉ từ timeout; giữ mọi lần thử và phản hồi.
- **Thành công một phần:** giữ nguyên khoản đã chi; chỉ xử lý lại khoản thất bại sau đối soát. Không ghi cả bản lương là đã trả hết.
- **Sai công/lương sau khi giám đốc duyệt:** dừng lệnh chưa gửi, tạo bản sửa đổi và xin xác nhận lại. Nếu tiền đã chuyển, dùng quy trình điều chỉnh/đối trừ riêng; không sửa bản đã duyệt hoặc đã chi.
- **Tài khoản ngân hàng thay đổi:** thay đổi sau khi ký làm chữ ký hết hiệu lực; lập và ký lại lệnh trên dữ liệu mới. Không chuyển theo số tài khoản lấy động từ hồ sơ sau khi ký.
- **Tạm ứng:** khoản đã duyệt nhưng chưa có bằng chứng **đã chi tạm ứng** không được tự coi là tiền nhân viên đã nhận để khấu trừ trong bảng lương.

### 5.5. Đối chiếu với hệ thống hiện tại

| Bước | Hiện có trong mã nguồn | Còn thiếu để đạt luồng mục tiêu |
| --- | --- | --- |
| Xác nhận và khóa công | Xác nhận theo phòng ban; HR khóa kỳ và tạo snapshot; V45 đồng bộ giao dịch nộp đơn/xác nhận/khóa công theo tháng | Chưa nghiệm thu cạnh tranh giao dịch trên MySQL |
| Tính và xác nhận lương | Tính bản `CALCULATED`; Checker `payroll:verify` chuyển sang `VERIFIED`; HR `payroll:hr_confirm` chuyển sang `HR_CONFIRMED` hoặc trả về kèm lý do | Chưa nghiệm thu với tài khoản HR và dữ liệu lương thật |
| Giám đốc duyệt | `payroll:approve` chỉ duyệt bản `HR_CONFIRMED` và kiểm nội dung đã được HR xác nhận không đổi | Chưa nghiệm thu runtime |
| Lập, ký lệnh | Kế toán lập từ bản `APPROVED`, chụp thông tin người nhận trong từng dòng và người khác ký nội dung lệnh | Chưa nghiệm thu chữ ký và dữ liệu tài khoản với ngân hàng thật |
| Gửi ngân hàng | `export-unc` đổi trạng thái sang chờ đối soát | Chưa sinh file UNC và chưa gửi tới ngân hàng; chưa có biên nhận tiếp nhận |
| Đối soát | Nhận phản hồi ký số RSA cho từng khoản, đối chiếu lệnh, số tiền và tài khoản nhận trước khi ghi kết quả | Chưa có kênh gửi/nhận tự động hoặc biên nhận tiếp nhận từ ngân hàng thật; chỉ có thể nạp chứng từ ký số nếu ngân hàng cung cấp |

API đối soát `POST /api/v1/disbursements/orders/{id}/bank-result` nhận `payload` JSON nguyên văn và `signature` Base64 RSA-SHA256 của chính chuỗi UTF-8 đó. Khóa công khai ngân hàng và mã nhà cung cấp phải cấu hình ngoài ứng dụng qua `BANK_RECONCILIATION_PUBLIC_KEY_PATH` và `BANK_RECONCILIATION_PROVIDER`; khóa ký lệnh chi của doanh nghiệp không được dùng làm khóa xác nhận ngân hàng. Payload chứa `eventId`, `bankProvider`, `orderCode`, `orderPayloadHash`, `itemId`, `amount`, `currency`, `recipientAccountHash`, `status` (`SUCCESS`/`FAILED`), `bankTransactionId`, `evidenceReference`, `failureReason` nếu thất bại và `occurredAt` ISO-8601 có múi giờ. Hệ thống lưu nguyên văn phản hồi, chữ ký và dấu vân tay khóa xác minh; `eventId` chống xử lý lặp. Chưa có ngân hàng thật ký và cung cấp phản hồi, khoản chi vẫn ở trạng thái chờ đối soát; không tự xác nhận đã chuyển tiền.

Khi một lệnh có cả khoản thành công và thất bại, kế toán chỉ được thử lại các khoản `FAILED` còn nghĩa vụ `RESERVED`. Trước khi thử lại, hệ thống lưu ảnh chụp lần chi và kiểm chữ ký cũ; các khoản `SUCCESS` giữ nguyên nghĩa vụ `PAID`, không xuất lại. Lần thử mới dùng mã lệnh, chữ ký, tổng tiền và số người nhận chỉ gồm phần còn nợ; `activeAttempt=false` trên dòng đã trả ở lần trước. Khi mọi nghĩa vụ của bản lương đã được xác nhận thành công qua các lần chi, revision mới chuyển `PAID`. Xuất UNC và nhận kết quả ngân hàng đều xác minh lại chữ ký lệnh hiện tại. Khóa công khai ngân hàng phải được gắn trong container backend bằng cấu hình triển khai riêng; file `.env.example` chỉ có ô cấu hình trống, không chứa khóa giả.

Các API hiện có được tham chiếu từ [`openapi.yaml`](../../openapi.yaml) sau khi sinh lại từ backend. Tài liệu này **không** xác nhận đã tích hợp ngân hàng thật. Các tài liệu kiến trúc đa tenant hoặc cổng đa ngân hàng cũ trong `docs/` là thiết kế lịch sử, không phải bằng chứng chức năng đang chạy.

### 5.6. Điều kiện nghiệm thu khi triển khai

1. HR có màn xem chênh lệch/căn cứ và nút xác nhận hoặc trả lại bản lương theo đúng grant, scope; người lập không tự xác nhận.
2. Giám đốc chỉ duyệt bản HR đã xác nhận; bất kỳ sửa đổi nào tạo bản mới và yêu cầu xác nhận lại.
3. Kế toán chỉ tạo lệnh từ bản đã duyệt; tổng tiền và từng tài khoản/số tiền trong lệnh được cố định trước khi ký.
4. Gửi ngân hàng trả biên nhận tiếp nhận riêng; kết quả chuyển tiền có mã tham chiếu kiểm chứng được theo từng khoản.
5. Thất bại, timeout và thành công một phần không làm mất chứng cứ lần thử và không tạo khoản chi trùng.
6. Chỉ kết quả ngân hàng được đối soát thành công mới đổi khoản chi thành đã trả; không thể tự đánh dấu cả kỳ đã trả khi còn khoản thất bại.

### 5.7. Quyết định triển khai còn mở

- Chọn kênh ngân hàng thực tế: file UNC đưa lên cổng ngân hàng hay API ngân hàng. Cả hai đều cần chứng từ gửi và kết quả đối soát.
- Chốt việc giám đốc ký **lệnh chi sau khi duyệt bảng lương** như cơ chế hiện tại, hoặc thiết kế một lần ký bao phủ chính xác cả danh sách thụ hưởng được lập trước khi duyệt. Chưa được bỏ bước ký hiện tại khi chưa có phương án thay thế tương đương.
- Chốt người HR được xem chi tiết lương và phạm vi dữ liệu tương ứng; không cấp quyền toàn công ty chỉ vì có vai trò HR.

## 6. Trạng thái triển khai và thứ tự xử lý

### Kỳ điều chỉnh sau chi lương V62

**Tiếp nhận đơn muộn V65:** Nhân viên tạo pre-intake cho chính mình bằng `POST /api/v1/timesheets/late-requests` với loại nguồn, ngày, lý do và dữ liệu nhận diện đơn. Người có `timesheet:unlock` đúng phạm vi, khác người hưởng, ủy quyền trước khi mở kỳ. Trạng thái đi theo `REQUESTED` → `AUTHORIZED` → `OPENED` → `SUBMITTED`; hồ sơ chưa mở hết hạn sau 7 ngày, hồ sơ đã mở cho phép nộp trong 48 giờ. Đơn nghỉ/OT hoặc giải trình được nộp đúng nội dung đã ủy quyền mới tạo source `PENDING` và case V61 trong cùng giao dịch. Mỗi lần nộp lại sau hết hạn hoặc sau khi HR từ chối có `attempt_no` mới, giữ nguyên lịch sử; hồ sơ còn mở hoặc case còn xử lý chặn tạo trùng. HR có thể từ chối hồ sơ đang mở với lý do để giải phóng kỳ. Nếu HR từ chối source sau khi nộp, case chuyển `REJECTED`, có audit và không sinh nghĩa vụ tiền. OT được duyệt/hủy sau checkout tính lại phút OT trên attendance từ các đơn còn `APPROVED`, có audit, không sửa bảng lương `PAID` gốc. OT đi qua ranh giới hai tháng hiện dừng có kiểm soát vì cần mở và đối chiếu cả hai kỳ.

**Mở kỳ công sau chi lương (V64–V65):** HR có `timesheet:unlock` với phạm vi toàn công ty chỉ mở một revision công mới bằng `POST /api/v1/timesheets/periods/{periodId}/open-adjustment`. Yêu cầu chứa đúng một `caseId` của hồ sơ V61 hợp lệ hoặc `preIntakeId` của tiếp nhận đơn muộn đã được ủy quyền, kèm lý do. Với đơn mới sau chi lương, V65 tiếp nhận và ủy quyền trước, sau đó V64 mở revision công; người lao động nộp đơn đúng nhân viên, ngày và loại nguồn của tiếp nhận trong 48 giờ kể từ lúc mở, rồi V61 mới lập case khi nguồn PENDING tồn tại. Khi tiếp nhận đang `OPENED`, phòng ban và công ty chưa được xác nhận/khóa revision để tránh đóng kỳ trước khi có đơn. HR có đường từ chối tiếp nhận đã mở kèm lý do nếu người lao động không nộp. Mở kỳ lưu provenance có cấu trúc gắn revision mới với bản lương PAID gốc và căn cứ mở; không thay đổi revision lương gốc hoặc lệnh ngân hàng SUCCESS. Cổng mở kỳ thông thường từ chối kỳ đã có revision lương PAID. Mỗi kỳ chỉ mở tiếp khi không còn đợt điều chỉnh đang xử lý và lệnh chi lương thường đã đối soát `SUCCESS` có phản hồi ngân hàng ký số cho từng khoản; dữ liệu legacy thiếu chứng cứ phải đối soát riêng. Phòng ban phải xác nhận revision mới trước khi khóa công và tính bản lương so sánh.

Khi revision gốc đã `PAID`, người lập có `payroll:adjustment_create` và quyền trên nhân viên chọn một revision so sánh do chính bộ tính lương tạo từ **bảng công đã khóa ở phiên bản mới hơn**. Hệ thống chỉ nhận đơn nghỉ/tăng ca hoặc giải trình đã có quyết định `APPROVED`, hay yêu cầu hủy đơn có quyết định `CANCELLED`, sau thời điểm tiếp nhận hồ sơ; revision so sánh phải được tính sau quyết định đó. Nguồn `LATE_BANK_RESULT` dừng ở hồ sơ tiếp nhận vì V61 chưa gắn từng event ID và phản hồi ký số vào hồ sơ; không lấy trạng thái đơn tạm ứng làm chứng cứ chuyển tiền.

Chênh lệch của đợt là `net_salary` trong revision so sánh trừ `net_salary` của revision đã chi và trừ tổng chênh lệch các đợt đã `SETTLED` trước đó. Không nhập số tiền. Mỗi lần tính lưu dòng lương gốc, dòng so sánh, phiên bản công, quyết định nguồn, hash nội dung và người lập. Kết quả bằng 0 không tạo đợt tiền. Nếu còn đợt trước chưa tất toán, phải xử lý xong trước khi mở đợt mới; revision so sánh của đợt sau phải mới hơn mọi đợt trước. Đợt bị từ chối giữ nguyên lịch sử và có thể tạo lần tính mới bằng revision mới.

Trạng thái V62: `CALCULATED` → HR xác nhận `HR_CONFIRMED` → Giám đốc duyệt `APPROVED`. HR và Giám đốc có thể từ chối kèm lý do ở bước của mình. Người lập, HR, Giám đốc và người hưởng phải khác nhau; mỗi người phải có quyền trên nhân viên. V63 nhận duy nhất run `APPROVED` để tạo nghĩa vụ `PAY` hoặc `RECOVER` riêng; bản lương `REGULAR` đã chi giữ nguyên. `PAY` chỉ `SETTLED` sau phản hồi ngân hàng ký số; `RECOVER` chờ chứng từ thu hồi đáng tin, vì vậy có thể chặn đợt tiếp theo.

**Giới hạn:** Một số kỳ đã chi qua lệnh ngân hàng legacy không thể mở lại bảng công vì cổng `TimesheetService.unlock` chặn lệnh `SUCCESS`/`PROCESSING`. V62 không tự bỏ cổng đó và không sinh khoản chênh khi chưa có snapshot công/lương mới. V62 đối chiếu từng ngày công, tham chiếu nguồn, phân đoạn tăng ca, phiên bản chính sách và lịch sử quyết định giữa snapshot nền với snapshot mới; nếu có nhiều nguồn đổi hoặc không chứng minh được đúng nguồn hồ sơ, hệ thống chặn tính/duyệt. Chưa có quy trình batch nhiều nguồn cho cùng một snapshot hoặc chính sách tách riêng chênh lệch BHXH/thuế ngoài kết quả engine hiện hành.

Giờ bắt đầu/kết thúc và giờ nghỉ của ca có thể bị sửa dưới cùng Shift ID. Từ V62, mỗi dòng công mới chụp hash toàn bộ ca gắn với ngày; khi tính điều chỉnh, hash ca ở bản nền và bản so sánh phải tồn tại và bằng nhau, kể cả ngày có đơn thay đổi. Dòng công legacy chưa có hash **không được backfill từ ca hiện tại** vì không chứng minh được lịch sử; kỳ đó dừng ở hồ sơ chờ đối chiếu/thay nguồn chứng cứ.

Proof V62 còn chụp lịch làm việc/ngày lễ, hồ sơ việc làm, đầu vào từng bản chấm công và chuỗi chính sách lương/bảo hiểm/OT hiệu lực từng ngày. Hai revision phải khớp mọi nguồn ngoài đơn đang xét. Giải trình chỉ được đổi giờ vào/ra đúng nội dung được duyệt; tăng ca chỉ đổi số phút OT và phân đoạn trong khoảng giờ đơn, gồm trường hợp hủy tăng ca; nghỉ phép chỉ nhận bản chấm công thuộc dấu vết tác động của đơn. Bất kỳ snapshot cũ thiếu hash hoặc có thay đổi đồng thời không quy được về nguồn đều dừng ở hồ sơ chờ đối soát, không phát lệnh chi.

Tăng ca bắt đầu ngày cuối tháng trước và kéo sang ngày đầu kỳ cần snapshot đầu vào của bản chấm công ngày neo bên tháng trước trong cả hai revision. V62 lưu thêm đầu vào ngày neo này cho snapshot mới; baseline lịch sử không có nó sẽ bị chặn vì không thể dựng lại chứng cứ cũ từ hàng hiện tại.

Snapshot mới còn chụp hash lịch/ngày lễ, hồ sơ việc làm và từng bản chấm công đầu vào. Bản tính lương chụp hash chính sách lương/bảo hiểm theo **mọi ngày trong kỳ**, hồ sơ kê khai bảo hiểm và các hệ số OT hiệu lực, rồi đối chiếu với bản nền; tạm ứng đã chi phải có cùng số tiền. Với OT, chỉ bản chấm công của đúng phân đoạn nguồn được thay số phút OT, các trường còn lại phải giống nhau. Thiếu bất kỳ hash nền nào hoặc thay đổi nguồn ngoài đơn thì dừng; không backfill dữ liệu cũ từ trạng thái hiện tại.

### Tiến độ ngày 27/10/2026

**Bước tiếp nhận sau chốt lương (V61):** Khi phát hiện đơn nghỉ/tăng ca đang chờ, đề nghị hủy đơn đã duyệt, đơn giải trình đang chờ hoặc nghi vấn kết quả tạm ứng đến muộn trong một kỳ đã có bảng lương `APPROVED`/`PAID`, người có `payroll:adjustment_create` trong phạm vi nhân viên có thể lập hồ sơ tại `/api/v1/payroll/adjustments`. Hồ sơ gắn bản lương gốc, dòng lương gốc nếu có, nguồn đơn, trạng thái nguồn lúc tiếp nhận, căn cứ và người lập; gửi lại **cùng nguồn và cùng loại sự kiện** trả hồ sơ cũ, còn sự kiện khác bản chất của cùng đơn có hồ sơ riêng. HR và người duyệt bảng lương chỉ xem hồ sơ trong phạm vi quyền của mình. Trạng thái `AWAITING_CALCULATION` có nghĩa **chưa xác định chênh lệch tiền và chưa có nghĩa vụ chi/thu hồi**; hồ sơ không sửa bản công, bảng lương, đơn gốc hoặc kết quả ngân hàng.

V62–V63 đã có bộ tính chênh từ phiên bản công/lương mới và bước HR xác nhận → Giám đốc duyệt → tạo nghĩa vụ chi hoặc thu hồi. Chứng cứ ngân hàng ký số mới tất toán khoản chi; khoản thu hồi cần chứng từ đáng tin và hiện có thể còn chờ. Không nhập tay số tiền chênh. Kết quả ngân hàng tạm ứng đến muộn phải xác minh chữ ký, event và tài khoản nhận trước khi tính chênh; hồ sơ tiếp nhận tự nó không chứng minh tiền đã chuyển.

- **Đã có trong mã nguồn/API, chưa nghiệm thu toàn luồng:** V41–V59 đã nối nộp → phân loại/duyệt → tác động công hoặc lịch → khóa công → tính/duyệt lương cho các nhánh nghỉ, OT, đổi ca, giải trình, điểm danh từ xa và tạm ứng. Các lỗi P0 ban đầu về mã quyết định điểm danh từ xa, danh sách người được mời đổi ca, quyền duyệt OT/giải trình, tạm ứng trừ lương trước khi chi và đơn phép vượt quỹ đã có bản sửa. HR xác nhận bảng lương trước Giám đốc; đối soát chi lương theo từng khoản, giữ khoản đã trả khi thử lại; V59 chụp tài khoản nhận tạm ứng và chặn kết quả ngân hàng sai người nhận hoặc đến không đúng thứ tự.
- **Chưa có bằng chứng nghiệm thu runtime đầy đủ:** cần đi qua từng vai trò với dữ liệu MySQL, kiểm grant/scope, cạnh tranh nộp đơn với xác nhận/khóa công, tính OT qua ngày/tháng, quỹ phép và kết quả tiền thực nhận. Mã nguồn đã triển khai không đồng nghĩa toàn bộ nghiệp vụ đã được nghiệm thu. Công ty vẫn cần ban hành hệ số OT `NIGHT`; thiếu chính sách hiệu lực thì dừng tính.
- **Khoảng trống nội bộ còn lại:** V61–V65 đã có mã nguồn cho tiếp nhận đơn muộn, mở kỳ, tính chênh, xác nhận, duyệt và nghĩa vụ chi/thu hồi riêng; chưa nghiệm thu toàn luồng trên MySQL và theo từng vai trò. OT qua ranh giới tháng cần cơ chế mở, đối chiếu hai kỳ; nguồn ngân hàng đến muộn thiếu event ký số trong hồ sơ chưa được tính tiền. Phép chuyển kỳ và ngoại lệ bảo hiểm theo tháng nghỉ chế độ cần quy tắc riêng. Contract DTO của đổi ca, giải trình và điểm danh từ xa đã được khai báo trong backend nhưng OpenAPI generated và UI cần đồng bộ trước nghiệm thu.
- **Ranh giới hệ thống bên ngoài:** chưa có kênh gửi lệnh/biên nhận tiếp nhận từ ngân hàng, cũng chưa có ngân hàng thật cung cấp kết quả từng khoản ký số để đối soát; thiếu khóa tin cậy thì không xác nhận đã chi. Hồ sơ BHXH hiện được HR cập nhật thủ công, chưa có kênh tiếp nhận, xác minh, đối soát hoặc chi trợ cấp từ cơ quan BHXH. Các tích hợp này cần thông tin kết nối và chứng từ từ bên ngoài; không tự tạo kết quả thành công.

| Ưu tiên | Hạng mục | Trạng thái và việc cần làm |
| --- | --- | --- |
| P0 lịch sử | Quyết định điểm danh từ xa; đồng nghiệp phản hồi đổi ca; quyền xử lý giải trình/OT; cổng đơn trước khóa công | Đã sửa trong mã nguồn. Cần nghiệm thu theo vai trò, grant/scope và giao dịch cạnh tranh trên MySQL. |
| P0 lịch sử | Quỹ phép theo năm, phương án vượt quỹ và hai xác nhận nghỉ không lương; tạm ứng chỉ khấu trừ khi có kết quả chi xác thực | Đã triển khai các cổng nghiệp vụ. Cần đối chiếu số dư legacy, trường hợp qua kỳ và chứng từ ngân hàng thực tế. |
| P1 nội bộ | Kỳ điều chỉnh sau khóa/đã chi, đơn/hủy đến muộn và tạm ứng thành công muộn | V61–V65 đã có đường xử lý trong mã nguồn cho LEAVE/CORRECTION và delta có chứng cứ; cần build, áp migration, sinh OpenAPI và nghiệm thu runtime. Tạm ứng thành công muộn thiếu event ký số gắn hồ sơ, OT qua hai kỳ và thu hồi chưa có chứng từ vẫn bị chặn. |
| P1 nội bộ | Ngoại lệ bảo hiểm tháng nghỉ chế độ, phép chuyển kỳ và OpenAPI/UI cho đơn từ | Cần bổ sung quy tắc, nguồn dữ liệu, sinh OpenAPI generated từ DTO backend và nối UI trước khi nghiệm thu trọn luồng. |
| P1 bên ngoài | Gửi lệnh ngân hàng, biên nhận tiếp nhận và phản hồi ký số từng khoản; tiếp nhận và đối soát trợ cấp BHXH | Chưa tích hợp bên ngoài. Cần kênh, cấu hình và chứng từ thật; chỉ phản hồi được xác minh mới ghi đã chi. |

Đối chiếu triển khai tại [`roleUiMap.tsx`](../../frontend/src/config/roleUiMap.tsx), [`permission-ui-matrix.md`](../reviews/permission-ui-matrix.md) và contract generated [`openapi.yaml`](../../openapi.yaml). Bảng ưu tiên cũ là danh sách lỗi P0 khi bắt đầu triển khai, không còn là danh sách việc chưa sửa. Trạng thái “đã có trong mã nguồn/API” khác với “đã nghiệm thu runtime” và “đã tích hợp ngân hàng/BHXH thật”.
