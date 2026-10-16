# BÁO CÁO PHÂN TÍCH LỖI TỔNG QUÁT & BÀI HỌC KINH NGHIỆM KIẾN TRÚC UI/UX
*Dành cho Hệ thống Điểm danh, Quản trị Nhân sự & Phân quyền Doanh nghiệp (Enterprise RBAC v6.0)*

---

## I. BỐI CẢNH & MỤC ĐÍCH
Trong quá trình phát triển phân hệ Frontend cho hệ thống đa doanh nghiệp (Multi-Tenant SaaS) với 7 nhóm vai trò chuyên môn hóa, hệ thống đã gặp phải một số lỗi logic và trải nghiệm người dùng (UI/UX) lặp lại có tính hệ thống. 

Tài liệu này tổng hợp **nguyên nhân gốc rễ (Root Causes)**, phân tích **hậu quả kiến trúc (Architectural Consequences)**, và đúc kết **bài học kinh nghiệm bất biến (Lessons Learned & Engineering Guardrails)** nhằm ngăn ngừa triệt để các lỗi tương tự trong các giai đoạn phát triển tiếp theo.

---

## II. 4 NHÓM LỖI TỔNG QUÁT ĐÃ PHÁT HIỆN

### 1. Lỗi Khớp Nối Vai Trò Cứng (Role-Coupled Authorization Anti-pattern)
* **Hiện tượng:**
  * Mã nguồn frontend kiểm tra phân quyền bằng các điều kiện cứng gắn với vai trò: `if (role === 'ROLE_ADMIN' || isAdmin) return true;` hoặc `isExecutiveOrAdmin`.
* **Nguyên nhân gốc rễ:**
  * Tư duy "Admin là toàn quyền" (Superuser assumption). Khi áp dụng vào bài toán doanh nghiệp có nguyên tắc Phân tách Trách nhiệm (SoD - Segregation of Duties), Admin chỉ là quản trị viên kỹ thuật IT, hoàn toàn không được phép xem hoặc can thiệp vào tiền lương và nhân sự.
  * Việc bypass bằng role làm vô hiệu hóa toàn bộ cơ chế phân quyền hạt nhân (`permissions`) được trả về từ máy chủ.
* **Hậu quả:**
  * Admin IT nhìn thấy toàn bộ bảng lương, lương cơ bản và tài khoản ngân hàng của nhân viên $\rightarrow$ Vi phạm nghiêm trọng an toàn dữ liệu tài chính.
  * Khi doanh nghiệp bổ sung vai trò mới (`ROLE_HR_OFFICER`, `ROLE_PAYROLL_OFFICER`), lập trình viên phải đi sửa thủ công tại hàng chục file JSX khác nhau, dễ bỏ sót lỗ hổng.

### 2. Lỗi Xung Đột Cuộn Viewport & Vỡ Header Cố Định (Viewport-Scroll Collision Anti-pattern)
* **Hiện tượng:**
  * Khi danh sách nhân viên dài, người dùng cuộn chuột thì thanh Header màu trắng và tiêu đề trang bị trôi mất khỏi màn hình (`headerTop = -190px`).
  * Ở Cổng Nhân viên, giao diện bị cắt ngang ở phần "Gần đây" và con lăn chuột bị đơ/đóng băng ("ko cuộn đc ??").
  * Khi vuốt ngang trên touchpad, cả trang web bị trượt ngang theo (`window-level pan`), tạo cảm giác layout xô lệch.
* **Nguyên nhân gốc rễ:**
  * Dùng `min-h-screen` với `overflow-x: hidden` trên container cấp cao nhất. Theo tiêu chuẩn CSS (W3C), khi thẻ cha có thuộc tính `overflow` khác `visible`, cơ chế `position: sticky` của thẻ con sẽ bị cô lập và mất tác dụng bám đỉnh cửa sổ trình duyệt.
  * Để thanh cuộn phát sinh ở cấp độ Window (`window.scrollY`) thay vì một container xác định.
  * Các bảng dữ liệu (Ant Table, HTML Table) không có thuộc tính `overflow-x: auto` cục bộ, khiến bảng phình to vượt quá 100vw và ép thanh cuộn ngang xuất hiện trên toàn trang.
* **Hậu quả:**
  * Người dùng mất thanh công cụ tìm kiếm, nút lọc và menu khi cuộn xuống dữ liệu phía dưới.
  * Trải nghiệm giật lag, đơ cứng trên màn hình laptop có độ phân giải nhỏ hoặc thiết bị di động.

### 3. Lỗi Lộ Dữ Liệu Kỹ Thuật & Lỗi Font Mojibake (Data Presentation & Encoding Leakage)
* **Hiện tượng:**
  * Giao diện hiển thị trực tiếp các mã enum kỹ thuật thô (`ROLE_ADMIN`, `ON_TIME`, `GPS_OR_IP`, `PENDING_APPROVAL`...).
  * Hiển thị dạng ghép `Mã - Tên` hoặc `Tên (Mã)` gây rối mắt.
  * Ký tự Tiếng Việt bị lỗi hiển thị byte UTF-8 kép: `NhÃ¢n viÃªn Scale #1198` thay vì `Nhân viên Scale`.
* **Nguyên nhân gốc rễ:**
  * Thiếu tầng bao bọc và chuyển đổi hiển thị (Display Formatting Layer) tập trung trước khi render ra JSX.
  * Reverse proxy hoặc cấu hình máy chủ Nginx thiếu chỉ thị `charset utf-8;`, dẫn đến việc các chuỗi ký tự UTF-8 được giải mã sai bảng mã.

### 4. Lỗi Vi Phạm Quy Tắc Cấm Tự Duyệt (Self-Approval Governance Violation)
* **Hiện tượng:**
  * Trưởng phòng ban hoặc Giám đốc khi tự nộp đơn xin nghỉ phép/OT vẫn nhìn thấy nút "Phê duyệt" màu xanh trên chính đơn của mình và có thể tự bấm duyệt đơn của bản thân.
* **Nguyên nhân gốc rễ:**
  * Nút bấm chỉ kiểm tra điều kiện "Người dùng có quyền duyệt không" (`canApprove = hasPermission('leave:approve')`) mà quên kiểm tra đối tượng nộp đơn (`applicant_id !== current_user_id`).
* **Hậu quả:**
  * Nhân sự cấp quản lý có thể gian lận ngày công hoặc tự phê duyệt nghỉ phép mà không qua kiểm soát nội bộ.

---

## III. BÀI HỌC KINH NGHIỆM & TIÊU CHUẨN KỸ THUẬT BẤT BIẾN (PREVENTION STANDARDS)

Để bảo đảm không bao giờ lặp lại các sự cố trên, toàn bộ dự án áp dụng 5 Quy chuẩn Bắt buộc:

### 1. Quy chuẩn "Zero Role Bypass" (Tuyệt đối không dùng Role kiểm tra UI)
* Mọi hiển thị Menu Sidebar, Nút thao tác và Cột bảng biểu **PHẢI** dùng `hasPermission(permission_code)`.
* Cấm tuyệt đối:
  ```javascript
  // ❌ SAI:
  if (role === 'ROLE_ADMIN' || isAdmin) return true;
  if (isExecutiveOrAdmin) { renderPayroll(); }

  // ✅ ĐÚNG:
  const canCalculate = hasPermission('payroll:calculate');
  const canSignLock = hasPermission('payroll:sign_lock');
  ```

### 2. Quy chuẩn "Enterprise Viewport-Locked App Shell"
* Khóa cứng khung nhìn của ứng dụng ở cấp độ Layout:
  ```html
  <div class="h-screen max-h-screen overflow-hidden flex flex-col sm:flex-row w-full">
    <!-- Header/Sidebar: shrink-0, đứng yên vĩnh viễn -->
    <header class="h-16 shrink-0 z-20">...</header>
    <aside class="w-64 shrink-0">...</aside>
    
    <!-- Main Content: Vùng cuộn dọc DUY NHẤT -->
    <main class="flex-1 overflow-y-auto overflow-x-hidden min-w-0">
      <div class="max-w-[1600px] mx-auto">
        <Outlet />
      </div>
    </main>
  </div>
  ```
* Mọi bảng biểu đều được bọc trong container `overflow-x-auto` cục bộ.

### 3. Quy chuẩn "Bảo mật Cấp trường Dữ liệu" (Field-Level Security)
* Với các thông tin nhạy cảm (Lương cơ bản, Số tài khoản ngân hàng, Mã số thuế, CCCD):
  ```javascript
  const canReadFinancial = hasPermission('user:read_financial');
  
  // Render:
  {!canReadFinancial ? (
    <span className="text-slate-400 font-mono tracking-widest">******</span>
  ) : (
    formatCurrency(user.baseSalary)
  )}
  ```

### 4. Quy chuẩn "Bất biến Cấm Tự Duyệt" (No Self-Approval Invariant)
* Trên mọi màn hình duyệt đơn:
  ```javascript
  const isSelf = applicantId === currentUserId;
  const canApprove = hasPermission('leave:approve') && !isSelf;
  
  // Nếu là đơn của chính mình:
  {isSelf && (
    <span className="text-xs text-slate-400 italic">[Đơn của bạn - Chờ cấp trên duyệt]</span>
  )}
  ```

### 5. Quy chuẩn "1 Nhãn Tiếng Việt Duy Nhất & Chống Mojibake" (AGENTS §9)
* 100% enum đi qua `displayLabels.js`.
* Tự động decode qua `cleanVietnameseText` cho toàn bộ văn bản từ cơ sở dữ liệu.
* Thêm chỉ thị `charset utf-8;` vào cấu hình Nginx.
