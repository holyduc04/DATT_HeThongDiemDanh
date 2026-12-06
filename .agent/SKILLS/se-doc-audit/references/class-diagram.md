# Checklist audit Class Diagram

## 1. Phân biệt biểu đồ lớp phân tích và thiết kế
- **CD-A1 Lớp phân tích (Domain Model/Entity Diagram):** Chỉ các thực thể nghiệp vụ (Employee, Department, Shift, Timesheet, Payroll, LeaveRequest), thuộc tính chính và quan hệ; chưa nhồi hàm kỹ thuật.
- **CD-A2 Lớp thiết kế chi tiết:** Đủ các thành phần: Boundary, Service/Control, Entity và DTO/Model.

## 2. Thuộc tính, phương thức, bao đóng
- **CD-B1 Visibility:** Thuộc tính `private (-)` hoặc `protected (#)`; phương thức nghiệp vụ công khai `public (+)`.
- **CD-B2 Định kiểu chặt:** Mọi thuộc tính và tham số có kiểu rõ (String, Integer, BigDecimal/Double, DateTime, Enum, Boolean); hàm có kiểu trả về cụ thể (`+ verifyFace(img: Byte[]): Boolean`, `+ getLeaveQuota(empId: String): Integer`).

## 3. Quan hệ giữa các lớp
- **CD-C1 Association và multiplicity:** Ghi bội số hai đầu (`1..1`, `1..*`, `0..*`). Tránh n-n trực tiếp; bẻ qua lớp trung gian (Employee và Shift qua ScheduleAssignment).
- **CD-C2 Composition (◆) vs Aggregation (◇):**
  - Composition: con không tồn tại độc lập khi cha bị xóa (Payroll sở hữu PayrollItem).
  - Aggregation: con vẫn tồn tại khi cha bị hủy (Phòng ban chứa Nhân viên).
- **CD-C3 Dependency (`..>`):** Giữa Service và DTO/Entity khi Service chỉ nhận làm tham số hoặc trả về tạm thời.

## Tự động hóa
`scripts/check_consistency.py` kiểm tra được CD-B1 và CD-B2 (thuộc tính public, thiếu kiểu) trên Mermaid `classDiagram`. Multiplicity, n-n, composition/aggregation cần đọc thủ công.
