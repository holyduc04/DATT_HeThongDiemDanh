# 03. Hợp đồng worker và handoff
## Đầu vào tối thiểu
Task ID, role, goal, AC, authority sources, revision/snapshot, input artifacts và hashes, read/write scope, skills/playbooks, related lessons, dependencies, budget/timeout, required output và stop conditions.

## Cách bắt đầu
1. Xác nhận input revision và artifact còn hợp lệ.
2. Đọc role và chuẩn có điều kiện kích hoạt phù hợp.
3. Tìm lessons theo cơ chế: resource access, retries, state transitions, external data, rendering...
4. Ghi assumptions quan trọng; không yêu cầu xuất toàn bộ suy nghĩ nội bộ.
5. Nếu thiếu dữ kiện trọng yếu, trả blocked với câu hỏi nhỏ nhất.

## Đầu ra
Result gồm actor/session, input/output revision, artifact paths + digests, claims có nguồn, checks và exit status thực, findings, limitations, lesson applicability và next owner. Không lưu secrets/raw production payload vào evidence.

## Trạng thái
- ready_for_review: producer bàn giao, chưa được accept.
- changes_required: reviewer yêu cầu sửa.
- blocked: thiếu authority/capability/quyền.
- accepted: reviewer có trách nhiệm xác nhận; tác giả không tự accept.
- not_applicable: stage không áp dụng, có lý do và owner xác nhận.
- stale: kết quả thuộc snapshot cũ hoặc assumption đã đổi.

## Đánh giá kỹ thuật và đánh giá worker
Engineering standards là điều code phải tuân thủ; worker contract là cách chứng minh đã làm. Không lấy điểm trung bình để bù lỗi bảo mật blocking. Mỗi finding cần scope, điều kiện, impact và evidence, tránh lời phán “vi phạm SOLID” không giải thích.

## Handoff nguyên vẹn
Orchestrator chuyển packet gốc cùng source artifacts. Tóm tắt hỗ trợ tìm kiếm nhưng không thay evidence gốc. Receiver kiểm version trước thực hiện. Nếu một worker bị cancel, output chưa accept không trở thành đầu vào đáng tin cậy.
