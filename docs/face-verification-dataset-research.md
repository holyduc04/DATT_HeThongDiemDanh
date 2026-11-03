# Nghiên cứu dữ liệu cho xác thực khuôn mặt

Ngày: 2026-11-03

## Mục tiêu

Chuẩn bị dữ liệu cho hai bài toán riêng:

1. Face Presentation Attack Detection (PAD): phân biệt người thật với ảnh in, ảnh trên điện thoại/laptop và video replay.
2. Robust face verification: giữ khả năng xác thực khi người dùng đeo khẩu trang/kính và có thay đổi ngoại hình.

Không nên trộn hai nhãn này thành một nhãn `fake/real`: khẩu trang hoặc kính là biến thiên ngoại hình của người thật, còn ảnh/video replay là tấn công trình diện.

## Nguồn dữ liệu đề xuất

| Ưu tiên | Bộ dữ liệu | Phù hợp | Ghi chú về nguồn/giấy phép |
|---|---|---|---|
| 1 | CelebA-Spoof | PAD quy mô lớn; có nhãn phụ kiện như kính, mũ, khuôn mặt và loại spoof | 625.537 ảnh, 10.177 người, 43 thuộc tính. Trang chính thức ghi rõ chỉ dùng cho nghiên cứu phi thương mại và không được phân phối lại. [Trang chính thức](https://github.com/ZhangYuanhan-AI/CelebA-Spoof) |
| 2 | OULU-NPU | Replay/print trong điều kiện camera di động, nhiều thiết bị và ánh sáng | 4.950 video real/attack, quay bằng 6 thiết bị di động và 3 session. [Trang database chính thức](https://sites.google.com/site/oulunpudatabase/) |
| 3 | CASIA-SURF | PAD có RGB + depth + IR; hữu ích để tham khảo và benchmark | 1.000 người, 21.000 video, 3 modality. Với hệ thống hiện tại chỉ có RGB nên dùng chủ yếu cho nghiên cứu/đánh giá. [Bài báo CVF](https://openaccess.thecvf.com/content_CVPR_2019/html/Zhang_A_Dataset_and_Benchmark_for_Large-Scale_Multi-Modal_Face_Anti-Spoofing_CVPR_2019_paper.html) |
| 4 | MaskedFace-Net | Bổ sung ảnh đeo khẩu trang đúng/sai | 137.016 ảnh theo trang dự án, chia thành correctly masked và incorrectly masked. Đây là dữ liệu tổng hợp từ FFHQ, phù hợp augmentation/robustness hơn là xác thực danh tính. [Repository chính thức](https://github.com/cabani/MaskedFace-Net) |

## Bộ dữ liệu nội bộ bắt buộc

Dù dùng các nguồn trên, cần tự quay một bộ nhỏ với đúng camera của hệ thống:

- `LIVE_CLEAR`: người đăng ký thật, mặt rõ, nhiều góc và ánh sáng.
- `LIVE_MASK`: người thật đeo khẩu trang đúng cách.
- `LIVE_GLASSES`: kính không kính râm và kính có phản xạ nhẹ.
- `LIVE_APPEARANCE`: thay đổi tóc, râu, mũ, áo; không dùng làm dữ liệu đăng ký chính.
- `IMPOSTOR`: người khác nhìn vào camera.
- `PRINTED_PHOTO`: ảnh in đặt trước camera.
- `PHONE_SCREEN` và `LAPTOP_SCREEN`: hiển thị ảnh tĩnh trên màn hình.
- `VIDEO_REPLAY`: phát video khuôn mặt trên điện thoại/laptop.
- `STATIC_REPLAY`: gửi lại cùng một frame nhiều lần để kiểm tra chống buffer lặp.

Mỗi ca nên có tối thiểu 20--30 phiên, mỗi phiên 3--5 giây; tách người theo `subject_id`, không được chia frame của cùng một video sang cả train và test.

## Cách ghép với hệ thống hiện tại

- Dùng CelebA-Spoof/OULU-NPU để huấn luyện hoặc kiểm tra PAD; map về `LIVE` và `SPOOF`, giữ loại tấn công trong metadata.
- Dùng MaskedFace-Net làm augmentation/kiểm tra khả năng chịu khẩu trang; không dùng nó để kết luận người đó có đúng danh tính hay không.
- Dùng bộ nội bộ để đo FAR/FRR và kiểm tra đúng webcam, độ phân giải, ánh sáng và màn hình thực tế.
- Giữ split theo người và theo thiết bị; không chỉ random split theo ảnh.
- Không đưa dữ liệu khuôn mặt public vào Git hoặc Docker image. Lưu ngoài repo, chỉ commit manifest/hash và script tiền xử lý sau khi kiểm tra điều khoản.

## Thứ tự triển khai khuyến nghị

1. Tải metadata/protocol trước, chưa tải toàn bộ ảnh.
2. Chọn OULU-NPU + CelebA-Spoof cho PAD baseline.
3. Tạo bộ nội bộ 8 nhóm ở trên bằng webcam hiện tại.
4. Đánh giá `FAR`, `FRR`, `APCER`, `BPCER`, `ACER` theo từng nhóm tấn công.
5. Chỉ sau khi có số đo mới điều chỉnh `AI_FACE_TOLERANCE` và ngưỡng liveness.

## Hạn chế và cảnh báo

- Không bộ dữ liệu public nào bảo đảm phát hiện mọi deepfake hoặc mọi video replay.
- PAD hiện tại của repo là passive; kiểm tra 3 frame khác nhau giúp chặn frame tĩnh lặp nhưng chưa thay thế challenge ngẫu nhiên.
- Cần kiểm tra quyền sử dụng của từng bộ dữ liệu trước khi dùng ngoài phạm vi nghiên cứu/đồ án.
