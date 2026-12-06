# Nhất quán chéo (Cross-artifact traceability)

Phần quan trọng nhất khi chấm phản biện: không có đứt gãy hay mâu thuẫn giữa các mô hình.

```
Use Case Scenario → Sequence Diagram → Class Diagram
 (hiện thực hóa qua      (ánh xạ thông điệp/hàm
  luồng thời gian)        vào các lớp đối tượng)
```

- **XA-1 Use Case ↔ Sequence:** Mỗi UC chính có ít nhất 1 sequence cho kịch bản chuẩn (normal flow). UC có `<<include>>`/`<<extend>>` phải xuất hiện thành thông điệp gọi sang đối tượng xử lý phụ, hoặc nằm trong khối `opt`/`alt`.
- **XA-2 Sequence ↔ Class:** Mọi lifeline trong sequence tồn tại trong class diagram. Mọi message `messageName()` phải là phương thức `public` nằm đúng lớp nhận trong class diagram.
- **XA-3 Kịch bản ↔ Entity:** Mọi dữ liệu người dùng nhập hoặc hệ thống xuất trong kịch bản UC tìm được thuộc tính lưu trữ tương ứng trong các lớp Entity.
- **XA-4 FR ↔ UC ↔ Test:** Mỗi yêu cầu chức năng có UC; mỗi UC chính có test case phủ luồng chính, thay thế, ngoại lệ.
- **XA-5 Thuật ngữ và mã định danh:** Thuật ngữ nhất quán toàn bộ (không lúc "khách hàng" lúc "người dùng"); mã FR/UC/SD/TC không trùng.

## Bảng truy vết mẫu

| FR | UC | Sequence | Class | Test |
|---|---|---|---|---|
| FR-01 | UC-03 | SD-03 | OrderService | TC-03.1-3 |

Ô trống = phát hiện audit.

## Gợi ý mức độ nghiêm trọng

- **Nghiêm trọng:** UC-A3, UC-B3, UC-C3 (sai bản chất mô hình), SD-A2 (vi phạm kiến trúc), XA-1/2/3 (đứt gãy giữa các tài liệu), CD-C1 khi để n-n trực tiếp.
- **Trung bình:** UC-A1, UC-A2, UC-B1/B2, UC-C1/C2, UC-D1, SD-A1, SD-B3, CD-A1/A2, CD-C2, XA-4.
- **Nhẹ:** UC-D2, SD-B1, SD-B2, CD-B1, CD-B2, CD-C3, XA-5.
- **Gợi ý:** cải thiện không bắt buộc.

Điều chỉnh theo ngữ cảnh: lỗi nhẹ lặp lại khắp tài liệu có thể nâng lên trung bình.
