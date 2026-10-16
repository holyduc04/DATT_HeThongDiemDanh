# Spike MySQL 8: FK/CHECK/generated key (throwaway)

Câu hỏi: bản rút gọn của chuỗi payroll → obligation → item, approval, invitation và leave ledger có được MySQL 8 thực sự ép bằng composite FK, CHECK và generated STORED UNIQUE như hồ sơ `impl/04`/`impl/10` mô tả không?

Chạy từ workspace bằng `powershell -NoProfile -File impl/spikes/mysql-invariants/run.ps1`. Cần Docker Engine và image `mysql:8.0` có sẵn. Script tạo container tên ngẫu nhiên, **không gắn volume/port**, chỉ dùng schema `attendance_invariant_spike` bên trong và tự dừng/xóa container. Không gọi database ứng dụng hoặc migration thật.

`schema.sql` chỉ là DDL tối thiểu của spike, **không phải migration**. Bộ case âm kiểm đúng người nhận, bank_ref item gốc, hold duy nhất, SoD người lập/ký, approval reviewer, generated FK, invitation và phép. Case dương minh họa item thay thế sau khi hold được giải phóng. Script đối chiếu cả mã lỗi/constraint, không xem mọi lỗi SQL là “test âm pass”.

Giới hạn: spike không chứng minh kiểm trạng thái VERIFIED tại thời điểm ký, bằng chứng chưa gửi, policy pháp lý, tổng component liên bảng hoặc migration legacy. Các invariant này vẫn cần command có khóa, test tích hợp và đối soát trên schema đích. Kết quả lần chạy và phiên bản server cần ghi ở đây trước khi kết luận.

Trạng thái: đã chạy ngày 2026-10-11 trên MySQL 8.0.46; 23/23 ca đạt. Hai lỗi trong harness (ca cross-membership bị CHECK chặn trước FK, ca generated guard đụng UNIQUE participant) đã được sửa để mỗi ca kiểm đúng constraint mục tiêu.
