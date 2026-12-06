# Dữ liệu thử nghiệm face anti-spoofing

> Thư mục này bị loại khỏi Git vì chứa dữ liệu khuôn mặt/video bên ngoài.

Subset hiện tại được tải từ mirror công khai `UniqueData/celeba-spoof-dataset` trên Hugging Face:

- `celeba-spoof-hf-sample/photo/0.jpg`
- `celeba-spoof-hf-sample/photo/1.jpg`
- `celeba-spoof-hf-sample/video/0.mp4`

Nguồn: https://huggingface.co/datasets/UniqueData/celeba-spoof-dataset

Giấy phép được trang nguồn ghi là `CC BY-NC-ND 4.0`. Subset này chỉ dùng để smoke-test đọc ảnh/video và chuẩn hóa input; chưa dùng để kết luận nhãn `LIVE/SPOOF` vì manifest của mirror không cung cấp nhãn đầy đủ cho từng file.
