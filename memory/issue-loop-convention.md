# Issue Loop Convention

## Context

Dự án có nhiều module và nhiều agent có thể xử lý các task nối tiếp nhau. Nếu issue, workaround và nguyên nhân không được ghi tập trung, cùng một lỗi có thể bị tái tạo nhiều lần.

## Decision

Sử dụng `.agent/ISSUE_LOOP/issue-log.md` làm sổ issue dùng chung. Agent phải đọc sổ này trước khi coding và cập nhật ngay khi phát hiện issue mới hoặc issue tái diễn.

## Rules

- Mỗi issue có ID `IL-XXX`, trạng thái, severity, module, tag, recurrence và bằng chứng verification.
- Không ghi secret, token, PII hoặc dữ liệu khuôn mặt thật.
- Phân biệt dữ kiện đã xác minh với giả thuyết.
- Issue tái diễn phải có recurrence tăng dần và prevention mới.
- Issue thay đổi convention, architecture hoặc constraint phải được đồng bộ thêm vào memory liên quan.

## Impact

Quy trình task chuyển thành `Read Issue Loop -> Match -> Plan -> Code -> Verify -> Record -> Prevent`. Definition of Done phải xác nhận Issue Loop đã được đọc và changelog đã cập nhật khi issue log thay đổi.
