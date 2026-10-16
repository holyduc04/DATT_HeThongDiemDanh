# 01. Kiến trúc
## Ba lớp và ranh giới trách nhiệm
| Lớp | Thành phần | Trách nhiệm |
| --- | --- | --- |
| Điều phối | Orchestrator, gate evaluator | Xếp task, chuyển packet, kiểm dependency và version |
| Chuyên môn | Worker sessions độc lập | Phân tích, thiết kế, implement, kiểm thử, review |
| Thực thi | Runtime adapter, sandbox, artifact store | Spawn thật, quyền thực, lock, persistence, audit |

```mermaid
flowchart TD
    U["Người dùng và authority"] --> O["Orchestrator"]
    O --> G["Gate evaluator"]
    O --> A["Runtime adapter"]
    A --> W["Worker sessions độc lập"]
    W --> S["Sandbox và worktree"]
    W --> P["Artifact store theo revision"]
    P --> G
    G --> O
    P --> L["Lessons đã xác minh"]
    L --> O
```

Artifact store lưu đường dẫn và digest, không cần database mới nếu repo-native files đủ. Các thao tác trạng thái nguyên tử, lock và isolation thuộc runtime chứ không thuộc lời hứa của prompt.

## Quy trình chuyên môn
```mermaid
flowchart TD
    D["Discovery"] --> R["Requirements analyst"]
    R --> X["Product/UX designer khi có giao diện"]
    R --> A["Architect"]
    X --> A
    A --> V["Design reviewer độc lập"]
    V -->|Sửa thiết kế| A
    V -->|Đạt| P["Planner"]
    P --> I["Implementer"]
    I --> Q["QA"]
    I --> C["Code reviewer"]
    I --> S["Security reviewer"]
    I --> U["UX reviewer khi có nội dung"]
    Q --> G["Gate trên snapshot tích hợp"]
    C --> G
    S --> G
    U --> G
    G -->|Cần sửa| I
    G -->|Đạt| M["Release manager"]
```

Đường tuần tự là mặc định. QA có thể thiết kế test sớm từ requirements, nhưng chỉ xác nhận code sau khi nhận snapshot. Hình minh họa quan hệ phụ thuộc, không yêu cầu spawn đồng thời tất cả worker.

## Độc lập nghĩa là gì?
Mỗi worker có session ID riêng, role contract, input packet và result riêng. Architect không đồng thời là design reviewer của cùng thiết kế; coder không là code reviewer của cùng diff. Reviewer đọc cả yêu cầu gốc, snapshot và evidence, không chỉ narrative của coder.

Nhiều worker cùng model vẫn có thể mắc lỗi tương quan. Độc lập session hỗ trợ phân công và tránh tự phê duyệt, không bảo đảm review đúng. Mechanical tests và authority vẫn cần thiết.

## Các boundary
- User quyết định product policy còn thiếu và external action ngoài authorization.
- Orchestrator chọn routing, không tự viết solution hoặc kết luận review thay worker.
- QA được sửa test trong scope; coder được thêm unit test. Không edit đồng thời file chung.
- Learning analyst tạo candidate lesson; learning reviewer xác minh trước promotion.
- Release manager đánh giá readiness; deploy runner chỉ thao tác khi đã được cấp quyền.
