# Nghiên cứu đối chiếu các mô hình Chấm công – Ngoại lệ lịch – Tính lương

Tài liệu đối chiếu cách các hệ thống HRMS/ERP phổ biến tổ chức kiến trúc phân tầng giữa **Lịch làm việc / Ngoại lệ**, **Chấm công & Đơn từ**, **Tổng hợp công** và **Tính lương** để làm cơ sở thiết kế cho `DATT_HeThongDiemDanh` (liên quan `IL-131`).

---

## 1. Mô hình Odoo HR: Kiến trúc **Work Entries (`hr_work_entry`)**

Nguồn chính thức: Tài liệu Odoo (`odoo.com` — các module `resource`, `hr_attendance`, `hr_holidays`, `hr_work_entry`, `hr_payroll`).

### Luồng dữ liệu 1 chiều
```text
Resource Calendar (ca chuẩn & ngày lễ toàn công ty)
  + Time Off / Leaves (hr.leave — đơn nghỉ đã duyệt)
  + Attendance (hr.attendance — check-in / check-out thực tế)
        │
        ▼
  Work Entries (hr_work_entry)   ◄── TẦNG ĐỆM CHUẨN HÓA DUY NHẤT
        │  • Phát hiện & gắn cờ Conflicts (VD: vừa chấm công vừa có đơn nghỉ)
        │  • Cho phép "Regenerate Work Entries" khi sửa đơn/lịch
        ▼
  Payroll (hr_payroll)           ◄── Chỉ đọc Worked Days từ Work Entries để tính phiếu lương
```

### Cơ chế cốt lõi
1. **`resource.calendar` & `resource.calendar.leaves`**: Lưu lịch làm việc chuẩn theo hợp đồng và các ngày nghỉ/lễ cấp công ty.
2. **Mọi sự kiện thời gian đều quy về `hr.work.entry.type`**:
   - Mỗi loại Work Entry (Công thường, Nghỉ phép hưởng lương 100%, Nghỉ không lương 0%, Nghỉ lễ, Nghỉ ốm, Tăng ca...) mang thuộc tính kế toán riêng (tỷ lệ hưởng lương, quy tắc làm tròn, có tính vào lương tháng hay không).
   - Loại nghỉ phép (`Time Off Types`) được hợp nhất trực tiếp với `Work Entry Types`.
3. **Phát hiện xung đột (Conflicts) & Tái tạo (Regenerate)**:
   - Mọi chồng lấn (VD: chấm công trùng ngày đã duyệt nghỉ phép, lịch ca chồng chéo) được gom và xử lý **tại tầng Work Entries**, tuyệt đối không đẩy xuống tầng Payroll.
   - Khi có thay đổi dữ liệu gốc (duyệt đơn muộn, bổ sung ngày lễ, sửa giờ check-out), quản lý chạy **Regenerate Work Entries** cho khoảng ngày tương ứng để đồng bộ lại sạch sẽ trước khi chạy lương.
4. **`hr_payroll` thuần toán học**: Chỉ chuyển đổi các dòng Work Entries đã sạch thành bảng `Worked Days` trên phiếu lương.

---

## 2. Mô hình Frappe HRMS / ERPNext: **Shift Type + Holiday List → Auto Attendance → Salary Slip**

Nguồn chính thức: Tài liệu Frappe HRMS (`frappe.io` — `Holiday List`, `Shift Type`, `Auto Attendance`, `Salary Slip`).

### Luồng dữ liệu 1 chiều
```text
Holiday List (ngày nghỉ tuần + ngày lễ) + Shift Type (khung giờ ca, grace period, ngưỡng nửa ngày/vắng)
        │
        ▼
Employee Checkin (log thô) ──► Auto Attendance Job ──► Attendance (Present / Half Day / Late / Early / Absent)
                                                            + Leave Application (LWP / Paid Leave)
        │
        ▼
Salary Slip (Payroll Entry): tính Payment Days dựa trên Attendance / Leave + Holiday List
```

### Cơ chế cốt lõi
1. **Tách rõ `Employee Checkin` (log thô) và `Attendance` (bản ghi công ngày)**: Job `Auto Attendance` gom log vào/ra theo `Shift Type` để kết luận trạng thái ngày (`Present`, `Half Day`, `Late Entry`, `Early Exit`, `Absent`), đồng thời bỏ qua các ngày nằm trong `Holiday List`.
2. **`Holiday List Assignment` có lịch sử**: Gán danh sách ngày lễ theo công ty hoặc theo từng nhân viên/ca có hiệu lực thời gian để giữ đúng lịch sử khi đối soát lương cũ.
3. **Tính `Payment Days` tách biệt khỏi cấu trúc lương**: `Salary Structure` đánh dấu các thành phần `Depends on Payment Days`; `Salary Slip` chỉ cần biết tổng `payment_days / total_working_days` để nhân tỷ lệ.

---

## 3. Điểm bổ sung từ chuẩn Enterprise (SAP HCM Time Management)

Trong các hệ thống enterprise lớn (như SAP HCM Time Management), trường hợp **"về sớm lúc 15:00 trước ngày lễ / vào muộn do mưa bão vẫn hưởng nguyên lương"** được mô hình hóa bằng khái niệm **Daily Work Schedule Variant (Biến thể ca theo ngày)** kết hợp **Day Type**:
- Ca gốc (`08:00–17:00`) không bị sửa trực tiếp (để bảo toàn lịch sử).
- Khi có quy tắc ngoại lệ ngày đặc biệt (VD: chiều 24/12 nghỉ lúc 15:00), hệ thống áp **biến thể khung giờ hiệu lực** (`08:00–15:00`) cho riêng ngày đó; tầng đánh giá công (Time Evaluation) tự bù phần giờ công ty cho nghỉ (`excused_minutes`) vào công hưởng lương (`paid_hours`) để tầng Payroll không bị trừ lương và không gắn vi phạm về sớm.

---

## 4. Đối chiếu với `DATT_HeThongDiemDanh` và kết luận thiết kế

| Thành phần trong Odoo / Frappe | Tương đương trong `DATT_HeThongDiemDanh` | Đánh giá hiện trạng |
|---|---|---|
| `resource.calendar` + `Holiday List` | `shifts` + `calendar_exceptions` + `WorkingDayService` | Đã có nền tốt, **thiếu loại `ADJUSTED_HOURS`** (biến thể khung giờ theo ngày) và consumer đọc chưa đồng nhất (`ReportController`, `ReportService`, `AttendanceScheduler`). |
| `hr.attendance` + `hr.leave` | `attendances` + `employee_requests` (`LEAVE`, `OVERTIME`, `CORRECTION`) | Đã tách rõ từng loại đơn; cần đồng bộ hoàn phép cho cả `COMPENSATORY_OFF` và dùng khung giờ hiệu lực khi check-in/out & duyệt giải trình. |
| **`hr_work_entry` (tầng đệm công ngày)** | **`timesheet_daily_lines` + `timesheet_overtime_segments`** (`TimesheetDraftService`, `DailyTimesheetSnapshotService`) | **Kiến trúc hiện tại đã đi đúng hướng Odoo Work Entries!** Chỉ cần gom toàn bộ phân xử chồng lấn (Precedence + `ADJUSTED_HOURS` + `excusedMinutes`) vào đúng tầng này. |
| **`hr_payroll` (tầng tính lương)** | **`PayrollWorkflowService`** | Đã tách sạch khỏi chấm công/đơn từ — chỉ đọc `standardHours`, `paidHours`, `overtimeSegments`, `nominalWorkdays`. **Không cần sửa công thức lương** khi mở rộng ngoại lệ ở Tầng 1 & Tầng 3. |
| **Thông báo → Tầng 1** | `PolicyService` + `EmployeePolicies.jsx` | Đang thiếu bước **Phân tích → Preview tác động → Xác nhận** thống nhất và đồng bộ 2 chiều với ca tự sinh (`user_shift_schedules`). |

### Nguyên tắc kiến trúc rút ra
1. **Giữ vững mô hình 4+1 tầng kiểu Odoo Work Entries**: Thông báo chỉ cập nhật **Tầng 1 (Lịch/Ngoại lệ/Cấu hình)** sau khi người dùng xác nhận Preview; mọi chồng lấn với đơn từ/chấm công giải quyết duy nhất ở **Tầng 3 (`TimesheetDraftService` / `DailyTimesheetSnapshotService`)**; **Tầng 4 (`PayrollWorkflowService`)** giữ thuần toán học.
2. **Bổ sung `ADJUSTED_HOURS` trên `calendar_exceptions`** (tương đương Daily Work Schedule Variant) để xử lý triệt để các thông báo về sớm/vào muộn hưởng nguyên lương mà không sửa `shifts` gốc.
3. **Không bao giờ tự ghi ngầm `PUBLIC_HOLIDAY`**: Máy chỉ đề xuất + hiển thị `sourceSnippet` và dự báo tác động; người dùng duyệt/chỉnh sửa/nhập tay rồi xác nhận Lưu mới ghi DB.
