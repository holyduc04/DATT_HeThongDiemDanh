# AGENTS.md — DATT_HeThongDiemDanh

## Issue Loop — Bắt buộc trước khi coding

- Trước mọi task có thay đổi repository, agent phải đọc `.agent/ISSUE_LOOP/README.md` và `.agent/ISSUE_LOOP/issue-log.md`.
- Phải tra cứu issue theo module/tag trước khi lập kế hoạch; không lặp lại lỗi hoặc workaround đã ghi nhận.
- Khi gặp issue mới, phát hiện nguyên nhân mới hoặc issue tái diễn, cập nhật issue log ngay trong task.
- Issue tái diễn phải tăng `Recurrence`, ghi task gây tái diễn và bổ sung biện pháp `Prevention` có thể kiểm tra.
- Issue đã `Resolved` phải có bằng chứng verification; issue do boundary bên ngoài phải ghi rõ module chịu trách nhiệm.
- Mọi thay đổi Issue Loop phải cập nhật `CHANGELOG.md` tương ứng.

- Mọi phản hồi cho user PHẢI bằng tiếng Việt.
- Đồ án chấm công + nhận diện khuôn mặt: `core-backend/` (Spring Boot 3.2.5, Java 21, port 8080, gồm cả frontend tĩnh) + `ai-face-service/` (Flask + `face_recognition`, port 5000) + MySQL 8.

## 1. Project Memory (Bắt buộc)

Dự án sử dụng thư mục `memory/` để lưu trữ kiến thức, context và các quyết định kỹ thuật quan trọng:

- **`memory/memory-required.md`**

> **Quy tắc:** Agent **BẮT BUỘC** đọc và tuân thủ quy trình cập nhật `memory/` khi có architectural decision mới, thay đổi convention, constraint hoặc quyết định critical có tính lâu dài cho dự án.

## 2. Case Memory (bắt buộc đọc khi làm luồng xác minh khuôn mặt)

Chi tiết yêu cầu / trạng thái / kiến trúc / công nghệ / từng bước xử lý ảnh / output mong muốn vs thực tế / đề xuất cải thiện nằm ở:

- **`docs/face-verification-memory.md`**

> **Quy tắc:** Khi một case đổi trạng thái (bắt đầu / xong / đổi phương án), cập nhật bảng trạng thái và mục "Thực tế" trong file đó trước khi báo xong việc.

## 3. CHANGELOG là bắt buộc

### Quy tắc
Mỗi khi thực hiện bất kỳ thay đổi nào đối với mã nguồn hoặc tài liệu, phải cập nhật changelog tương ứng.

### Vị trí lưu CHANGELOG theo từng thư mục/module:
Hệ thống sử dụng changelog riêng cho từng module. Khi thực hiện sửa đổi trong thư mục nào, **BẮT BUỘC** ghi log vào file `CHANGELOG.md` của thư mục đó:
- **`core-backend/`** $\rightarrow$ Ghi vào **`core-backend/CHANGELOG.md`**
- **`ai-face-service/`** $\rightarrow$ Ghi vào **`ai-face-service/CHANGELOG.md`**
- **`frontend/`** $\rightarrow$ Ghi vào **`frontend/CHANGELOG.md`**
- **Tài liệu chung / cấu hình root** (`AGENTS.md`, `memory/`, root docs, `docker-compose.yml`,...) $\rightarrow$ Ghi vào **`CHANGELOG.md`** (root).
- Nếu một thay đổi tác động xuyên suốt nhiều module, cập nhật changelog ở từng module liên quan tương ứng.

### Áp dụng cho mọi loại thay đổi:
- `Added`
- `Changed`
- `Removed`
- `Refactor`
- `Fix`
- `Documentation`

> **Lưu ý:** Không được kết thúc task khi changelog chưa được cập nhật.

### Format changelog
Mỗi entry phải theo format:

```text
YYYY-MM-DD ; Added|Changed|Removed - Tóm tắt thay đổi

#### Mô tả:
- Thay đổi cụ thể đã thực hiện
- Phạm vi ảnh hưởng
- Các file/module liên quan

#### Notes:
- Các lưu ý quan trọng
- Các quyết định kỹ thuật
- Breaking changes (nếu có)

#### Pending:
- Những phần chưa thực hiện
- Hạng mục cần làm tiếp
- Technical debt còn lại
```

#### Ví dụ:
```text
2026-09-14 ; Changed - Refactor user profile API integration

Mô tả:
- Chuyển toàn bộ logic gọi API profile sang generated client từ OpenAPI
- Loại bỏ các request thủ công bằng fetch
- Đồng bộ kiểu dữ liệu với schema backend

Notes:
- Không thay đổi UI
- Không thay đổi API contract

Pending:
- Chưa bổ sung test e2e cho luồng cập nhật profile
```

### Yêu cầu trước khi kết thúc công việc:
1. Cập nhật changelog đúng thư mục/module tương ứng.
2. Mô tả rõ những gì đã làm.
3. Ghi chú các quyết định hoặc lưu ý quan trọng.
4. Liệt kê các phần còn thiếu hoặc chưa hoàn thành (nếu có).
5. Không tạo commit hoặc PR khi thiếu changelog.

## 4. Làm việc với Backend API

> **Nguồn sự thật duy nhất (Source of Truth)**

### Khi cần gọi API Backend:
- **KHÔNG** đọc source code Backend để tìm endpoint.
- **KHÔNG** đọc controller/service/repository để xác định contract.
- **KHÔNG** reverse-engineer API từ mã nguồn Backend.

### Chỉ sử dụng:
- `openapi.yaml`
- `openapi.json`

làm nguồn tham chiếu chính thức.

### Quy trình:
1. Đọc OpenAPI specification.
2. Xác định endpoint, request schema và response schema từ OpenAPI.
3. Triển khai integration dựa trên OpenAPI contract.

### Nguyên tắc:
Nếu OpenAPI đã tồn tại thì không được quay lại đọc source code Backend chỉ để xác định cách gọi API.

## 5. Quyết định đã chốt với user (2026-09-12)

- Anti-fake thụ động (MiniFASNetV2) làm trước, kèm thử thách chủ động (blink/quay đầu).
- Không có tablet → bỏ case QR động.
- Đo FAR/FRR song song để chốt ngưỡng `AI_FACE_TOLERANCE` và ngưỡng liveness.
- Tạm bỏ qua mảng email (SMTP chưa cấu hình App Password thật).

## 6. Không chỉnh sửa OpenAPI thủ công

### Các file:
- `openapi.yaml`
- `openapi.json`

là file generated.

### Cấm:
Không được:
- Chỉnh sửa trực tiếp
- Thêm endpoint thủ công
- Xóa endpoint thủ công
- Sửa schema thủ công
- Sửa request/response thủ công
- Commit thay đổi được chỉnh bằng tay

### Quy trình thực hiện đúng:
Nếu cần thay đổi API:
1. Sửa Backend source.
2. Chạy script generate OpenAPI.
3. Commit kết quả generated.

## 7. Ưu tiên OpenAPI thay vì Backend Source

Khi có sự khác biệt giữa:
- Backend source code
- OpenAPI specification

thì:
- Xem OpenAPI là contract chính thức.
- Thực hiện tích hợp theo OpenAPI.
- Báo lại cho Backend team nếu phát hiện sai lệch.
- Không tự suy diễn contract từ source code.

## 8. Quy chuẩn Thuyết minh & Báo cáo khi Thực hiện Milestone (Bắt buộc)

Khi bắt đầu đề xuất, lập kế hoạch hoặc báo cáo thực hiện bất kỳ Milestone nào, Agent **BẮT BUỘC** phải phân tích và trình bày rõ ràng 5 nội dung chuẩn mực sau:

1. **Kiến trúc triển khai (Architecture):** Mô hình kiến trúc tổng quan của giải pháp (hệ thống, phân hệ hoặc module liên quan).
2. **Các thành phần bên trong kiến trúc (Components Breakdown):** Danh sách các thành phần, module, class, file hoặc service tham gia vào kiến trúc.
3. **Nhiệm vụ xử lý của từng thành phần (Responsibilities):** Mỗi thành phần đảm nhận công việc cụ thể gì trong chuỗi xử lý.
4. **Lý do thiết kế & Cơ sở kỹ thuật (Why & Rationale):** Phân tích rõ ràng tại sao lại thiết kế như thế (giải quyết triệt để vấn đề/bottleneck gì, ưu điểm so với giải pháp cũ, các đánh đổi kỹ thuật nếu có).
5. **Sơ đồ tuần tự luồng triển khai (Sequence Diagram / Flowchart):** Trực quan hóa luồng dữ liệu và chuỗi tương tác tuần tự giữa các thành phần bằng sơ đồ Mermaid chuẩn.

### Thư mục Quản lý Milestone (`milestone/`):
- Toàn bộ hồ sơ thuyết minh từng Milestone **BẮT BUỘC** được lưu trữ độc lập tại: **`milestone/milestone-X.md`** (ví dụ: `milestone/milestone-1.md`, `milestone/milestone-2.md`,...).
- Mỗi khi triển khai, cập nhật hoặc hoàn thành bất kỳ Milestone nào:
  1. Cập nhật nội dung chi tiết (5 phần chuẩn mực) vào file `milestone/milestone-X.md` tương ứng.
  2. Cập nhật bảng theo dõi tiến độ trong file `milestone/README.md`.
  3. Cập nhật `CHANGELOG.md` của module liên quan và root `CHANGELOG.md`.

---

## 🎯 Nguyên tắc cốt lõi

- **Mọi thay đổi đều phải được ghi lại trong changelog của thư mục tương ứng (`core-backend/CHANGELOG.md`, `ai-face-service/CHANGELOG.md`, `frontend/CHANGELOG.md`, hoặc root `CHANGELOG.md`).**
- **Bắt buộc tuân thủ Project Memory (`memory/memory-required.md`) cho các quyết định critical.**
- **Mọi Milestone khi triển khai bắt buộc ghi chép hồ sơ thuyết minh 5 phần vào thư mục `milestone/milestone-X.md` và cập nhật `milestone/README.md`.**
- **OpenAPI là nguồn sự thật duy nhất cho API contract.**
- **Không chỉnh sửa thủ công các file OpenAPI generated.**
- **Changelog phải mô tả rõ: đã làm gì, lưu ý gì, và còn thiếu gì.**
- **Khi hoàn thành module lớn, bắt buộc cập nhật sequence diagram tương ứng trong `.agent/SEQUENCE_DIAGRAM/` trước khi báo hoàn tất.**

## 9. Quy chuẩn hiển thị dữ liệu trên Frontend (Bắt buộc)

- Mọi enum/mã trạng thái từ Backend phải được map qua utility dùng chung `frontend/src/utils/displayLabels.js` trước khi render.
- Chỉ hiển thị **một nhãn tiếng Việt duy nhất** cho mỗi enum. Không hiển thị mã kỹ thuật (`ROLE_*`, `ACTIVE`, `GPS_OR_IP`, `ON_TIME`...), không hiển thị dạng `ENUM (Tiếng Việt)`, không ghép thêm tiếng Anh trong ngoặc và không tạo nhiều biến thể nhãn cho cùng một enum.
- Giá trị enum chưa có mapping phải hiển thị `Chưa xác định`; tuyệt đối không fallback về mã enum.
- Mã enum vẫn được giữ nguyên ở request, filter và điều kiện nghiệp vụ; quy định này chỉ áp dụng cho nội dung UI.
- Nội dung tự do dài (tên, địa chỉ, mô tả, lý do...) được phép dùng ellipsis để bảo vệ layout nhưng bắt buộc có tooltip/title hoặc vùng xem đầy đủ. Không dùng ellipsis để thay thế nhãn enum.
- Khi Backend thêm/sửa enum, phải cập nhật mapping và rà soát mọi page đang render enum trước khi kết thúc task.
- Với entity có `code/id` và `name`, UI chỉ được hiển thị `name`; cấm các dạng `code - name`, `name (code)` hoặc mã cạnh tên trong list, select, title, badge và detail. Mã chỉ giữ ở `value`, request/API, filter kỹ thuật và form cấu hình bắt buộc nhập mã.

## 10. HARNESS AGENTS (Bắt buộc)
- Trước khi bắt đầu làm 1 feature bất kỳ đều phải đọc thư mục `.agent/HARNESS`

## 11. Role → UI (bắt buộc khi sửa role, permission, route hoặc menu)

- Đọc `frontend/src/config/roleUiMap.tsx` trước khi sửa giao diện theo vai trò. Cập nhật entry route, permission, `ROLE_UI_MAP`, menu và guard từ cùng file này; đối chiếu với `docs/reviews/permission-ui-matrix.md` để ghi phần còn thiếu.
- Role trong map là baseline giao diện; chỉ permission grant hiệu lực của tài khoản mới mở được route và thao tác. Chỉ báo hoàn thành UI sau khi kiểm tra menu → route → action → API và phạm vi dữ liệu cho từng role liên quan.
- Mọi role dùng chung `frontend/src/components/layout/WorkspaceLayout.jsx`. `UI_ROUTES` trong `roleUiMap.tsx` đăng ký component, nhãn, nhóm menu và permission; không tạo layout hoặc danh sách route riêng cho từng role.
- Giữ bố cục sidebar cũ cho mọi role: danh tính, Đổi mật khẩu và Đăng xuất ở chân sidebar; không chuyển các thao tác tài khoản lên header khi chỉnh layout chung.
- Sidebar phải hiển thị các nhóm chức năng từ `UI_ROUTES.section` dưới dạng phần có thể mở/thu, tự mở nhóm chứa route hiện tại và chỉ đưa vào nhóm những route có grant hiệu lực. Nhóm phải phản ánh đúng miền quyền đã định nghĩa: chấm công, lịch làm việc, đơn từ và hồ sơ tự phục vụ là các nhóm riêng; không gom tất cả vào `CÁ NHÂN`. Với role nghiệp vụ, các nhóm tự phục vụ đặt sau các nhóm nghiệp vụ. Khóa nhóm theo `portal` và `section` để không trộn route khác miền.

## 12. Quy tắc Làm rõ Yêu cầu & Xác nhận Output (Bắt buộc trước khi triển khai)

- **Mỗi lần nhận yêu cầu từ người dùng, Agent BẮT BUỘC phải hỏi rõ lại yêu cầu và xác định output mong muốn của người dùng là gì trước khi triển khai.**
- **TUYỆT ĐỐI KHÔNG** được vội vã lao đầu vào sửa code hay thực hiện ngay khi chưa làm rõ:
  1. Yêu cầu chi tiết và bài toán thực tế cần giải quyết.
  2. Output cụ thể mong muốn (giao diện hiển thị gì, API xử lý ra sao, dữ liệu thay đổi thế nào).
  3. Các ràng buộc hoặc edge-case có thể phát sinh.
- **Quy tắc xác nhận kế hoạch trước khi code:** Sau khi đã thống nhất nội dung triển khai, Agent **BẮT BUỘC** phải tóm tắt lại cho người dùng toàn bộ danh sách các hạng mục cụ thể cần triển khai (những gì sẽ làm, file/module nào sẽ thay đổi). **CHỈ KHI NGƯỜI DÙNG XÁC NHẬN ĐỒNG Ý MỚI ĐƯỢC PHÉP BẮT TAY VÀO TRIỂN KHAI.**

## 13. Quy chuẩn Kiểm thử & Tự sinh Test Case của Agent Review (Bắt buộc)

- **Nguyên tắc độc lập tuyệt đối:** Agent Review KHÔNG ĐƯỢC chỉ chạy lại hoặc phụ thuộc thụ động vào các test case / script mà Agent Coding đã viết.
- **Bắt buộc tự thiết kế và thực thi 2 nhóm test case độc lập trong mỗi đợt review:**
  1. **5 - 10 test case THEO script mà Agent Coding viết:** Nhằm kiểm chứng (Verification) lại các kịch bản chuẩn, hợp đồng API và happy-path mà coder đã công bố.
  2. **5 - 10 test case VƯỢT RA NGOÀI script mà Agent Coding viết (Adversarial / Out-of-the-box Tests):** Reviewer phải chủ động sáng tạo các kịch bản đối kháng để tìm lỗ hổng hoặc điểm gãy của giải pháp:
     - Dữ liệu gây nhiễu thực tế (distractor numbers, thông tin không liên quan dễ gây hiểu nhầm).
     - Ngôn ngữ tự nhiên phi chuẩn (văn phong chat, từ lóng, viết tắt, văn bản thưa chỉ có 1 tham số).
     - Dị biệt về định dạng (thụt lề thụt dòng, ký tự La Mã, phân cấp sâu `Mục`, `Khoản`, `Chương`).
     - Bảo vệ trạng thái hệ thống: Giữ nguyên cấu hình hiện hành khi văn bản thiếu thông tin, không tự ý reset về default.
     - Kiểm tra biên ranh giới (boundary cases, concurrency, race conditions, edge-case null/blank).
- **Điều kiện chấp thuận:** Chỉ khi Agent Review cung cấp đầy đủ bằng chứng thực thi thực tế (log lệnh test, tỷ lệ PASS 100%) của cả 2 nhóm test case trên thì mới được xác nhận hợp lệ.



