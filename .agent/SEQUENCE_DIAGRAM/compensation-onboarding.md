# Tiếp nhận nhân viên và xác lập lương, phụ cấp, bảo hiểm

```mermaid
sequenceDiagram
    actor HR as Nhân sự
    actor PayrollOfficer as Kế toán lương
    actor Executive as Người phê duyệt
    participant UI as Giao diện nhân sự
    participant Admin as AdminController
    participant Policy as CompensationAdministrationService
    participant DB as MySQL
    participant Payroll as PayrollWorkflowService
    participant Resolver as CompensationPolicyService
    participant Advance as SalaryAdvanceService
    participant Order as DisbursementWorkflowService

    HR->>UI: Nhập danh tính, phòng ban, chức danh, chi nhánh
    UI->>Admin: POST /api/v1/admin/users
    Admin->>DB: Lưu account và employment profile
    Admin-->>UI: Tài khoản được tạo, chưa có lương được duyệt
    HR->>UI: Đề xuất quyết định lương, ngày hiệu lực, số quyết định
    UI->>Policy: POST salary-decisions
    Policy->>DB: Lưu PENDING_APPROVAL
    Executive->>UI: Duyệt quyết định lương
    UI->>Policy: POST salary-decisions/{id}/approve
    Policy->>DB: Kiểm tra khác người đề xuất và lưu ACTIVE
    Executive->>UI: Ban hành phụ cấp cố định theo chức danh
    UI->>Policy: POST job-titles/allowances
    Policy->>DB: Lưu quy tắc phụ cấp có ngày hiệu lực
    HR->>UI: Ghi loại, thời hạn hợp đồng và quốc tịch
    UI->>Policy: POST insurance-enrollments
    Policy->>DB: Suy diện tham gia theo hợp đồng, lưu ngày hiệu lực
    Note over DB: Tỷ lệ BH và lương tối thiểu vùng chỉ được phát hành qua migration có căn cứ pháp luật
    Note over DB,Payroll: V35 lưu mốc đầu tháng kế tiếp trong payroll_revision_cutover; chỉ kỳ từ mốc này dùng revision mới
    HR->>UI: Nhân viên hoặc người có quyền gửi yêu cầu tạm ứng
    UI->>Advance: POST /api/v1/salary-advances
    Advance->>DB: Lưu yêu cầu theo người và kỳ
    Executive->>UI: Người có quyền duyệt tạm ứng
    UI->>Advance: POST /api/v1/salary-advances/{id}/approve
    Advance->>DB: Khóa số tiền tạm ứng đã duyệt cho kỳ
    Payroll->>DB: Đọc bảng công chi tiết ngày từ revision đã khóa
    loop Mỗi ngày hưởng lương
        Payroll->>Resolver: Resolve theo workDate
        Resolver->>DB: Đọc quyết định lương, phụ cấp và chức danh đúng ngày
        Payroll->>DB: Lưu payroll_line_segments với nguồn và tiền ngày
    end
    alt Căn cứ bảo hiểm thay đổi trong tháng
        Executive->>UI: Xác nhận hồ sơ kê khai BH tháng
        UI->>Policy: POST insurance-declarations với ngày căn cứ và số hồ sơ
        Policy->>Resolver: Tự tính basis từ các phiên bản có hiệu lực
        Policy->>DB: Lưu căn cứ và nguồn đã xác nhận
    else Thiếu hồ sơ kê khai bắt buộc
        Payroll-->>UI: Từ chối tính bảng lương
    end
    Payroll->>DB: Lưu PayrollLine, tiền BH tháng, tạm ứng đã duyệt và ID nguồn
    Executive->>UI: Thẩm tra và phê duyệt bản lương theo SoD
    UI->>Payroll: verify rồi approve revision
    Payroll->>DB: Khóa bản được duyệt và đối chiếu lại tạm ứng
    UI->>Order: Tạo lệnh chi từ revision APPROVED
    Order->>DB: Ghi một lệnh chi cho revision và các khoản chi thực nhận
    Executive->>UI: Ký, xuất và đối soát lệnh chi theo từng grant
    UI->>Order: sign, export-unc, reconcile
    Order->>DB: Ghi trạng thái chi trả và tham chiếu giao dịch
    alt Ngân hàng xác nhận thất bại
        Order->>DB: Lưu attempt cũ, chữ ký và mã giao dịch vào lịch sử bất biến
        PayrollOfficer->>UI: Nêu lý do thử lại lệnh chi
        UI->>Order: retry FAILED trên cùng order
        Order->>DB: Kiểm nghĩa vụ còn RESERVED, đặt lại DRAFT để ký lại
    end
    UI->>DB: Xem revision APPROVED/PAID qua workflow, phiếu lương và report
```

## Giới hạn đã biết

- Kỳ trước mốc `payroll_revision_cutover.first_revision_period` không có lịch sử chức danh/chi nhánh đáng tin để tính revision mới. Trường hợp lao động nước ngoài, đang hưởng hưu hoặc hợp đồng dưới một tháng cần thẩm định riêng; payroll từ chối tính OT khi chưa có chính sách đơn giá theo loại ngày.
