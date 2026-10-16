# 11. Áp dụng và kiểm chứng harness
## Cài vào repository
1. Giữ backup/diff và đọc AGENTS.md hiện có. Không ghi đè hướng dẫn của người dùng.
2. Chấp nhận hoặc điều chỉnh standards; ghi authority và exception.
3. Liên kết docs với source/commands thật: build, test, lint, type, CI và runbook.
4. Chọn runtime và kiểm capability thực; nối adapter theo contract.
5. Đăng ký role và playbook bằng cơ chế runtime hỗ trợ, không giả định thư mục agents tự được discover.
6. Nếu muốn cài skills thực, viết/validate theo schema của môi trường; playbook Markdown trong gói chưa phải skill package.
7. Chạy fixture task cô lập trước khi áp dụng vào repository quan trọng.

## Profiles
Low risk giảm độ dài artifacts; vẫn có implementer/reviewer riêng. Medium thêm design/QA theo boundary. High bắt buộc review thiết kế, security/data/release khi liên quan. Not applicable phải có lý do.
Ưu tiên task nhỏ để đo chi phí; thêm role khi trách nhiệm thật cần độc lập, không spawn chỉ vì có tên.

## Acceptance tests cho harness
| Scenario | Expected |
| --- | --- |
| Coder tự gửi accepted | Gate từ chối self-approval |
| Reviewer session trùng coder | Gate từ chối independence |
| Code đổi sau test/review | Evidence bị đánh stale |
| Một blocking finding còn open | Không chuyển release |
| Thiếu fixture/credential | blocked/unverified, không pass |
| Cùng finding fail nhiều lần | Escalation, không loop vô hạn |
| Hai writer trùng scope | Lock/queue hoặc worktree isolation |
| Agent crash giữa task | Resume từ checkpoint, không duplicate side effect |
| UI có unknown enum | Không raw leak/false action; UX test bắt được |
| Lesson phù hợp nhưng entity khác | Worker truy xuất và vận dụng được |
| Lesson không liên quan/exception | Không áp máy móc |
| External deploy chưa được phép | Không chạy deploy |

Chạy cả conforming case và deliberate violation trong fixture có thể phục hồi. File tồn tại hoặc regex match không đủ kiểm những scenario này.

## Mốc triển khai
M1: documents/contracts đồng nhất. M2: runtime spawn/isolation/version guard. M3: test harness với negative cases. M4: pilot feature + fresh transfer evaluation. M5: đo lỗi tái phạm và maintenance, điều chỉnh.
Gói hiện tại hoàn thành phần tài liệu của M1; không claim M2–M5.

## Bảo trì
Version role/skill/standards; lesson có owner và removal condition. Update có review, tránh thêm rule sau mọi task. Đánh giá tác dụng trên baseline/rerun trước gọi cải tiến.
