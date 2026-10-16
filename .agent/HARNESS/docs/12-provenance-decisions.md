# 12. Nguồn tham khảo và quyết định tổng hợp
## Tham khảo
[hoangnb24/repository-harness](https://github.com/hoangnb24/repository-harness) đã được đọc qua GitHub trong cuộc trao đổi: README, AGENTS, docs/HARNESS, docs/WORKFLOW và nội dung skills onboarding, encode-invariant, improve-harness.
Tree revision ghi nhận lúc tham khảo: 485fd4062be1c71b27c1c9e5585ac4cd2faa7e06. Các file trước đó được đọc qua main; không khẳng định mọi nội dung đã đọc đều được pin vào revision này hoặc đã audit toàn bộ repo.

## Điều kế thừa về tư tưởng
Repository là system of record; context nhỏ và có nguồn; phân biệt authority với observed behavior; kiểm chứng theo claim; không bịa runtime/commands; skill upstream có explicit invocation; improvement cần baseline và rerun.

## Phần mở rộng theo yêu cầu người dùng
Repo tham khảo mô tả một repository protocol, không tự nhận là agent orchestrator. Orchestration đa agent, SDLC gates, worker standards, review loop, learning analyst và UX presentation trong gói là thiết kế mở rộng theo trao đổi, không phải tính năng sẵn có được gán cho upstream.

## Giải quyết mâu thuẫn bản nháp trước
- Coder được viết unit tests; QA có kiểm chứng độc lập.
- Orchestrator kiểm hồ sơ gate, không tự làm chuyên môn.
- Chỉ thêm skill thực khi được cài và validate; playbook không đồng nghĩa skill callable.
- Root agents Markdown không tự đăng ký runtime.
- .harness/skills là đường dẫn từng dùng ở bản nháp, không được quảng bá là chuẩn discovery Codex.
- Script regex cũ chỉ là structural check; không chứng minh workflow chạy.
- Không copy config sandbox của cuộc hội thoại vào bộ ZIP.
- “Không tái phạm” là mục tiêu giảm rủi ro, không lời bảo đảm tuyệt đối.

## Phạm vi bộ này
Tài liệu được viết lại và tổng hợp; không bundle code installer/updater hoặc copy nguyên skill upstream. Ví dụ là giả định minh họa, không phải test results của ứng dụng thực.
