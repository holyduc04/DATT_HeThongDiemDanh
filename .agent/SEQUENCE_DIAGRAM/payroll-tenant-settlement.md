# Payroll settlement cấp tenant

REGULAR luôn xử lý ở tenant; xác nhận công theo department/assignment segment. Allocation hiện chỉ phân bổ net, không phải chi phí chủ lao động.

~~~mermaid
sequenceDiagram
    actor HR as HR
    actor K as Kế toán
    actor C as Người kiểm tra
    actor A as Người duyệt
    participant TS as Timesheet
    participant PR as Payroll
    participant PAY as Payment
    participant DB as MySQL
    participant Bank as Ngân hàng
    HR->>TS: Xác nhận công phòng theo segment
    TS->>DB: Lưu revision và xác nhận
    alt Đủ phòng
        TS->>DB: Khóa bảng công tenant
        K->>PR: Tính REGULAR tenant/kỳ
        PR->>DB: Chụp component theo spell/hợp đồng và statutory + tenant policy đã publish
        PR->>DB: Kiểm unique run/revision APPROVED
        C->>PR: Kiểm tra bản lương
        A->>PR: Duyệt từ trạng thái VERIFIED theo SoD
        PR->>DB: Decision ghi source grant; chỉ một revision APPROVED
        alt Net dương
            PR->>PAY: Chốt bank_ref VERIFIED của đúng membership trên line/obligation
            PAY->>DB: FK item gốc cùng membership và bank_ref; giữ chỗ
        else Net âm
            PR->>DB: Ghi adjustment ledger append-only, không tạo lệnh chi
        end
        PAY->>DB: Kiểm revision nhận VERIFIED lúc tạo item và lúc ký; chọn source revision/mandate
        alt Phát hiện tài khoản nhận sai trước gửi
            PAY->>DB: Khóa order/item/export/dispatch; chứng minh chưa cấp UNC/chưa gửi
            PAY->>DB: CANCELLED_BEFORE_SEND + proof, nhả hold; signed order hết hiệu lực nghiệp vụ
            K->>PAY: Tạo replacement cùng người, tài khoản VERIFIED, duyệt độc lập
        end
        PAY->>Bank: Xuất UNC/gửi lệnh đã ký
        Bank-->>PAY: Kết quả hoặc hoàn tiền
        alt Hoàn tiền có evidence
            PAY->>DB: RETURNED có evidence, giữ obligation
            K->>PAY: Replacement cùng người, revision tài khoản VERIFIED mới + duyệt độc lập
        else Thay đổi số tiền
            PR->>DB: ADJUSTMENT run
        end
    else Thiếu xác nhận
        TS-->>HR: Tạm chặn khóa kỳ và REGULAR (D10 mở)
    end
~~~

Quy tắc: UNKNOWN_TIMEOUT, RETURN_PENDING_EVIDENCE và UNC đã xuất không được giả là chưa gửi; giữ hold để đối soát. Replacement dùng cùng obligation và **không đổi membership người hưởng lương**; chỉ đổi revision tài khoản VERIFIED sau approval độc lập. Người ký khác người lập order. Đổi số tiền đi qua ADJUSTMENT trỏ dòng gốc. D10 chưa quyết định cách xử lý phòng thiếu xác nhận.
