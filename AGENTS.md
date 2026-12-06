# AGENTS.md — DATT_HeThongDiemDanh

Quy tắc chung cho mọi agent làm việc trong repository. Tra cứu theo nhánh công việc bên dưới; không đọc toàn bộ `.agent/` hoặc `memory/` nếu task không cần.

## Dự án

- `core-backend/`: Spring Boot 3.2.5, Java 21, REST API và một phần tài nguyên tĩnh; port 8080.
- `frontend/`: React + Vite; port mặc định 5173.
- `ai-service/`: Flask + `face_recognition` + ONNX Text Embedding (`fastembed`); port 5000.
- MySQL 8 lưu dữ liệu nghiệp vụ.
- Phản hồi người dùng bằng tiếng Việt.

## Cách bắt đầu task

1. Đọc `.agent/README.md` để chọn hướng dẫn theo phạm vi.
2. Trước khi sửa repository, đọc `.agent/ISSUE_LOOP/README.md` và tra `.agent/ISSUE_LOOP/issue-log.md` theo module/tag liên quan.
3. Đọc `memory/README.md`; mở memory theo miền khi có quyết định hoặc quy tắc liên quan.
4. Đọc hướng dẫn chuyên biệt được `.agent/README.md` chỉ đến. Với cấu trúc code, dùng CodeGraph/codebase-memory nếu index đang khả dụng; dùng `rg` cho chuỗi literal, config, Markdown và khi graph thiếu coverage.
5. **Không tự ý sửa code khi chưa chốt phương án với người dùng:** Với mọi thay đổi kiến trúc, thay đổi logic mới, hoặc khi đang thảo luận phân tích lỗi/hướng đi, bắt buộc phải trình bày rõ phương án thiết kế và **chỉ sửa code sau khi người dùng xác nhận chốt phương án**. Chỉ thực hiện thẳng khi người dùng đã chốt rõ phương án hoặc giao yêu cầu kỹ thuật cụ thể không có sự mơ hồ về giải pháp/phạm vi.
6. **Bắt buộc Audit trước khi bàn giao:** Mọi agent khi thực hiện bất kỳ công việc nào (tạo/sửa code, cấu hình, thiết kế, hay tài liệu) đều phải chạy một vòng audit có kiểm chứng trước khi bàn giao:
   - Với **code, cấu hình, phân quyền, nghiệp vụ**: đối chiếu lại yêu cầu, quyền/miền thực tế trong mã nguồn, contract/OpenAPI, `.agent/ISSUE_LOOP/issue-log.md` và chạy lệnh kiểm chứng tương xứng.
   - Với **tài liệu phân tích thiết kế và báo cáo đồ án** (`bao-cao-do-an/`, SRS, Use Case, Sequence, Class, Activity, ERD, kế hoạch kiểm thử): bắt buộc kích hoạt skill `.agent/skills/se-doc-audit/SKILL.md` và đối chiếu tài liệu chuẩn `.agent/skills/se-doc-audit/references/Nhập môn công nghệ phần mềm.pdf` trong cả hai khâu **tạo mới** và **audit**; không bàn giao tài liệu chưa được audit.
7. Xác minh tương xứng với thay đổi; cập nhật tài liệu có thẩm quyền và changelog trước khi bàn giao.

## Hướng dẫn theo phạm vi

- API integration: `.agent/API/README.md`; OpenAPI là contract. Xác minh generator và file output trước khi đổi API. Không sửa tay file OpenAPI được sinh tự động.
- Backend: `.agent/BE/README.md`.
- Frontend: `.agent/FE/README.md`; khi đụng role, permission, route hoặc menu, đọc `frontend/src/config/roleUiMap.tsx`.
- Security/authorization: `.agent/SECURITY/README.md`.
- Kiến trúc/database: `.agent/ARCHITECTURE/README.md`.
- Luồng runtime: `.agent/SEQUENCE_DIAGRAM/README.md`; cập nhật diagram tương ứng khi thay đổi flow liên module đáng kể.
- Xác minh khuôn mặt: `docs/face-verification-memory.md` và `memory/face-verification-policy.md`.
- Quyết định chatbot: `memory/chatbot-compositional-condition-engine.md`.
- Xác định & mô hình hóa OOAD (Actor, Use Case, Entity, BCE, Sequence, Class): `.agent/skills/ptit-ooad-modeling/SKILL.md`.
- Audit & Tài liệu phân tích thiết kế / Báo cáo đồ án: `.agent/skills/se-doc-audit/SKILL.md`; dùng `.agent/skills/se-doc-audit/references/Nhập môn công nghệ phần mềm.pdf` làm tài liệu tham chiếu chuẩn khi tạo và audit tài liệu.

## Dữ liệu và giao diện

- Danh bạ công vụ công khai cho mọi nhân viên: họ tên, email công vụ, chức danh, phòng ban, chi nhánh, quản lý và người phụ trách chi nhánh. Số điện thoại cá nhân, địa chỉ, ngày sinh, chấm công, phép, lương và đơn từ vẫn được bảo vệ.
- Backend là nơi thực thi authorization; không dựa vào UI để bảo vệ dữ liệu.
- Enum hiển thị qua `frontend/src/utils/displayLabels.js` bằng một nhãn tiếng Việt. Enum chưa map hiển thị `Chưa xác định`, không hiện mã kỹ thuật.
- Entity có mã/id và tên: UI hiển thị tên; giữ mã ở value/API/filter hoặc form cấu hình cần mã.
- Role là baseline UI; permission grant hiệu lực quyết định quyền thao tác. Mọi role dùng `WorkspaceLayout`; giữ cấu trúc sidebar và nhóm chức năng hiện hành.

## Tài liệu, memory và changelog

- Trước khi tạo tài liệu, tìm tài liệu hiện có và cập nhật đúng nguồn sự thật. Không tạo bản sao cùng nội dung.
- Memory lưu quyết định, constraint và quy tắc còn hiệu lực; changelog lưu lịch sử thay đổi; issue log lưu triệu chứng, nguyên nhân và cách phòng tái diễn. Cách phân loại nằm ở `memory/README.md`.
- Mọi thay đổi code/tài liệu phải cập nhật changelog module: `core-backend/CHANGELOG.md`, `frontend/CHANGELOG.md`, `ai-service/CHANGELOG.md`; tài liệu/cấu hình chung cập nhật root `CHANGELOG.md`. Thay đổi xuyên module cập nhật các changelog bị ảnh hưởng.
- Khi issue mới hoặc tái diễn được phát hiện, cập nhật issue log; recurrence tăng và prevention phải kiểm tra được. Khi cập nhật issue log, ghi changelog tương ứng.
- Chỉ lập hồ sơ `milestone/milestone-X.md` và cập nhật `milestone/README.md` khi task thực sự thuộc milestone; hồ sơ milestone gồm kiến trúc, thành phần, trách nhiệm, lý do thiết kế và Mermaid sequence/flow.
- Không lưu secret, token, password, dữ liệu khuôn mặt hoặc PII thật trong tài liệu/repository.
- Không commit/PR nếu changelog còn thiếu.
