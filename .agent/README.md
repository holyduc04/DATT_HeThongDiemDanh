# Hướng dẫn agent

## Thứ tự đọc

1. `AGENTS.md` — ranh giới và quy tắc chung.
2. Tài liệu này — định tuyến theo phạm vi.
3. `.agent/ISSUE_LOOP/README.md` và `issue-log.md` — trước khi sửa repository.
4. `memory/README.md` và memory theo miền — khi task chạm quyết định/quy tắc tương ứng.
5. Chỉ đọc hướng dẫn chuyên biệt cần cho task:

| Phạm vi | Tài liệu |
|---|---|
| API/backend contract | `.agent/API/README.md` |
| Backend | `.agent/BE/README.md` |
| Frontend | `.agent/FE/README.md` |
| Role, permission, route, menu | `frontend/src/config/roleUiMap.tsx` |
| Bảo mật | `.agent/SECURITY/README.md` |
| Kiến trúc/database | `.agent/ARCHITECTURE/README.md` |
| Luồng liên module | `.agent/SEQUENCE_DIAGRAM/README.md` |
| UI/design | `.agent/DESIGN/README.md` |
| Xác minh khuôn mặt | `docs/face-verification-memory.md`, `memory/face-verification-policy.md` |
| Xác định & mô hình hóa OOAD | `.agent/skills/ptit-ooad-modeling/SKILL.md` (Actor, UC, Entity, BCE, Sequence, Class) |
| Báo cáo đồ án / Tài liệu PTTK & Audit | `.agent/skills/se-doc-audit/SKILL.md` (ref: `.agent/skills/se-doc-audit/references/Nhập môn công nghệ phần mềm.pdf`) |

## Quy trình làm việc

`Hiểu yêu cầu → tra issue liên quan → đọc contract/quyết định liên quan → sửa đúng phạm vi → audit & xác minh → cập nhật nguồn tài liệu và changelog → bàn giao`

- Mọi thao tác trước khi bàn giao đều bắt buộc có bước audit (đối với tài liệu phân tích thiết kế/báo cáo đồ án dùng `.agent/skills/se-doc-audit/SKILL.md` và tài liệu tham chiếu `.agent/skills/se-doc-audit/references/Nhập môn công nghệ phần mềm.pdf`).
- Với yêu cầu rõ, bắt đầu làm luôn. Hỏi khi thiếu thông tin có thể đổi phạm vi/thiết kế đáng kể hoặc cần quyết định của người dùng.
- Kiểm tra thay đổi sẵn có trước khi sửa; giữ nguyên thay đổi ngoài task.
- Dùng graph cho khám phá cấu trúc code nếu graph đang hoạt động; dùng `rg` cho text/config/literal và xác nhận các vùng graph bỏ qua.
- Chạy kiểm tra phù hợp với rủi ro và phạm vi; báo chính xác lệnh, kết quả và phần chưa kiểm chứng.

## Cập nhật tài liệu

- Tìm nguồn hiện có trước khi tạo file mới; sửa nguồn có thẩm quyền thay vì chép sang file khác.
- Đổi/xóa tài liệu: tìm liên kết và tham chiếu, chuyển nội dung còn hiệu lực về đúng nguồn, cập nhật index, rồi mới xóa.
- Không sửa lịch sử changelog để làm nó giống hiện trạng; thêm entry mới. Loại bỏ tài liệu lỗi thời phải được ghi nhận trong changelog.
- Quyết định lâu dài cập nhật memory; issue phát hiện/cách phòng cập nhật issue log; thay đổi triển khai cập nhật changelog. Không ghi một nội dung vào cả ba nơi.
- Thay đổi flow runtime đáng kể cập nhật sequence diagram hiện có. Chỉ tạo tài liệu mới khi có chủ đề/audience/lifecycle riêng.

Xem `memory/README.md` để biết cách đọc, tạo, sửa, gộp và xóa memory.
## Tài liệu hướng dẫn

1. `AGENTS.md` là quy tắc chung và định tuyến task.
2. `.agent/README.md` chỉ ra thứ tự đọc và tài liệu theo phạm vi.
3. Trước thay đổi repository, đọc `.agent/ISSUE_LOOP/README.md` và tra `issue-log.md`.
4. `memory/README.md` hướng dẫn chọn, cập nhật, gộp và bỏ memory; chỉ mở memory theo miền liên quan.
5. Với khám phá cấu trúc code: nếu `.codegraph/` tồn tại, chạy `codegraph explore` trước grep/đọc file. Nếu MCP codebase-memory khả dụng, xác nhận project/generation, dùng `search_graph`/`trace_path`/`get_code_snippet`, rồi kiểm coverage cho các đường dẫn dùng làm bằng chứng. Khi graph thiếu hoặc task tra literal/config/docs, dùng `rg`/đọc file.
