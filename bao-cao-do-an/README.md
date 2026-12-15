# Hồ sơ Báo cáo Đồ án Tốt nghiệp

Thư mục này tập hợp toàn bộ tài liệu phục vụ việc biên soạn báo cáo Đồ án tốt nghiệp theo mẫu chuẩn Học viện Công nghệ Bưu chính Viễn thông – Khoa Công nghệ thông tin 1 (`mẫu bc.pdf`), được phân chia rõ ràng theo **5 Chương** và **3 nhóm biểu đồ PlantUML**.

## Cấu trúc thư mục theo Chương

```text
bao-cao-do-an/
├── README.md                                                     # Tổng quan và theo dõi tiến độ biên soạn
├── dan-y-bao-cao.md                                              # Dàn ý chi tiết 5 chương đã chốt
├── chuong-1-tong-quan/
│   └── README.md                                                 # Khung nội dung Chương I
├── chuong-2-phan-tich-thiet-ke/
│   ├── README.md                                                 # Tổng quan Chương II & danh mục mục nhỏ
│   ├── muc-2-1-phan-tich-usecase.md                              # Mục 2.1: Yêu cầu, 5 Tác nhân, UC & 14 bảng đặc tả
│   ├── muc-2-2-thiet-ke-he-thong.md                            # Mục 2.2 độc lập chuẩn PTIT: 39 lớp, 64 quan hệ, Hình 2.9–2.10, Bảng 2.15–2.53
│   └── muc-2-2-thiet-ke-he-thong/
│       ├── dan-y-muc-2-2.md                                      # Dàn ý chi tiết Mục 2.2 & lộ trình 7 cụm
│       └── thiet-ke-cum/                                         # Hồ sơ thiết kế chi tiết từng cụm phục vụ cho Mục 2.2
│           ├── cum-1-to-chuc-nhan-su-phan-quyen.md      # Phụ lục Cụm 1 (theo-cum/)
│           ├── cum-2-lich-ca-ngay-le.md                 # Phụ lục Cụm 2 (theo-cum/)
│           ├── cum-3-cham-cong-bang-cong.md             # Phụ lục Cụm 3 (theo-cum/)
│           ├── cum-4-don-tu-phe-duyet-phep.md           # Phụ lục Cụm 4 (theo-cum/)
│           ├── cum-5-tien-luong-lenh-chi.md             # Phụ lục Cụm 5 (theo-cum/)
│           ├── cum-6-quy-che-tro-ly-ao.md               # Phụ lục Cụm 6 (theo-cum/)
│           └── cum-7-cau-hinh-kiem-toan.md              # Phụ lục Cụm 7 (theo-cum/)
├── chuong-3-cong-nghe/
│   └── README.md                                                 # Khung nội dung Chương III
├── chuong-4-cai-dat-kiem-thu/
│   └── README.md                                                 # Khung nội dung Chương IV
├── chuong-5-danh-gia-ket-luan/
│   ├── README.md                                                 # Khung nội dung Chương V
│   └── chuong-5-danh-gia-ket-qua-va-huong-phat-trien.md          # Toàn văn Chương V (5.1 – 5.4 & Kết luận chương)
├── ket-luan.md                                                   # Phần Kết luận tổng kết toàn báo cáo
├── tai-lieu-tham-khao.md                                         # Danh mục Tài liệu tham khảo chuẩn IEEE (ưu tiên PTIT)
└── diagrams/
    ├── usecase/                                                  # Bộ 8 biểu đồ Use Case (Hình 2.1 – Hình 2.8)
    │   ├── README.md
    │   └── hinh-2-1...hinh-2-8*.puml
    ├── class/                                                    # Hình 2.9 tổng thể + 7 phụ lục theo-cum/
    │   ├── README.md
    │   ├── hinh-2-9-bieu-do-lop-tong-the.puml                    # Biểu đồ lớp hệ thống (39 lớp, 64 quan hệ)
    │   └── theo-cum/cum-1...cum-7*.puml
    └── erd/                                                      # Hình 2.10 tổng thể + 7 phụ lục theo-cum/
        ├── README.md
        ├── hinh-2-10-luoc-do-csdl-tong-the.puml                  # Lược đồ CSDL hệ thống (39 bảng, 83 FK)
        └── theo-cum/cum-1...cum-7*.puml
```

## Phạm vi kiến trúc phản ánh trong báo cáo

- **Mô hình tổ chức:** Một doanh nghiệp duy nhất có nhiều chi nhánh và cây phòng ban phân cấp.
- **Mô hình phân quyền (MDO-RBAC):** Kết hợp **4 vai trò cơ bản** (`ROLE_EMPLOYEE`, `ROLE_MANAGER`, `ROLE_EXECUTIVE`, `ROLE_ADMIN`) với **5 miền nhiệm vụ phòng ban** (`GENERAL`, `HR`, `PAYROLL`, `TECH`, `BUSINESS`) qua `departments.domain`, `domain_permissions` và `permission_grants` hiệu lực theo phạm vi (`SELF`, `DEPT_DIRECT`, `UNIT_TREE`, `ASSIGNED_BRANCH`, `COMPANY`).
- **Tinh gọn thiết kế CSDL (Mục 2.2):** Chuẩn hóa mô hình đối tượng và lược đồ dữ liệu từ 85 bảng cài đặt thực tế (91 migration Flyway) về **39 lớp / 39 bảng lõi** theo 7 cụm nghiệp vụ, giữ nguyên 100% chức năng của 14 Use Case; ghi nhận lộ trình tái cấu trúc thực tế (`IL-096`, `IL-121`) tại Chương V.
- **Công nghệ cốt lõi:**
  - Frontend: React 19, TypeScript, Vite 8, Ant Design 6, Tailwind CSS 4, Leaflet, Chart.js, STOMP/SockJS.
  - Core Backend: Java 21, Spring Boot 3.2.5, Spring Security (JWT), Spring Data JPA, Flyway, Apache POI, PDFBox, Springdoc OpenAPI 3.
  - AI Service: Python 3.10, Flask 3.0, Gunicorn, `dlib`, `face_recognition`, ONNX Runtime (`MiniFASNetV2`, `paraphrase-multilingual-MiniLM-L12-v2`), `scikit-learn` (Random Forest).
  - Dữ liệu & Hạ tầng: MySQL 8.0, MinIO, Docker & Docker Compose (5 container: `db`, `ai-service`, `minio`, `backend`, `frontend`).

## Tiến độ biên soạn

| Hạng mục | Trạng thái | Ghi chú |
| :--- | :---: | :--- |
| Tổ chức thư mục theo 5 Chương | Hoàn thành | Xem cấu trúc bên trên |
| Dàn ý chi tiết 5 chương | Hoàn thành | Xem [dan-y-bao-cao.md](dan-y-bao-cao.md) |
| Bộ 8 biểu đồ Use Case (`Hình 2.1 – 2.8`) | Hoàn thành (đã audit) | Xem [diagrams/usecase/README.md](diagrams/usecase/README.md) |
| Mục 2.1 & 14 bảng đặc tả Use Case | Hoàn thành (đã audit) | Xem [chuong-2-phan-tich-thiet-ke/muc-2-1-phan-tich-usecase.md](chuong-2-phan-tich-thiet-ke/muc-2-1-phan-tich-usecase.md) |
| Mục 2.2 Toàn văn & Sơ đồ tổng thể (`Hình 2.9–2.10`, `Bảng 2.15–2.53`) | Hoàn thành (đã audit) | Xem [muc-2-2-thiet-ke-he-thong.md](chuong-2-phan-tich-thiet-ke/muc-2-2-thiet-ke-he-thong.md), [dan-y-muc-2-2.md](chuong-2-phan-tich-thiet-ke/muc-2-2-thiet-ke-he-thong/dan-y-muc-2-2.md) |
| Mục 2.3 & 2.4 (AI Khuôn mặt & Trợ lý ảo) | Hoàn thành (đã audit) | Xem [muc-2-3-thiet-ke-nhan-dien-khuon-mat.md](chuong-2-phan-tich-thiet-ke/muc-2-3-thiet-ke-nhan-dien-khuon-mat.md), [muc-2-4-thiet-ke-tro-ly-ao-chatbot.md](chuong-2-phan-tich-thiet-ke/muc-2-4-thiet-ke-tro-ly-ao-chatbot.md) |
| Nội dung chi tiết Chương III | Hoàn thành (đã audit) | Xem [chuong-3-cong-nghe-su-dung.md](chuong-3-cong-nghe/chuong-3-cong-nghe-su-dung.md) |
| Nội dung chi tiết Chương V | Hoàn thành (đã audit) | Xem [chuong-5-danh-gia-ket-qua-va-huong-phat-trien.md](chuong-5-danh-gia-ket-luan/chuong-5-danh-gia-ket-qua-va-huong-phat-trien.md) |
| Phần Kết luận & Tài liệu tham khảo (IEEE) | Hoàn thành (đã audit) | Xem [ket-luan.md](ket-luan.md), [tai-lieu-tham-khao.md](tai-lieu-tham-khao.md) |
| Nội dung chi tiết Chương I, IV | Chưa thực hiện | Biên soạn cuốn chiếu từng chương |
