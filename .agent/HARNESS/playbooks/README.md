# Skill và playbook chuyên môn
Các tài liệu ở đây mô tả phương pháp tương đương skill cần xây dựng. Chúng chưa có packaging/registration cho Codex, không có SKILL.md callable, không phải một bộ skill đã cài.
Agent là owner trách nhiệm; skill/playbook là cách thực hiện. Skill không cấp thêm quyền.

## Routing
Playbook được Orchestrator gán theo role và trigger sau khi repo chấp nhận protocol. Upstream onboard-repository, encode-invariant, improve-harness vẫn giữ explicit-only nếu được cài từ upstream; không tự kích hoạt chúng chỉ vì giống chủ đề.
Nếu thiếu skill executable: có thể dùng playbook bằng đọc tài liệu trong phạm vi cho phép và ghi mode=manual_protocol; không claim tool/skill đã chạy.

## Catalog
- [Điều phối](orchestration.md): Task cần nhiều chuyên môn hoặc independent verification.
- [Khám phá repository](repository-discovery.md): Repo lạ hoặc boundary chưa hiểu.
- [Phân tích yêu cầu](requirements-analysis.md): Yêu cầu mới, mâu thuẫn hoặc acceptance chưa rõ.
- [Thiết kế thông tin và nội dung](product-presentation.md): UI/email/export/notification/error user-facing.
- [Thiết kế phần mềm](software-design.md): Behavior mới hoặc contract/data/security boundary đổi.
- [Review thiết kế](design-review.md): Design sẵn sàng trước build.
- [Lập kế hoạch](implementation-planning.md): Requirements/design đủ rõ.
- [Triển khai và tìm nguyên nhân](implementation-and-debugging.md): Work package code hoặc verified defect.
- [Thiết kế kiểm thử](test-design.md): Requirements có observable behavior.
- [Review code](code-review.md): Exact implementation snapshot cần xác nhận.
- [Mô hình đe dọa](threat-modeling.md): Assets/trust boundary/permission thay đổi.
- [Review nội dung production](ux-review.md): User-facing feature sẵn để quan sát.
- [Đánh giá release](release-readiness.md): Deploy/config/migration có tác động.
- [Suy luận bài học tổng quát](causal-learning.md): Verified finding cho thấy risk tái diễn.
- [Kiểm chứng bài học](lesson-validation.md): Candidate lesson cần promotion.

## Tiêu chuẩn khi đóng thành skill thực
Name/description chính xác; trigger; prerequisites; steps; artifact contract; examples; stop conditions; permission boundaries; verification. Pin version và read dependencies theo skill loader. Kiểm schema/discovery với môi trường đích trước dùng. Không bundle secrets hoặc install scripts không được review.
