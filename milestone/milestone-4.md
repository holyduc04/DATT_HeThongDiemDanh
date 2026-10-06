# Milestone 4 — Cơ chế Snapshot Bảng Lương & Khóa Sổ Bất Biến (Immutable Payroll Lock)

## 1. Kiến trúc triển khai (Architecture)

Kiến trúc quản lý bảng lương được thiết kế theo nguyên tắc **Separation of Duties (SoD - Phân tách nhiệm vụ)** và **Audit Snapshot (Bản sao bất biến phục vụ kiểm toán)**:

```
[Chấm công hàng ngày] ──► [Kỳ lương DRAFT (Đang tính)] ──(Maker bấm Tính lại)──► Cập nhật on-the-fly
                                      │
                         (Checker bấm Khóa sổ kỳ lương)
                                      ▼
                       [Kỳ lương LOCKED (Bất biến)]
                                      │
            ┌─────────────────────────┴─────────────────────────┐
            ▼                                                   ▼
[payroll_periods: LOCKED]                         [payroll_snapshots: Bản sao đóng băng]
(Tổng quỹ lương, người khóa, thời gian)            (Lương net, ngày công, OT, phạt từng NV)
```

1. **Giai đoạn Dự thảo (DRAFT Phase):** Chuyên viên C&B (Maker) có thể tính toán lại nhiều lần dựa trên các bản ghi chấm công thực tế phát sinh trong tháng (`calculateMonthlyPayroll`).
2. **Giai đoạn Đóng băng & Niêm phong (LOCKED Phase):** Kế toán trưởng (Checker) thẩm định và bấm **"Khóa sổ kỳ lương"**. Hệ thống chụp lại toàn bộ dữ liệu (Snapshot) và lưu trữ bất biến vào bảng `payroll_snapshots`.
3. **Bảo vệ Bất biến (Immutability Guarantee):** Khi kỳ lương đã chuyển sang trạng thái `LOCKED`, mọi thao tác tính toán lại đều bị khóa. Mọi truy vấn về sau (kể cả 10 năm sau) đều đọc trực tiếp từ bản chụp snapshot, bảo đảm không bị ảnh hưởng nếu các bản ghi chấm công quá khứ bị chỉnh sửa.

---

## 2. Các thành phần bên trong kiến trúc (Components Breakdown)

### A. Cơ sở dữ liệu (Database Schema - Migration `V13`)
- `payroll_periods`: Quản lý vòng đời kỳ lương theo Tenant (`id`, `tenant_id`, `month`, `year`, `status`, `total_employees`, `total_fund`, `total_penalty`, `locked_by_user_id`, `locked_by_name`, `locked_at`). Ràng buộc duy nhất `UNIQUE (tenant_id, month, year)`.
- `payroll_snapshots`: Lưu trữ bản sao bất biến của từng nhân viên (`id`, `period_id`, `tenant_id`, `user_id`, `employee_code`, `full_name`, `department`, `base_salary`, `standard_days`, `paid_days`, `late_days`, `early_leave_days`, `absent_days`, `total_ot_hours`, `ot_salary`, `daily_rate`, `penalty_amount`, `actual_salary`, `final_salary`, `snapshot_metadata`).

### B. Tầng Backend (`core-backend`)
- `PayrollPeriod` & `PayrollSnapshot`: JPA Entities đại diện cho kỳ lương và dữ liệu snapshot.
- `PayrollPeriodRepository` & `PayrollSnapshotRepository`: Tầng truy xuất dữ liệu cô lập theo `tenant_id`.
- `ReportService`: 
  - `getPayrollPeriodDetails(month, year, tenantId, visibleUserIds)`: Nếu kỳ lương đã `LOCKED` thì đọc trực tiếp từ `payroll_snapshots`; nếu `DRAFT` thì tính toán động từ bảng `attendances`.
  - `lockPayrollPeriod(month, year, tenantId, lockedBy)`: Thực hiện đóng băng kỳ lương và tạo các snapshot bất biến trong một Transaction duy nhất (`@Transactional`).
- `ReportController`: Cung cấp API `GET /api/v1/reports/payroll` và `POST /api/v1/reports/payroll/lock` (bảo vệ bởi `@PreAuthorize("hasAnyAuthority('payroll:lock', 'ROLE_EXECUTIVE')")`).

### C. Tầng Giao diện (`frontend`)
- [`Payroll.jsx`](file:///D:/DATN/DATT_HeThongDiemDanh/frontend/src/pages/admin/Payroll.jsx): 
  - Hiển thị Badge trạng thái kỳ lương trực quan: **BẢN NHÁP (ĐANG TÍNH)** (Màu cam) vs **ĐÃ KHÓA SỔ BẤT BIẾN** (Màu xanh).
  - Phân tách quyền hạn Maker / Checker: Ẩn nút "Tính toán lại" khi kỳ lương đã khóa; chỉ Checker mới bấm được nút "Khóa sổ kỳ lương".
  - Hiển thị thông tin kiểm toán: Người khóa sổ và thời điểm khóa sổ.

---

## 3. Nhiệm vụ xử lý của từng thành phần (Responsibilities)

| Thành phần | Nhiệm vụ cụ thể |
| :--- | :--- |
| **`Flyway V13`** | Tạo bảng `payroll_periods` và `payroll_snapshots`, thiết lập foreign key và unique constraints. |
| **`ReportService.lockPayrollPeriod()`** | Tính toán tổng hợp lương tháng của toàn bộ nhân sự, lưu bản ghi kỳ lương `LOCKED`, sao lưu từng dòng lương vào `payroll_snapshots`. |
| **`ReportService.getPayrollPeriodDetails()`** | Quyết định nguồn đọc dữ liệu (Snapshot đóng băng hay Chấm công động). |
| **`ReportController`** | Kiểm soát quyền truy cập RBAC (`payroll:calculate` cho Maker, `payroll:lock` cho Checker). |
| **`reportApi.js` & `Payroll.jsx`** | Tương tác giao diện, gọi API khóa sổ và cập nhật tức thời trạng thái bảng lương. |

---

## 4. Lý do thiết kế & Cơ sở kỹ thuật (Why & Rationale)

1. **Tuân thủ Chuẩn mực Kế toán & Kiểm toán (GAAP / IFRS Compliance):**
   - Bảng lương sau khi đã chi trả không bao giờ được phép thay đổi số liệu. Nếu tính động trực tiếp từ bảng chấm công, việc giải trình bổ sung ngày công tháng trước sẽ làm sai lệch báo cáo tài chính đã nộp.
2. **Nguyên tắc Phân tách Trách nhiệm (Separation of Duties - SoD):**
   - Chuyên viên C&B (Maker) chỉ có quyền lập và tính toán, không thể tự mình khóa sổ hoặc chốt quỹ lương.
   - Kế toán trưởng (Checker) thẩm định và có độc quyền thực hiện khóa sổ.
3. **Tối ưu hóa Hiệu năng Truy vấn (Performance Optimization):**
   - Đối với các tháng đã qua trong lịch sử, hệ thống chỉ cần đọc 1 lần từ bảng `payroll_snapshots` (truy vấn theo `period_id`) thay vì phải quét hàng nghìn bản ghi `attendances` và tính toán lại toán học phức tạp.

---

## 5. Sơ đồ tuần tự luồng triển khai (Sequence Diagram)

```mermaid
sequenceDiagram
    autonumber
    actor Maker as Chuyên viên C&B (Maker)
    actor Checker as Kế toán trưởng (Checker)
    participant FE as Frontend (Payroll.jsx)
    participant Ctrl as ReportController
    participant Svc as ReportService
    participant DB as MySQL Database

    Note over Maker, DB: 1. GIAI ĐOẠN TÍNH TOÁN DỰ THẢO (DRAFT)
    Maker->>FE: Chọn Tháng 10/2026, bấm "Tính toán lại"
    FE->>Ctrl: GET /api/v1/reports/payroll?month=10&year=2026
    Ctrl->>Svc: getPayrollPeriodDetails(10, 2026, tenantId, visibleUserIds)
    Svc->>DB: Kiểm tra payroll_periods -> Chưa khóa (DRAFT)
    Svc->>DB: Quét bảng attendances tính toán số công & lương
    Svc-->>FE: Trả về danh sách lương + Status: DRAFT
    FE-->>Maker: Hiển thị Badge "BẢN NHÁP (ĐANG TÍNH)"

    Note over Checker, DB: 2. GIAI ĐOẠN KHÓA SỔ BẤT BIẾN (LOCKED)
    Checker->>FE: Xem xét số liệu, bấm "Khóa sổ kỳ lương"
    FE->>Ctrl: POST /api/v1/reports/payroll/lock?month=10&year=2026
    Ctrl->>Ctrl: Kiểm tra quyền: hasAuthority('payroll:lock') -> OK
    Ctrl->>Svc: lockPayrollPeriod(10, 2026, tenantId, currentUser)
    Svc->>DB: Lưu payroll_periods (status: LOCKED, locked_by, locked_at)
    Svc->>DB: Sao lưu toàn bộ chi tiết lương vào payroll_snapshots
    Svc-->>Ctrl: Trả về Period đã khóa thành công
    Ctrl-->>FE: 200 OK
    FE-->>Checker: Đổi Badge thành "ĐÃ KHÓA SỔ BẤT BIẾN", Ẩn nút "Tính toán lại"
```
