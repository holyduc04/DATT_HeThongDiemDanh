# HỒ SƠ THIẾT KẾ KIẾN TRÚC DOANH NGHIỆP: ĐA CHI NHÁNH, ĐA PHÒNG BAN & ĐỘNG CƠ TÍNH LƯƠNG PHÂN TẦNG
## (ENTERPRISE MULTI-BRANCH, MULTI-DEPARTMENT RBAC/ABAC & HIERARCHICAL PAYROLL ENGINE)

> **Mã tài liệu:** `ARCH-ENTERPRISE-MB-MD-PAYROLL-01`  
> **Dự án:** Hệ thống Quản lý Ca làm việc, Chấm công Sinh trắc học & Tính lương Doanh nghiệp  
> **Trạng thái:** Thiết kế kiến trúc đề xuất (Approved Design Specification)  
> **Tác giả:** Đội ngũ Kiến trúc sư Hệ thống & Kiểm toán Liêm chính  

---

## MỤC LỤC

1. [Tổng Quan & Động Lực Thiết Kế](#1-tổng-quan--động-lực-thiết-kế)
2. [Kiến Trúc Phân Quyền Hạt Mịn & Phân Vùng Dữ Liệu (Hybrid RBAC + ABAC)](#2-kiến-trúc-phân-quyền-hạt-mịn--phân-vùng-dữ-liệu-hybrid-rbac--abac)
   - 2.1. Không gian Quyền hạn 3 Chiều
   - 2.2. Ma trận Vai trò & Danh mục Quyền hạn (Permissions)
   - 2.3. Cơ chế Lọc Dữ liệu Ngữ cảnh Tự động (Contextual Data Scoping)
3. [Mô Hình Dữ Liệu Thực Thể Mở Rộng (Database Schema Design)](#3-mô-hình-dữ-liệu-thực-thể-mở-rộng-database-schema-design)
   - 3.1. Danh mục các Bảng mới & Mở rộng
   - 3.2. Sơ đồ Quan hệ Thực thể Chi tiết (Mermaid ERD)
4. [Phân Hệ Tính Lương Phân Tầng Doanh Nghiệp (Enterprise Hierarchical Payroll Engine)](#4-phân-hệ-tính-lương-phân-tầng-doanh-nghiệp-enterprise-hierarchical-payroll-engine)
   - 4.1. Hạch toán Trung tâm Chi phí (Cost Center Allocation)
   - 4.2. Đa Công thức Lương theo Khối Nghiệp vụ (Payroll Strategy Patterns)
   - 4.3. Tuân thủ Lương Tối thiểu Vùng & Pháp lý Địa phương
   - 4.4. Cơ chế Bù trừ Kỳ trước (Retro-pay) Liên Chi nhánh & Phòng ban
5. [Cây Mã Băm Bất Biến Merkle Tree 4 Cấp & Kiểm Toán Liêm Chính](#5-cây-mã-băm-bất-biến-merkle-tree-4-cấp--kiểm-toán-liêm-chính)
   - 5.1. Cấu trúc Cây Merkle Hash 4 Tầng
   - 5.2. Thuật toán Đối soát & Phát hiện Xâm nhập (Tamper Detection)
6. [Quy Trình Nghiệp Vụ & Sơ Đồ Tuần Tự (Sequence Diagrams)](#6-quy-trình-nghiệp-vụ--sơ-đồ-tuần-tự-sequence-diagrams)
   - 6.1. Luồng Kiểm tra Quyền và Phạm vi Dữ liệu
   - 6.2. Luồng Phê duyệt và Chốt Sổ Bảng Lương 3 Cấp
7. [Bảo Mật, Phân Tách Trách Nhiệm & Hiệu Năng](#7-bảo-mật-phân-tách-trách-nhiệm--hiệu-năng)
8. [Lộ Trình Triển Khai & Kế Hoạch Migration Dữ Liệu](#8-lộ-trình-triển-khai--kế-hoạch-migration-dữ-liệu)

---

## 1. TỔNG QUAN & ĐỘNG LỰC THIẾT KẾ

Khi doanh nghiệp mở rộng quy mô từ một địa điểm đơn lẻ sang mô hình tập đoàn đa chi nhánh (Hà Nội, Đà Nẵng, TP.HCM,...) với nhiều phòng ban chuyên môn độc lập (Kỹ thuật, Kinh doanh, Nhân sự, Kế toán, Vận hành sản xuất), kiến trúc hệ thống chấm công và tính lương phải đối mặt với các thách thức lớn:

1. **Thách thức Phân quyền (Authorization Challenge):** 
   - Mô hình RBAC truyền thống dựa trên Role tĩnh (`ROLE_ADMIN`, `ROLE_MANAGER`, `ROLE_EMPLOYEE`) nhanh chóng rơi vào bế tắc do hiện tượng **Bùng nổ vai trò (Role Explosion)**: khi phải quản lý các tổ hợp như Trưởng phòng IT Hà Nội, Kế toán Chi nhánh Đà Nẵng, HR Chi nhánh HCM...
   - Cần một mô hình phân quyền hạt mịn (Fine-Grained) tách bạch giữa **Hành động (Action)** và **Phạm vi Dữ liệu (Data Scope)**.
2. **Thách thức Tính Lương Doanh nghiệp (Payroll Complexity):**
   - Không thể áp dụng một công thức lương cào bằng: Khối Kỹ thuật hưởng lương thời gian + OT; Khối Kinh doanh hưởng lương cơ bản + hoa hồng doanh số (KPI/Commission); Khối Vận hành tính theo ca kíp (ca đêm phụ cấp 30%, ca gãy 2 lượt check-in/out).
   - Từng chi nhánh nằm trên các vùng kinh tế khác nhau (Vùng I, Vùng II...) có mức lương tối thiểu vùng và trần đóng bảo hiểm bắt buộc khác nhau theo luật định.
   - Nhu cầu hạch toán chi phí chuẩn xác về từng **Trung tâm Chi phí (Cost Center)** của từng phòng ban, giải quyết bài toán nhân viên đi công tác chấm công chéo cơ sở.
   - Cần chu kỳ chốt lương phân tán (Decoupled Cycles): Chi nhánh hoàn thành trước được đóng sổ trước mà không phụ thuộc vào chi nhánh đang vướng giải trình.

---

## 2. KIẾN TRÚC PHÂN QUYỀN HẠT MỊN & PHÂN VÙNG DỮ LIỆU (HYBRID RBAC + ABAC)

### 2.1. Không gian Quyền hạn 3 Chiều (3-Dimensional Authorization Matrix)

Hệ thống kết hợp sức mạnh của **RBAC** (Ai làm được hành động gì) và **ABAC** (Hành động đó có hiệu lực trên tập dữ liệu nào):

$$\text{Quyền Được Phép} = \text{Action (Permission)} \times \text{Organizational Entity (Branch } \times \text{ Dept)} \times \text{Scope Level}$$

```
                          ▲ [Trục 1: Functional Permission]
                          │ (Hành động: attendance:read, leave:approve, payroll:close...)
                          │
                          │        ┌────────────────────────┐
                          │       /  TỔ HỢP QUYỀN HẠN THỰC  /│
                          │      /    THI TRONG DOANH NGHIỆP/ │
                          │     └──────────────────────────┘  │
                          │                 │                 │
                          └─────────────────┼─────────────────► [Trục 2: Organizational Entity]
                                           /                    (Chi nhánh HN/ĐN/HCM x Phòng ban IT/HR/ACC)
                                          /
                                         /
                                        ▼ [Trục 3: Data Scope]
                                          (GLOBAL | BRANCH | DEPARTMENT | SELF)
```

- **`SCOPE_SELF`**: Chỉ tác động trên dữ liệu của chính mình (Nhân viên thông thường).
- **`SCOPE_DEPARTMENT`**: Tác động trên toàn bộ nhân viên thuộc cùng **Phòng ban** (Trưởng phòng/Team Lead).
- **`SCOPE_BRANCH`**: Tác động trên toàn bộ nhân sự và phòng ban thuộc **Chi nhánh** mình quản lý (Giám đốc chi nhánh, HR cơ sở).
- **`SCOPE_GLOBAL`**: Tác động toàn hệ thống xuyên suốt mọi chi nhánh (Ban Giám Đốc, Kế toán trưởng, Super Admin).

---

### 2.2. Ma trận Vai trò & Danh mục Quyền hạn (Permissions)

| Mã Quyền Hạn (Permission Code) | Nhóm Module | Quyền Hạn Chi Tiết | Ai Thường Nắm Giữ? |
|---|---|---|---|
| `attendance:view_self` | Điểm danh | Xem bảng công của chính mình | Mọi nhân viên |
| `attendance:view_dept` | Điểm danh | Xem bảng công nhân viên trong phòng ban | Trưởng phòng |
| `attendance:view_branch` | Điểm danh | Xem bảng công toàn chi nhánh | HR Chi nhánh, Giám đốc Chi nhánh |
| `attendance:modify` | Điểm danh | Điều chỉnh giờ công thủ công theo đơn giải trình | HR, Admin |
| `leave:create` | Đơn từ | Tạo đơn xin nghỉ phép, đổi ca, đi công tác | Mọi nhân viên |
| `leave:approve_level1` | Đơn từ | Duyệt đổi ca, giải trình công, nghỉ phép $\le 2$ ngày | Trưởng phòng |
| `leave:approve_level2` | Đơn từ | Duyệt công tác chéo chi nhánh, nghỉ phép dài hạn | Giám đốc Chi nhánh, Admin |
| `payroll:view_self` | Bảng lương | Xem phiếu lương (Payslip) cá nhân | Mọi nhân viên |
| `payroll:calculate_branch` | Bảng lương | Chạy tính toán lương tạm tính chi nhánh | Kế toán Chi nhánh |
| `payroll:approve_branch` | Bảng lương | Ký duyệt bảng lương chi nhánh | Giám đốc Chi nhánh |
| `payroll:finalize_global` | Bảng lương | Đóng băng vĩnh viễn bảng lương tập đoàn | Kế toán trưởng, CFO, CEO |
| `org:manage_dept` | Cơ cấu tổ chức | Quản lý thành viên phòng ban, bổ nhiệm tổ trưởng | Trưởng phòng, HR |
| `org:manage_branch` | Cơ cấu tổ chức | Cấu hình Geofence, dải IP, quản lý thiết bị cơ sở | Giám đốc Chi nhánh, Admin |
| `system:config` | Hệ thống | Phân quyền vai trò, quản lý tài khoản, xem Audit Log | Super Admin |

---

### 2.3. Cơ chế Lọc Dữ liệu Ngữ cảnh Tự động (Contextual Data Scoping)

Để ngăn chặn lỗ hổng bảo mật truy cập dữ liệu trái phép (IDOR) và loại bỏ việc viết lặp lại code kiểm tra trong từng Controller:
- Xây dựng **`DataScopeAspect`** trong Spring Boot.
- Khi người dùng gửi request `GET /api/v1/attendances`, Aspect tự động phát hiện Scope của người dùng từ Security Context và chèn điều kiện lọc vào câu lệnh SQL của JPA/Hibernate:
  - Nếu `SCOPE_DEPARTMENT` $\implies$ Tự động gắn `WHERE user.department_id = :deptId AND user.branch_id = :branchId`.
  - Nếu `SCOPE_BRANCH` $\implies$ Tự động gắn `WHERE user.branch_id = :branchId`.
  - Nếu `SCOPE_GLOBAL` $\implies$ Không áp bộ lọc, truy xuất toàn công ty.

---

## 3. MÔ HÌNH DỮ LIỆU THỰC THỂ MỞ RỘNG (DATABASE SCHEMA DESIGN)

### 3.1. Danh mục các Bảng mới & Mở rộng

1. **`departments` (Bảng mới - Quản trị Phòng ban):**
   - `id`: BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY.
   - `department_code`: VARCHAR(50) NOT NULL UNIQUE (ví dụ: `IT_DEV`, `FINANCE`, `SALES`, `HR`).
   - `department_name`: VARCHAR(255) NOT NULL.
   - `parent_id`: BIGINT UNSIGNED NULL (FK $\to$ `departments.id` để tạo cây phòng ban mẹ/con).
   - `head_user_id`: BIGINT UNSIGNED NULL (FK $\to$ `users.id` - Trưởng phòng).
   - `status`: VARCHAR(20) DEFAULT 'ACTIVE'.

2. **`roles` (Bảng mới - Quản trị Danh mục Vai trò):**
   - `id`: BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY.
   - `role_code`: VARCHAR(50) NOT NULL UNIQUE (ví dụ: `ROLE_HR_OFFICER`, `ROLE_DEPT_HEAD`, `ROLE_BRANCH_DIRECTOR`, `ROLE_ACCOUNTANT`).
   - `role_name`: VARCHAR(255) NOT NULL.
   - `is_system_role`: BOOLEAN DEFAULT FALSE.

3. **`permissions` (Bảng mới - Danh mục Quyền nguyên tử):**
   - `id`: BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY.
   - `permission_code`: VARCHAR(100) NOT NULL UNIQUE.
   - `module`: VARCHAR(50) NOT NULL (ví dụ: `ATTENDANCE`, `LEAVE`, `PAYROLL`, `ORG`).
   - `description`: VARCHAR(255).

4. **`role_permissions` (Bảng trung gian N:N):**
   - `role_id`: BIGINT UNSIGNED NOT NULL (FK $\to$ `roles.id` ON DELETE CASCADE).
   - `permission_id`: BIGINT UNSIGNED NOT NULL (FK $\to$ `permissions.id` ON DELETE CASCADE).
   - PRIMARY KEY `(role_id, permission_id)`.

5. **`user_roles` (Bảng gán vai trò kèm ngữ cảnh phạm vi):**
   - `id`: BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY.
   - `user_id`: BIGINT UNSIGNED NOT NULL (FK $\to$ `users.id` ON DELETE CASCADE).
   - `role_id`: BIGINT UNSIGNED NOT NULL (FK $\to$ `roles.id` ON DELETE RESTRICT).
   - `scope_type`: ENUM('GLOBAL', 'BRANCH', 'DEPARTMENT', 'SELF') NOT NULL.
   - `branch_id`: BIGINT UNSIGNED NULL (FK $\to$ `branches.id` ON DELETE SET NULL).
   - `department_id`: BIGINT UNSIGNED NULL (FK $\to$ `departments.id` ON DELETE SET NULL).
   - UNIQUE KEY `uk_user_role_scope (user_id, role_id, scope_type, branch_id, department_id)`.

6. **`cost_centers` (Bảng mới - Trung tâm Chi phí Lương & Ngân sách):**
   - `id`: BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY.
   - `center_code`: VARCHAR(50) NOT NULL UNIQUE.
   - `center_name`: VARCHAR(255) NOT NULL.
   - `branch_id`: BIGINT UNSIGNED NOT NULL (FK $\to$ `branches.id`).
   - `department_id`: BIGINT UNSIGNED NOT NULL (FK $\to$ `departments.id`).
   - `monthly_budget`: DECIMAL(15,2) DEFAULT 0.00.

7. **`salary_templates` (Bảng mới - Mẫu công thức tính lương phòng ban):**
   - `id`: BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY.
   - `template_name`: VARCHAR(255) NOT NULL.
   - `department_id`: BIGINT UNSIGNED NOT NULL (FK $\to$ `departments.id`).
   - `has_commission`: BOOLEAN DEFAULT FALSE.
   - `has_night_allowance`: BOOLEAN DEFAULT FALSE.
   - `overtime_cap_hours`: INT DEFAULT 40.

8. **`users` (Mở rộng):**
   - Bổ sung `department_id`: BIGINT UNSIGNED NULL (FK $\to$ `departments.id` ON DELETE RESTRICT).
   - Bổ sung `job_title`: VARCHAR(100) NULL.
   - Bổ sung Index B-Tree composite: `idx_user_branch_dept (branch_id, department_id)`.

9. **`payroll_periods` (Mở rộng):**
   - Bổ sung `branch_id`: BIGINT UNSIGNED NULL (FK $\to$ `branches.id` ON DELETE RESTRICT). Hỗ trợ chốt kỳ lương riêng theo từng Chi nhánh hoặc toàn công ty.
   - Bổ sung `approval_stage`: ENUM('OPEN', 'DEPT_CONFIRMED', 'BRANCH_APPROVED', 'FROZEN', 'AUDITED').

10. **`payroll_snapshots` (Mở rộng Snapshot Lịch sử Bất biến):**
    - Bổ sung `branch_id`: BIGINT UNSIGNED NOT NULL (lưu vết chi nhánh tại thời điểm chốt).
    - Bổ sung `department_id`: BIGINT UNSIGNED NOT NULL (lưu vết phòng ban tại thời điểm chốt).
    - Bổ sung `cost_center_code`: VARCHAR(50) NOT NULL.
    - Bổ sung các cấu phần thu nhập: `kpi_commission_amount`, `regional_minimum_wage`.

---

### 3.2. Sơ đồ Quan hệ Thực thể Chi tiết (Mermaid ERD)

```mermaid
erDiagram
    branches ||--o{ users : "nhân viên cơ sở"
    branches ||--o{ cost_centers : "thuộc chi nhánh"
    branches ||--o{ payroll_periods : "kỳ lương chi nhánh"
    
    departments ||--o{ users : "nhân viên phòng ban"
    departments ||--o{ departments : "phòng ban con (parent_id)"
    departments ||--o{ cost_centers : "thuộc phòng ban"
    departments ||--o{ salary_templates : "áp dụng mẫu lương"
    
    users ||--o{ user_roles : "được phân quyền"
    roles ||--o{ user_roles : "gán theo ngữ cảnh"
    
    roles ||--o{ role_permissions : "bao gồm quyền"
    permissions ||--o{ role_permissions : "thuộc về vai trò"
    
    users ||--o{ attendances : "chấm công"
    users ||--o{ payroll_snapshots : "nhận phiếu lương"
    
    payroll_periods ||--o{ payroll_snapshots : "chứa bảng lương chi tiết"
    cost_centers ||--o{ payroll_snapshots : "hạch toán chi phí"

    departments {
        bigint id PK
        varchar department_code UK
        varchar department_name
        bigint parent_id FK
        bigint head_user_id FK
    }

    roles {
        bigint id PK
        varchar role_code UK
        varchar role_name
        boolean is_system_role
    }

    permissions {
        bigint id PK
        varchar permission_code UK
        varchar module
        varchar description
    }

    user_roles {
        bigint id PK
        bigint user_id FK
        bigint role_id FK
        varchar scope_type
        bigint branch_id FK
        bigint department_id FK
    }

    cost_centers {
        bigint id PK
        varchar center_code UK
        bigint branch_id FK
        bigint department_id FK
        decimal monthly_budget
    }

    salary_templates {
        bigint id PK
        varchar template_name
        bigint department_id FK
        boolean has_commission
        boolean has_night_allowance
    }

    payroll_periods {
        bigint id PK
        varchar period_code UK
        bigint branch_id FK
        varchar approval_stage
        varchar status
        varchar period_root_hash
    }

    payroll_snapshots {
        bigint id PK
        bigint period_id FK
        bigint user_id FK
        bigint branch_id FK
        bigint department_id FK
        varchar cost_center_code
        decimal base_salary
        decimal actual_work_days
        decimal net_salary
        varchar snapshot_hash
    }
```

---

## 4. PHÂN HỆ TÍNH LƯƠNG PHÂN TẦNG DOANH NGHIỆP (ENTERPRISE HIERARCHICAL PAYROLL ENGINE)

### 4.1. Hạch toán Trung tâm Chi phí (Cost Center Allocation)
- Mỗi bản ghi lương `payroll_snapshots` bắt buộc gắn với một mã Trung tâm Chi phí `cost_center_code` (ví dụ: `CC_HN_TECH` cho khối Kỹ thuật Hà Nội, `CC_DN_SALES` cho khối Kinh doanh Đà Nẵng).
- **Chấm công chéo cơ sở (Cross-Branch Attendance):** Khi nhân viên Chi nhánh Hà Nội đi công tác làm việc 5 ngày tại Chi nhánh Đà Nẵng:
  - Hệ thống tách bạch 5 ngày công đó gắn thẻ chi phí của Chi nhánh Đà Nẵng (`DN_VISITING_COST`).
  - Khi chốt lương, báo cáo tài chính nội bộ ghi nhận chi phí lương 5 ngày công đó được hạch toán chuyển giao giữa 2 chi nhánh, bảo đảm tính công bằng về chỉ số lợi nhuận/chi phí (P&L) giữa các Giám đốc Chi nhánh.

---

### 4.2. Đa Công thức Lương theo Khối Nghiệp vụ (Payroll Strategy Patterns)

Áp dụng Design Pattern **Strategy** để lựa chọn công thức tính toán lương động dựa trên `salary_templates` của từng phòng ban:

$$\text{Net Salary} = \text{Lương Thực Tế} + \text{Phụ Cấp} + \text{Thưởng/KPI} - \text{Phạt Vi Phạm} - \text{Bảo Hiểm} - \text{Thuế TNCN} \pm \text{Bù Trừ Retro-pay}$$

1. **Khối Kỹ thuật & Nghiên cứu (R&D / IT):**
   - Tính lương theo Thời gian chuẩn: $\text{Lương Thời Gian} = \frac{\text{Base Salary}}{\text{Standard Days}} \times \text{Actual Days}$.
   - Tăng ca (OT): Áp dụng hệ số $1.5$ (ngày thường), $2.0$ (cuối tuần), $3.0$ (ngày lễ), kẹp trần tối đa theo `overtime_cap_hours`.
2. **Khối Kinh doanh (Sales / BD):**
   - Lương cơ bản thấp hơn, bổ sung cấu phần **Hoa hồng Doanh số (Sales Commission) / Điểm KPI**:
     $$\text{Lương Kinh Doanh} = \text{Lương Cơ Bản Cố Định} + \sum (\text{Doanh Số Hợp Đồng} \times \text{Tỷ Lệ Hoa Hồng}) + \text{Phụ Cấp Tiếp Khách}$$
3. **Khối Vận hành, Dịch vụ & Ca kíp (Operations / Customer Service):**
   - Phụ cấp làm đêm 30% lương theo Luật Lao động cho các ca xuyên ngày (22:00 - 06:00).
   - Phụ cấp hỗ trợ ca gãy (Split Shift Allowance) bù đắp chi phí đi lại do chia nhỏ ca làm việc 2 lượt trong ngày.

---

### 4.3. Tuân thủ Lương Tối thiểu Vùng & Pháp lý Địa phương

Mỗi Chi nhánh được gắn với một mã vùng kinh tế (`regional_zone`):
- **Vùng I** (Hà Nội, TP.HCM): Mức lương tối thiểu vùng hiện hành cao nhất.
- **Vùng II** (Đà Nẵng, Cần Thơ, Hải Phòng): Mức lương tối thiểu vùng bậc 2.
- **Vùng III & IV** (Các tỉnh nông thôn, miền núi): Mức lương tối thiểu vùng bậc thấp hơn.

Động cơ tính lương tự động áp dụng chính sách:
- Cảnh báo nếu `base_salary` của nhân viên thử việc / chính thức thấp hơn mức sàn tối thiểu vùng của chi nhánh đó.
- Tự động áp dụng trần đóng Bảo hiểm Xã hội (20 lần mức lương cơ sở) và trần đóng Bảo hiểm Thất nghiệp (20 lần mức lương tối thiểu vùng của Chi nhánh tương ứng).

---

### 4.4. Cơ chế Bù trừ Kỳ trước (Retro-pay) Liên Chi nhánh & Phòng ban

Khi phát sinh điều chỉnh cho kỳ lương quá khứ (ví dụ: tháng trước nhân viên ở Phòng Kỹ thuật Hà Nội được duyệt bù 1 ngày công quên check-in, nhưng tháng này đã điều chuyển sang Phòng Hỗ trợ Kỹ thuật Đà Nẵng):
- Bảng `payroll_adjustments` lưu giữ rõ:
  - `source_period_id`, `source_branch_id`, `source_dept_id`: Đơn vị làm phát sinh sai lệch quá khứ (gánh khoản chi phí phát sinh).
  - `target_period_id`, `target_branch_id`, `target_dept_id`: Đơn vị chi trả tiền thực lĩnh trong kỳ lương hiện tại.
- Kế toán nội bộ có căn cứ để hạch toán bù trừ công nợ nội bộ giữa 2 chi nhánh.

---

## 5. CÂY MÃ BĂM BẤT BIẾN MERKLE TREE 4 CẤP & KIỂM TOÁN LIÊM CHÍNH

### 5.1. Cấu trúc Cây Merkle Hash 4 Tầng

Thay vì chỉ sinh 1 mã băm phẳng cho toàn công ty, kiến trúc sử dụng **Cây Merkle Tree 4 Cấp** để bảo vệ tính toàn vẹn dữ liệu:

```
[CẤP 4: ROOT HASH TOÀN CÔNG TY]  --> Lưu tại payroll_periods.period_root_hash
              ▲
      ┌───────┴───────┐
[CẤP 3: CHI NHÁNH HN]   [CẤP 3: CHI NHÁNH ĐN]  --> Lưu tại branch_payroll_periods.branch_hash
      ▲                       ▲
  ┌───┴───┐               ┌───┴───┐
[IT]    [SALES]        [OPS]    [ADMIN]         --> CẤP 2: DEPT HASH (Mã băm theo phòng ban)
  ▲       ▲               ▲       ▲
┌─┴─┐   ┌─┴─┐           ┌─┴─┐   ┌─┴─┐
U1  U2  U3  U4          U5  U6  U7  U8          --> CẤP 1: SNAPSHOT HASH (Từng nhân viên)
```

1. **Cấp 1 — Snapshot Hash:** Tính toán từ chuỗi Canonical String chi tiết của từng nhân viên:
   $$\text{snap\_hash}_i = \text{SHA-256}(\text{period\_id} \parallel \text{user\_id} \parallel \text{dept\_id} \parallel \text{base\_sal} \parallel \text{net\_sal} \parallel \dots)$$
2. **Cấp 2 — Department Hash:** Mã băm gom tụ toàn bộ nhân viên trong phòng ban đó:
   $$\text{dept\_hash} = \text{SHA-256}(\text{snap\_hash}_1 \parallel \text{snap\_hash}_2 \parallel \dots \parallel \text{snap\_hash}_k)$$
3. **Cấp 3 — Branch Hash:** Mã băm gom tụ toàn bộ các phòng ban trong chi nhánh đó:
   $$\text{branch\_hash} = \text{SHA-256}(\text{dept\_hash}_1 \parallel \text{dept\_hash}_2 \parallel \dots \parallel \text{dept\_hash}_m)$$
4. **Cấp 4 — Root Hash (Global Payroll Hash):** Mã băm đại diện toàn tập đoàn:
   $$\text{root\_hash} = \text{SHA-256}(\text{branch\_hash}_1 \parallel \text{branch\_hash}_2 \parallel \dots \parallel \text{branch\_hash}_n)$$

---

### 5.2. Thuật toán Đối soát & Phát hiện Xâm nhập (Tamper Detection)

- **Ưu thế vượt trội:** Nếu một kẻ tấn công hoặc Quản trị viên cơ sở dữ liệu lén lút vào MySQL sửa số tiền của một nhân viên thuộc Phòng IT Hà Nội:
  - Chỉ có `snap_hash` của nhân viên đó, `dept_hash` của Phòng IT và `branch_hash` của Chi nhánh Hà Nội bị sai lệch.
  - Nhánh của Chi nhánh Đà Nẵng và TP.HCM vẫn hoàn toàn nguyên vẹn và xác thực hợp lệ!
- **Tốc độ khoanh vùng sai phạm:** Thay vì phải đối soát tuần tự $N$ nhân viên ($O(N)$), thuật toán Merkle Tree tìm ra vết gian lận chỉ trong thời gian **$O(\log N)$** (chưa tới 1 giây đối với công ty hàng chục nghìn nhân viên).

---

## 6. QUY TRÌNH NGHIỆP VỤ & SƠ ĐỒ TUẦN TỰ (SEQUENCE DIAGRAMS)

### 6.1. Luồng Kiểm tra Quyền và Phạm vi Dữ liệu (Sequence Diagram)

*Minh họa: Trưởng phòng Kỹ thuật Hà Nội duyệt đơn xin nghỉ phép của nhân viên trong phòng ban.*

```mermaid
sequenceDiagram
    autonumber
    actor Manager as Trưởng phòng Kỹ thuật (HN)
    participant Client as Web Frontend
    participant SecurityFilter as Spring Security Filter
    participant Aspect as DataScopeAspect / Evaluator
    participant LeaveService as LeaveRequestService
    participant DB as MySQL Database

    Manager->>Client: Bấm "Phê duyệt đơn nghỉ phép" (ID: 105)
    Client->>SecurityFilter: POST /api/v1/leaves/105/approve<br/>(Header: Bearer JWT Token)
    
    Note over SecurityFilter: 1. Giải mã JWT Token<br/>2. Lấy User ID, Branch ID (1), Dept ID (IT)<br/>3. Lấy Authorities: [leave:approve, attendance:read,...]
    
    SecurityFilter->>Aspect: Chuyển giao request tới Controller method
    
    Note over Aspect: Kiểm tra điều kiện @PreAuthorize:<br/>User có quyền "leave:approve" không? -> CÓ (Pass)
    
    Aspect->>LeaveService: Gọi approveLeave(105)
    LeaveService->>DB: SELECT * FROM leave_requests WHERE id = 105
    DB-->>LeaveService: Trả về thông tin đơn (User sở hữu đơn: NV Nguyễn Văn B)
    
    LeaveService->>DB: SELECT branch_id, department_id FROM users WHERE id = B
    DB-->>LeaveService: Kết quả: branch_id = 1, department_id = IT
    
    Note over LeaveService,Aspect: Kiểm tra Ngữ cảnh Dữ liệu (Data Scope):<br/>- Người duyệt có Scope: DEPARTMENT (IT)<br/>- Người tạo đơn thuộc: DEPARTMENT (IT)<br/>=> HỢP LỆ (Trong cùng phạm vi quản lý)

    LeaveService->>DB: UPDATE leave_requests SET status = 'APPROVED' WHERE id = 105
    DB-->>LeaveService: Update Success (1 row affected)
    
    LeaveService-->>Client: 200 OK (ApiResponse: Phê duyệt thành công)
    Client-->>Manager: Hiển thị thông báo duyệt thành công trên UI
```

---

### 6.2. Luồng Phê duyệt và Chốt Sổ Bảng Lương 3 Cấp (Sequence Diagram)

```mermaid
sequenceDiagram
    autonumber
    actor DeptHead as 1. Trưởng Phòng Ban
    actor Accountant as 2. Kế Toán Chi Nhánh
    actor BranchDir as 3. Giám Đốc Chi Nhánh
    actor CFO as 4. Giám Đốc Tài Chính (Tập đoàn)
    participant CoreBackend as Core Backend Payroll Engine
    participant DB as MySQL Database (payroll_*)

    Note over DeptHead,CoreBackend: Bước 1: Chốt bảng công & Đánh giá KPI phòng ban
    DeptHead->>CoreBackend: POST /api/v1/timesheets/confirm (department_id)
    CoreBackend->>DB: Khóa bảng công phòng ban (status = 'CONFIRMED')
    
    Note over Accountant,CoreBackend: Bước 2: Tính lương nháp chi nhánh theo công thức chuyên biệt
    Accountant->>CoreBackend: POST /api/v1/payroll/calculate (branch_id, period_id)
    CoreBackend->>DB: Đọc công, ca đêm 30%, OT, bảo hiểm vùng, KPI phòng
    CoreBackend->>CoreBackend: Chạy Strategy Formula (Kỹ thuật / Kinh doanh / Vận hành)
    CoreBackend->>DB: INSERT DRAFT snapshots vào payroll_snapshots
    
    Note over BranchDir,CoreBackend: Bước 3: Phê duyệt cấp Chi nhánh
    Accountant->>BranchDir: Trình bảng lương Chi nhánh
    BranchDir->>CoreBackend: POST /api/v1/payroll/branch-approve (branch_id)
    CoreBackend->>CoreBackend: Tính mã băm Branch Merkle Root
    CoreBackend->>DB: UPDATE payroll_periods SET approval_stage = 'BRANCH_APPROVED'
    
    Note over CFO,CoreBackend: Bước 4: Thẩm định & Đóng băng Vĩnh viễn Toàn Doanh Nghiệp
    CFO->>CoreBackend: POST /api/v1/payroll/finalize-global (period_id)
    CoreBackend->>CoreBackend: Tổng hợp Merkle Root toàn công ty (Root Hash)
    CoreBackend->>DB: Chuyển status = 'FROZEN', lưu Root Hash
    CoreBackend->>DB: Hạch toán các khoản bù trừ Retro-pay liên chi nhánh
    CoreBackend-->>CFO: Xuất báo cáo P&L đa chi nhánh & File Ủy nhiệm chi Ngân hàng
```

---

## 7. BẢO MẬT, PHÂN TÁCH TRÁCH NHIỆM & HIỆU NĂNG

1. **Nguyên tắc Phân tách Trách nhiệm (Separation of Duties - SoD):**
   - Kế toán viên C&B (người tính toán bảng lương) **không có quyền** ký duyệt đóng băng hoặc phê duyệt chi trả.
   - Giám đốc Chi nhánh (người ký duyệt) **không có quyền** can thiệp chỉnh sửa số ngày công trong cơ sở dữ liệu.
   - Bộ phận IT / Quản trị viên hệ thống có quyền cấu hình tài khoản nhưng **bị che (Data Masking)** mức lương thực lĩnh của toàn bộ nhân viên.
2. **Bảo mật Phiếu lương Cá nhân (Payslip Masking):**
   - Trưởng phòng ban chỉ xem được tổng ngày công, số giờ tăng ca và điểm KPI của nhân viên trong phòng; **hoàn toàn không được thấy mức lương cơ bản và tiền thực lĩnh** của nhân sự khác.
   - Nhân viên chỉ có quyền xem phiếu lương duy nhất của chính mình qua cơ chế `SCOPE_SELF`.
3. **Hiệu năng & Khả năng Chịu tải:**
   - Bộ quyền được cache tại tầng Spring Security Context, đối soát bằng HashSet với độ phức tạp $O(1)$ (< 0.1ms).
   - Bộ chỉ mục composite `(branch_id, department_id)` trên các bảng lớn giúp các câu truy vấn lọc dữ liệu theo phòng ban luôn đạt thời gian phản hồi $< 15$ms.

---

## 8. LỘ TRÌNH TRIỂN KHAI & KẾ HOẠCH MIGRATION DỮ LIỆU

1. **Giai đoạn 1 — Cơ sở Dữ liệu & Flyway Migration:**
   - Viết migration script `V2__add_departments_and_granular_roles.sql`: Tạo các bảng `departments`, `roles`, `permissions`, `role_permissions`, `user_roles`, `cost_centers`, `salary_templates`.
   - Backfill dữ liệu an toàn 100%: Tạo các phòng ban mặc định (Ban Quản Trị, Phòng Kỹ Thuật, Phòng Vận Hành), gán `users.department_id = 1` cho các tài khoản hiện tại, gán vai trò `ROLE_SUPER_ADMIN` với `SCOPE_GLOBAL` cho tài khoản `admin@congty.com`.
2. **Giai đoạn 2 — Nâng cấp Core Backend:**
   - Tích hợp `CustomPermissionEvaluator` và `@RequirePermission`.
   - Cập nhật `PayrollService` với Design Pattern Strategy cho các khối nghiệp vụ.
   - Triển khai tính toán cây mã băm Merkle Tree 4 tầng trong `HierarchicalMerklePayrollService`.
3. **Giai đoạn 3 — Giao diện Quản trị Frontend:**
   - Màn hình Quản lý Cơ cấu Tổ chức (Org Chart): Chi nhánh $\times$ Phòng ban.
   - Màn hình Ma trận Phân quyền (Role-Permission Matrix).
   - Màn hình Quản trị Bảng lương Phân tầng: Chốt công phòng ban $\to$ Duyệt lương chi nhánh $\to$ Chốt sổ tập đoàn.
