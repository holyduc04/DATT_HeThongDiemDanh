# Kỳ điều chỉnh lương sau khi đã chi

```mermaid
sequenceDiagram
    actor Maker as Người lập
    actor Employee as Người lao động
    actor HR
    actor Director as Giám đốc
    participant Intake as Tiếp nhận muộn V65
    participant Case as Hồ sơ V61
    participant Timesheet as Bảng công revision
    participant Engine as Bộ tính lương
    participant Run as Kỳ điều chỉnh V62
    participant Settlement as Nghĩa vụ V63
    participant Bank as Ngân hàng

    Employee->>Intake: Xin tiếp nhận đơn đến muộn
    HR->>Intake: Ủy quyền đúng người, kỳ và nguồn
    HR->>Timesheet: Mở revision công riêng từ intake/case V64
    Note over Timesheet: Giữ nguyên revision PAID và lệnh SUCCESS
    Employee->>Case: Nộp đơn đúng intake, tạo case V61
    Note over Case: Chụp revision PAID và trạng thái nguồn
    HR->>Timesheet: Xử lý đơn và khóa bản công mới
    Timesheet->>Engine: Tính revision so sánh CALCULATED
    Maker->>Run: Chọn hồ sơ và revision so sánh
    Run->>Case: Kiểm nguồn và quyết định sau intake
    Run->>Timesheet: So hash ca, lịch, hồ sơ và attendance từng ngày
    Run->>Engine: Đọc hai dòng lương và phiên bản công
    Run->>Run: Delta = net mới - net gốc - delta đã tất toán
    HR->>Run: Xác nhận snapshot và chênh lệch
    Director->>Run: Duyệt độc lập
    Run->>Settlement: Run APPROVED, delta có dấu
    alt Delta dương
        Settlement->>Bank: Lệnh chi riêng
        Bank-->>Settlement: Kết quả ký số SUCCESS
        Settlement->>Run: SETTLED
    else Delta âm
        Settlement->>Settlement: Công nợ RECOVER chờ chứng từ
        Note over Run: Chưa SETTLED, chặn đợt tiếp theo
    end
```

Run và nghĩa vụ điều chỉnh không sửa revision lương thường đã `PAID`. Nguồn tạm ứng thiếu bằng chứng ngân hàng có chữ ký và kỳ bị lệnh legacy chặn mở công dừng trước bước tính tiền.
