# Hủy đơn nghỉ đã duyệt

## Context
Đơn nghỉ đã duyệt có thể giữ quỹ phép và tạo hoặc đổi bản chấm công. Trước V54, hệ thống không lưu trạng thái chấm công trước khi duyệt, nên không thể tự suy ra cách hoàn nguyên an toàn.

## Decision
- Khi duyệt đơn nghỉ, lưu dấu vết cho từng bản chấm công bị thay đổi: bản ghi được tạo mới hay đã có, trạng thái và ghi chú cũ, ghi chú sau duyệt.
- Hủy đơn đã duyệt cần lý do, khóa nhân viên và kỳ công trong cùng giao dịch; chỉ thực hiện nếu kỳ chưa được xác nhận/khóa và các bản chấm công vẫn khớp dấu vết.
- Cổng HTTP cho phép `leave:cancel_own` hoặc `leave:policy_manage`; controller vẫn xác minh chủ đơn hoặc scope HR trên nhân viên đích. Quyền route không thay thế kiểm tra đối tượng.
- Đổi trạng thái đơn sang `CANCELLED` giải phóng ngày phép theo từng năm vì quỹ phép tính từ các đơn `PENDING` và `APPROVED`; không sửa trực tiếp số ngày của kỳ phép.
- Đơn duyệt trước khi có dấu vết, hồ sơ bảo hiểm đã nộp/duyệt, hoặc công đã sửa phải đi qua quy trình HR điều chỉnh. Bản công/lương đã khóa, duyệt hoặc chi không được ghi đè.

## Impact
Các luồng chỉnh chấm công sau duyệt cần giữ hoặc xác minh provenance của đơn nghỉ. Khi bổ sung điều chỉnh sau khóa, phải tạo revision/kỳ điều chỉnh và giữ lịch sử bản đã chốt.
