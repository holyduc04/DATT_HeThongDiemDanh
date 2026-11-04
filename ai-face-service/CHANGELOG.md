# AI Face Service Changelog

2026-11-03 ; Fix - Yêu cầu tháo phụ kiện khi không đủ vùng mặt để xác thực

#### Mô tả:
- Verify vẫn cho phép thử nhận diện khi chỉ một vùng mắt hoặc miệng bị che; nếu cả hai vùng đạt ngưỡng che phủ thì trả `OCCLUDED` trước PAD và so khớp.
- Nếu một vùng bị che, PAD đạt nhưng so khớp thất bại, trả `OCCLUDED` để gợi ý tháo phụ kiện; không cho check-in.
- Thêm test hồi quy cho một vùng che, hai vùng che và enrollment mặt rõ.

#### Notes:
- Quyết định dựa trên heuristic texture hiện có; không khẳng định đo chính xác phần khuôn mặt nhìn thấy.
- 6/6 test quy tắc che mặt và route verify chạy thành công trong Docker.
- Đã build và cập nhật container AI; trạng thái `healthy` sau triển khai.

#### Pending:
- Cần kiểm thử camera thật với khẩu trang, kính râm, đồng thời đo FAR/FRR và lỗi giả mạo.

2026-11-03 ; Removed - Bỏ theo dõi môi trường Python cục bộ trên Git

#### Mô tả:
- Bỏ `.venv/` khỏi chỉ mục Git và thêm quy tắc ignore chung, giữ môi trường đang có trên máy.
- Giữ nguyên requirements, source và model trong `models/` để cài đặt/build lại bằng Docker.
- Bỏ theo dõi token JWT được lưu trong `testbench/token_user4.txt`; ignore các file token đầu ra tiếp theo, giữ bản cục bộ.

#### Notes:
- Không thay đổi pipeline nhận diện hoặc chống giả mạo.
- Dependency trong lịch sử Git cũ không được xóa bằng thao tác này.

#### Pending:
- Chưa nghiệm thu camera/liveness thật; không coi việc push GitHub là bằng chứng kiểm thử AI.

2026-11-03 ; Changed - Cho phép xác thực có khẩu trang/kính và giữ anti-spoof theo single-pass
