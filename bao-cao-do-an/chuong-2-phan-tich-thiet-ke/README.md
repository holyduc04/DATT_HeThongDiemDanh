# Chương II. Phân tích và thiết kế hệ thống

Thư mục lưu toàn bộ tài liệu phân tích yêu cầu, phân tích Use Case và thiết kế kiến trúc – dữ liệu của **Chương II** theo [Dàn ý báo cáo](../dan-y-bao-cao.md).

## Cấu trúc thư mục

```text
chuong-2-phan-tich-thiet-ke/
├── README.md
├── muc-2-1-phan-tich-usecase.md                 # Mục 2.1: Yêu cầu, 5 Tác nhân, Hình 2.1–2.8 & 14 bảng đặc tả UC
├── muc-2-2-thiet-ke-he-thong.md               # Mục 2.2: Toàn văn báo cáo độc lập (39 lớp, 64 quan hệ, Hình 2.9–2.10, Bảng 2.15–2.53)
├── muc-2-3-thiet-ke-nhan-dien-khuon-mat.md    # Mục 2.3: Thiết kế phân hệ Nhận diện khuôn mặt & Chống giả mạo (Hình 2.11–2.12, Bảng 2.54–2.57)
├── muc-2-4-thiet-ke-tro-ly-ao-chatbot.md      # Mục 2.4: Thiết kế phân hệ Trợ lý ảo nhân sự & quy chế (Hình 2.13–2.14, Bảng 2.58–2.60)
└── muc-2-2-thiet-ke-he-thong/                   # Dàn ý Mục 2.2 & hồ sơ phụ lục từng cụm
    ├── dan-y-muc-2-2.md                         # Dàn ý chi tiết Mục 2.2 (2.2.1 Biểu đồ lớp & 2.2.2 Cơ sở dữ liệu)
    └── thiet-ke-cum/                            # Hồ sơ làm việc & phụ lục zoom 7 cụm (diagrams/*/theo-cum/)
        ├── cum-1-to-chuc-nhan-su-phan-quyen.md  # Cụm 1 (11 lớp / 11 bảng, Phụ lục Cụm 1)
        ├── cum-2-lich-ca-ngay-le.md             # Cụm 2 (4 lớp / 4 bảng, Phụ lục Cụm 2)
        ├── cum-3-cham-cong-bang-cong.md         # Cụm 3 (5 lớp / 5 bảng, Phụ lục Cụm 3)
        ├── cum-4-don-tu-phe-duyet-phep.md       # Cụm 4 (5 lớp / 5 bảng, Phụ lục Cụm 4)
        ├── cum-5-tien-luong-lenh-chi.md         # Cụm 5 (7 lớp / 7 bảng, Phụ lục Cụm 5)
        ├── cum-6-quy-che-tro-ly-ao.md           # Cụm 6 (5 lớp / 5 bảng, Phụ lục Cụm 6)
        └── cum-7-cau-hinh-kiem-toan.md          # Cụm 7 (2 lớp / 2 bảng, Phụ lục Cụm 7)
```

## Mục lục & Tiến độ Chương II

| Mục | Nội dung | Tài liệu & Biểu đồ liên kết | Trạng thái |
| :---: | :--- | :--- | :---: |
| **2.1** | Phân tích hệ thống (Yêu cầu, Tác nhân, Biểu đồ Use Case tổng quát & chi tiết, 14 bảng đặc tả) | [muc-2-1-phan-tich-usecase.md](muc-2-1-phan-tich-usecase.md), [Hình 2.1 – 2.8](../diagrams/usecase/README.md) | Hoàn thành (đã audit) |
| **2.2** | Thiết kế hệ thống (Tổng hợp 39 lớp & 39 bảng MySQL 8 qua 7 cụm) | [muc-2-2-thiet-ke-he-thong.md](muc-2-2-thiet-ke-he-thong.md), [dan-y-muc-2-2.md](muc-2-2-thiet-ke-he-thong/dan-y-muc-2-2.md), [Cụm 1](muc-2-2-thiet-ke-he-thong/thiet-ke-cum/cum-1-to-chuc-nhan-su-phan-quyen.md)–[Cụm 7](muc-2-2-thiet-ke-he-thong/thiet-ke-cum/cum-7-cau-hinh-kiem-toan.md), [Biểu đồ lớp](../diagrams/class/README.md), [Lược đồ ERD](../diagrams/erd/README.md) | Hoàn thành (đã audit 7/7 cụm) |
| **2.3** | Thiết kế phân hệ Nhận diện khuôn mặt & Chống giả mạo | [muc-2-3-thiet-ke-nhan-dien-khuon-mat.md](muc-2-3-thiet-ke-nhan-dien-khuon-mat.md), [Hình 2.11 – 2.12](../diagrams/face-ai/README.md) | Hoàn thành (đã audit) |
| **2.4** | Thiết kế Trợ lý ảo nhân sự & quy chế | [muc-2-4-thiet-ke-tro-ly-ao-chatbot.md](muc-2-4-thiet-ke-tro-ly-ao-chatbot.md), [Hình 2.13 – 2.14](../diagrams/chatbot/README.md) | Hoàn thành (đã audit) |
