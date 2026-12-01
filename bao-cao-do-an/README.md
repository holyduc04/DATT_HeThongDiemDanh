# Hồ sơ Báo cáo Đồ án Tốt nghiệp

Thư mục này tập hợp toàn bộ tài liệu phục vụ việc biên soạn báo cáo Đồ án tốt nghiệp theo mẫu chuẩn Học viện Công nghệ Bưu chính Viễn thông – Khoa Công nghệ thông tin 1 (`mẫu bc.pdf`), bám sát kiến trúc và mã nguồn hiện hành của hệ thống.

## Cấu trúc thư mục

```text
bao-cao-do-an/
├── README.md                              # Tổng quan và theo dõi tiến độ biên soạn
├── dan-y-bao-cao.md                       # Dàn ý chi tiết 5 chương đã chốt
├── chuong-2-muc-2-1-phan-tich-usecase.md  # Nội dung Mục 2.1 (Yêu cầu, Tác nhân, Use Case & 14 bảng kịch bản)
└── diagrams/
    └── usecase/                           # Bộ 10 biểu đồ Use Case (PlantUML)
        ├── README.md                      # Bảng tác nhân, danh mục hình & hướng dẫn xuất ảnh
        ├── hinh-2-1-usecase-tong-quat.puml
        ├── hinh-2-2-dang-nhap-tai-khoan.puml
        ├── hinh-2-3-diem-danh-khuon-mat.puml
        ├── hinh-2-4-don-tu-lich-ca-nhan.puml
        ├── hinh-2-5-ho-so-thu-nhap-ca-nhan.puml
        ├── hinh-2-6-tro-ly-chatbot.puml
        ├── hinh-2-7-quan-ly-nhan-su-phong-ban.puml
        ├── hinh-2-8-tien-luong-lenh-chi.puml
        ├── hinh-2-9-dieu-hanh-phe-duyet.puml
        └── hinh-2-10-quan-tri-he-thong.puml
```

## Phạm vi kiến trúc phản ánh trong báo cáo

- **Mô hình tổ chức:** Một doanh nghiệp duy nhất có nhiều chi nhánh và cây phòng ban phân cấp.
- **Mô hình phân quyền (MDO-RBAC):** Kết hợp **4 vai trò cơ bản** (`ROLE_EMPLOYEE` / `ROLE_INTERN` trên UI, `ROLE_MANAGER`, `ROLE_DIRECTOR`, `ROLE_ADMIN`) với **5 miền nhiệm vụ phòng ban** (`GENERAL`, `HR`, `PAYROLL`, `TECH`, `BUSINESS`) qua `departments.domain`, `domain_permissions` và `permission_grants` hiệu lực theo phạm vi (`SELF`, `DEPT_DIRECT`, `UNIT_TREE`, toàn doanh nghiệp).
- **Công nghệ cốt lõi:**
  - Frontend: React 19, TypeScript, Vite 8, Ant Design 6, Tailwind CSS 4, Leaflet, Chart.js, STOMP/SockJS.
  - Core Backend: Java 21, Spring Boot 3.2.5, Spring Security (JWT), Spring Data JPA, Flyway, Apache POI, PDFBox, Springdoc OpenAPI 3.
  - AI Service: Python 3.10, Flask 3.0, Gunicorn, `dlib`, `face_recognition`, ONNX Runtime (`MiniFASNetV2`, `paraphrase-multilingual-MiniLM-L12-v2`), `scikit-learn` (Random Forest).
  - Dữ liệu & Hạ tầng: MySQL 8.0, MinIO, Docker & Docker Compose (5 container: `db`, `ai-service`, `minio`, `backend`, `frontend`).

## Tiến độ biên soạn

| Hạng mục | Trạng thái | Ghi chú |
| :--- | :---: | :--- |
| Dàn ý chi tiết 5 chương | Hoàn thành | Xem [dan-y-bao-cao.md](dan-y-bao-cao.md) |
| Bộ 10 biểu đồ Use Case (`Hình 2.1 – 2.10`) | Hoàn thành | Xem [diagrams/usecase/README.md](diagrams/usecase/README.md) |
| Mục 2.1 & 14 bảng kịch bản Use Case | Hoàn thành | Xem [chuong-2-muc-2-1-phan-tich-usecase.md](chuong-2-muc-2-1-phan-tich-usecase.md) |
| Biểu đồ lớp & Lược đồ CSDL (ERD) | Chưa thực hiện | Mục 2.2 Chương II |
| Nội dung chi tiết Chương I – V | Chưa thực hiện | Biên soạn cuốn chiếu từng chương |
