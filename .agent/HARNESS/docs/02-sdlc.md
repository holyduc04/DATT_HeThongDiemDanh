# 02. SDLC và quality gates
## Đánh giá rủi ro
Xét dữ liệu/quyền, blast radius, khả năng rollback, độ không chắc chắn, public contract và vận hành. Số dòng code không đo được rủi ro.
- Low: nội dung hoặc thay đổi nhỏ không ảnh hưởng quyền/dữ liệu/contract.
- Medium: feature hoặc bug fix ở phạm vi đã hiểu.
- High: auth, payment, migration, public API, production config hoặc khó phục hồi.

Mọi thay đổi code đều có implementer và reviewer khác session. Có thể giảm độ dài tài liệu cho low risk, không giả lập tính độc lập. Stage không liên quan được đánh dấu not_applicable có lý do, không gọi pass.

## Gate và output
| Gate | Producer | Người kiểm tra độc lập | Output và điều kiện |
| --- | --- | --- | --- |
| G1 hiểu repo | Discovery | Analyst | Luồng code, authority, capability gaps có nguồn |
| G2 yêu cầu | Analyst | Architect; user nếu thiếu quyết định | Use case, AC, non-goal, NFR không mâu thuẫn |
| G3 thiết kế | Architect + UX designer | Design reviewer | Contract, dữ liệu, failure, UI mapping và recovery phù hợp |
| G4 kế hoạch | Planner | Orchestrator kiểm cấu trúc | Work packages có owner, scope, dependency, evidence |
| G5 implementation | Coder | QA và reviewers | Diff đúng plan trên revision định danh |
| G6 verification | QA và reviewers | Orchestrator kiểm hồ sơ gate | AC trọng yếu đủ proof; không còn blocking finding |
| G7 release | Release manager | Orchestrator đối chiếu authorization | Rollout/recovery rõ; external action đúng quyền |

Orchestrator kiểm tính đầy đủ, provenance và điều kiện gate; không thay specialist đánh giá chuyên môn bằng cảm tính.

## Công việc theo pha
### Discovery
Capture revision và thay đổi sẵn có. Đọc map, manifests, focused code và tests. Tìm command thật. Trace entrypoint → service → persistence/external call → output. Không nhầm default config với policy.

### Requirements
Mỗi AC phải có observable outcome. Nêu actor, quyền, luồng chính/lỗi, dữ liệu và non-goals. NFR phải có mục tiêu hoặc ghi unresolved, không tự đặt latency/SLO nghiệp vụ.

### Design
Thiết kế trách nhiệm, interface, error semantics, data lifecycle, concurrency, trust boundary, observability, migration và UI states khi liên quan. So sánh phương án thực sự khác biệt; lưu ADR cho quyết định lâu dài. Design reviewer thử phản ví dụ trước coding.

### Plan và build
Chia theo boundary kiểm chứng được. Nếu phát hiện contract không khả thi, coder quay lại design; không âm thầm đổi requirements. Mỗi integration tạo snapshot mới.

### Verify và release
QA truy test về AC. Review findings gắn revision. Thay đổi sau review làm evidence liên quan stale. Release là bước riêng, không tự publish vì test xanh.

## Routing khi thất bại
| Dấu hiệu | Owner tiếp nhận |
| --- | --- |
| Policy/AC mơ hồ | Analyst và người dùng |
| Contract/kiến trúc sai | Architect rồi design reviewer |
| Logic implementation sai | Coder rồi QA/reviewer |
| Fixture/assertion sai | QA, với review test độc lập khi cần |
| Thiếu môi trường/quyền | Orchestrator báo blocker |
| Nội dung khó hiểu/lộ enum | UX designer, coder, UX reviewer |
| Lỗi lặp lại | Learning analyst sau xác minh nguyên nhân |
