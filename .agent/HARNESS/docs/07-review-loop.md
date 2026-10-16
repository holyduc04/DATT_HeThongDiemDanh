# 07. Review, sửa lỗi và escalation
```mermaid
flowchart TD
    C["Coder snapshot"] --> R["Reviewer độc lập"]
    R --> F{"Finding bắt buộc sửa?"}
    F -->|Có| L["Ghi finding và evidence"]
    L --> D["Phân loại nguyên nhân"]
    D --> X["Owner sửa đúng lớp"]
    X --> Q["QA hồi quy"]
    Q -->|Fail| X
    Q -->|Pass| R
    F -->|Không còn hoặc risk đã được owner chấp nhận| A["Accept đúng revision"]
    A --> M["Candidate lesson khi hữu ích"]
```

## Finding lifecycle
```mermaid
stateDiagram-v2
    [*] --> open
    open --> disputed: Coder cung cấp phản chứng
    disputed --> open: Reviewer xác nhận lỗi
    disputed --> dismissed: Reviewer xác nhận không phải lỗi
    open --> in_progress
    in_progress --> fixed_pending_verification
    fixed_pending_verification --> reopened: Verification fail
    reopened --> in_progress
    fixed_pending_verification --> verified: QA và reviewer xác nhận
    verified --> closed: Evidence đầy đủ
```

Coder không tự đóng finding. Disputed không đồng nghĩa hết blocker. Severity phải dựa impact/likelihood, không theo cảm giác. Một reviewer sai có thể bị bác bằng source/evidence; cần reviewer thứ hai nếu bế tắc.

## Finding tối thiểu
ID, task, reviewed revision, category, severity, location, triggering condition, expected authority, actual evidence, impact, owner, root cause, fix revision, regression evidence, verified_by và status. Không chứa raw secret/PII.

## Vòng sửa
Orchestrator gửi packet nguyên vẹn. Coder phân tích reproduction → hypotheses → kiểm tra → root cause → smallest fix. QA phân biệt lỗi ứng dụng/test/môi trường. Reviewer kiểm lại phiên bản mới, không chỉ nhận lời “đã sửa”.

## Giới hạn vòng lặp
Đề xuất ban đầu: sau 2 lần fix cùng finding vẫn fail, phân tích root cause độc lập; sau 3 vòng không tiến triển, blocked để xét lại design/authority/environment. Đây là default cấu hình của bộ đặc tả, không phải quy luật bắt buộc mọi repo.
Timeout/token budget không được dùng để auto-pass. Khi hết budget: checkpoint và báo phần thiếu.

## Điều kiện kết thúc
Không còn actionable blocker; AC trọng yếu đủ proof; findings khác đã xử lý hoặc có quyết định chấp nhận rủi ro đúng owner. Nếu snapshot thay đổi, đánh dấu checks/reviews bị ảnh hưởng stale và rerun có căn cứ.

## Root cause routing
Sai AC → Analyst; sai design → Architect; code defect → Coder; test defect → QA; sai label/mapping → UX + Coder; thiếu environment → Orchestrator.
