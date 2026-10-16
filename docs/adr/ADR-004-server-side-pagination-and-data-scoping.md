# Design / ADR: ADR-004
# Server-Side Pagination, Client Windowing & Data Scoping cho Phân hệ Quản trị Doanh nghiệp

## 1. Context và Authority
- **Vấn đề (Problem):** 
  - Cơ sở dữ liệu của doanh nghiệp hiện có 1.227 nhân viên, cùng hàng chục nghìn bản ghi bảng lương, phân ca và lịch sử kiểm toán.
  - Trước đây, hệ thống gọi các API dạng bulk (`/admin/users/all`) và render toàn bộ bản ghi lên giao diện web cùng một lúc.
  - Hệ quả kỹ thuật: Trình duyệt phải tạo ra >20.000 node DOM trong một bảng (mỗi hàng từ 7 đến 16 ô dữ liệu), gây nghẽn luồng render (layout thrashing), đơ lag giao diện kéo dài từ 4.5s đến 8s, thậm chí làm sập tab trình duyệt trên máy cấu hình trung bình.
- **Hành vi hiện tại & Nguồn sự thật:**
  - `UserRepository.java`, `AdminController.java`, `Payroll.jsx`, `ManageUsers.jsx`.
- **Yêu cầu được phê duyệt (Requirement IDs):**
  - `REQ-PAGINATION-001`: Backend hỗ trợ phân trang Server-side linh hoạt qua Spring Data JPA `Pageable` (`page`, `size`, `sort`).
  - `REQ-PAGINATION-002`: DOM chỉ render tối đa 10-15 bản ghi trên một khung nhìn tại một thời điểm; có thanh điều hướng chuyển trang và chọn số lượng bản ghi/trang.
  - `REQ-SCOPE-003`: Phân trang phải kết hợp chặt chẽ với Tenant Isolation (`u.tenantId = :tenantId`) và Data Scoping (`u.id IN :ids`) để bảo đảm an toàn dữ liệu đa doanh nghiệp.

## 2. Options (Phân tích các phương án kỹ thuật)
| Phương án | Lợi ích | Chi phí | Rủi ro | Quyết định |
| :--- | :--- | :--- | :--- | :--- |
| **Option A: Client-side Pagination thuần túy** (API trả toàn bộ danh sách, Frontend cắt lát bằng `.slice()`) | Dễ triển khai, giữ nguyên backend API contract. | Cao về băng thông mạng và bộ nhớ trình duyệt khi số lượng nhân sự tăng lên 10.000+. | Vẫn bị nghẽn mạng lúc tải lần đầu, rủi ro out-of-memory trên thiết bị di động. | **BỎ** (Chỉ tạm dùng cho các bảng nhẹ đã có trần giới hạn như Audit Logs). |
| **Option B: Server-Side Offset Pagination** (Spring Data JPA `Pageable` + SQL `LIMIT/OFFSET` kết hợp Data Scope) | Tải đúng 10-20 bản ghi/lần, query SQL tối ưu qua index, giảm băng thông 98%, render <50ms. | Cần tạo query JPA chuyên biệt có COUNT và DATA query, cập nhật Controller và UI integration. | Khi offset quá lớn (hàng triệu dòng) có thể chậm; tuy nhiên quy mô mỗi tenant từ 1.000 - 20.000 nhân sự thì SQL index xử lý trong <5ms. | **CHỌN (Accepted)** cho Quản lý Nhân sự, Ca kíp, Đơn từ. |
| **Option C: Keyset / Cursor-based Pagination** (`WHERE id > :last_id LIMIT :size`) | Tốc độ O(1) bất kể kích thước bảng. | Không thể nhảy trực tiếp tới trang bất kỳ (Trang 5, Trang 10); khó hỗ trợ sắp xếp động và bộ lọc phức tạp nhiều cột. | Trải nghiệm người dùng quản trị văn phòng bị hạn chế (không xem được tổng số trang). | **BỎ** (Không phù hợp với nghiệp vụ hành chính doanh nghiệp). |

## 3. Chosen Design (Kiến trúc & Thiết kế chi tiết)
- **Phân định trách nhiệm (Responsibilities):**
  - `UserRepository`: Định nghĩa `@Query findUsersPaged` tích hợp ràng buộc `tenantId`, `dataScope (ids)`, `search`, `departmentId`, `branchId`, `status`.
  - `AdminController`: Tiếp nhận query params (`page`, `size`, `search`, ...), validate và chuẩn hóa (clamp `size` $\in [1, 100]$, `page` $\ge 0$), gọi repo và trả về `Page<UserResponseDTO>`.
  - `DataScopeService`: Ép buộc an toàn `currentTenantId()` và danh sách `visibleUserIds()` từ context xác thực của Spring Security.
  - Frontend (`ManageUsers.jsx`, `Payroll.jsx`): Gọi API phân trang, render tối đa 10-15 rows trên DOM, tích hợp Ant Design `Pagination`.
- **Chiều phụ thuộc (Dependency Direction):**
  - UI Component $\rightarrow$ API Client (`userApi.getUsersPaged`) $\rightarrow$ REST Controller (`AdminController`) $\rightarrow$ Core Services (`DataScopeService`, `AuthenticatedUserService`) $\rightarrow$ Persistence (`UserRepository`) $\rightarrow$ MySQL Database.
- **Ranh giới tin cậy & Bảo mật (Trust Boundaries):**
  - `tenantId` tuyệt đối không nhận từ tham số người dùng gửi lên. Toàn bộ query phân trang đều lấy `tenantId` từ JWT Token đã được xác thực an toàn ở tầng Filter.

## 4. Failure & Concurrency Semantics
- **Tham số không hợp lệ:**
  - `size > 100`: Tự động giới hạn về 100 (`Math.min(size, 100)`) để ngăn chặn tấn công từ chối dịch vụ (DoS memory exhaustion).
  - `page < 0`: Tự động đưa về 0 (`Math.max(0, page)`).
  - `search` chứa ký tự đặc biệt SQL: Spring Data JPA `@Param` parameterization bảo vệ 100% chống SQL Injection.
- **Tương thích ngược (Backward Compatibility):**
  - Endpoint cũ `GET /api/v1/admin/users/all` vẫn được duy trì cho các dropdown select cần danh sách đầy đủ có giới hạn quyền, đảm bảo không làm gãy các module phụ thuộc.

## 5. Presentation Mapping
- Xem chi tiết tại Presentation Contract: `docs/presentation/presentation-contract-admin-tables.md`.
- Các nhãn hiển thị: Chuẩn hóa 100% Tiếng Việt qua `displayLabels.js` (không hiển thị mã enum).
- Footer phân trang: Hiển thị rõ số bản ghi hiện tại `Hiển thị X - Y trên tổng số Z bản ghi` cùng bộ chọn cỡ trang `10, 15, 20, 50, 100`.

## 6. Verification và Rollback Plan
- **Bằng chứng kiểm thử (Verification Ledger):**
  - Unit Test: `AdminControllerPaginationTest.java` (3 kịch bản: phân trang mặc định, phân trang có tìm kiếm, phân trang vượt phạm vi dữ liệu). Lệnh thực thi: `mvn test -Dtest=AdminControllerPaginationTest` $\rightarrow$ Exit code 0, Tests run: 3, Failures: 0.
  - Contract check: `GenerateOpenApiTest` cập nhật tự động `openapi.json` và `openapi.yaml`.
  - Frontend verification: `npm.cmd run lint` (0 error), `npm.cmd run build` (Exit code 0).
- **Kế hoạch Rollback:**
  - Nếu xảy ra lỗi nghiêm trọng, khôi phục container frontend về bản build trước đó và fallback gọi API `/admin/users/all`.

## 7. Review Ledger
- **Tác giả thiết kế:** Antigravity Engineering Team.
- **Người thẩm định độc lập (Independent Reviewer):** `harness_reviewer`.
- **Trạng thái:** `ready_for_review`.
