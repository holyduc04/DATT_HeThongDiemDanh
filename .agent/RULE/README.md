# Project Working Rules

## Issue Loop bắt buộc

- Trước mọi task có coding, đọc `.agent/ISSUE_LOOP/README.md` và `.agent/ISSUE_LOOP/issue-log.md`.
- Tra cứu issue theo module/tag trước khi lập kế hoạch; không lặp lại workaround hoặc lỗi đã biết.
- Khi gặp issue mới hoặc issue tái diễn, cập nhật issue log ngay trong task; nếu tái diễn phải tăng `Recurrence` và bổ sung prevention.
- Definition of Done phải có bằng chứng verification và changelog cho thay đổi issue log.

## Bắt buộc

1. Mọi phản hồi với user bằng tiếng Việt.
2. Đọc `AGENTS.md`, `memory/memory-required.md` và tài liệu `.agent` liên quan trước khi làm.
3. Mọi thay đổi code/tài liệu phải cập nhật changelog đúng module và root nếu là convention chung.
4. Không sửa `openapi.yaml/json` thủ công.
5. Không commit/PR nếu changelog chưa cập nhật.
6. Không ghi secret, token, password, face encoding hoặc PII thật vào repo.
7. Khi thay đổi architectural decision, convention, security constraint hoặc flow quan trọng: cập nhật `memory/`.

## Quy trình task

```text
Understand -> Inspect contract -> Plan scope -> Change -> Verify -> Document -> Handoff
```

- Search code ưu tiên CodeGraph/codebase-memory nếu có; fallback `rg` cho literal/config.
- Chẩn đoán không tự ý sửa nếu user chỉ yêu cầu phân tích.
- Task thay đổi phải test/build tương xứng rủi ro.
- Agent Review khi đánh giá bắt buộc phải tự sinh 2 nhóm test case độc lập: 5-10 test case theo script của coder và 5-10 test case vượt ra ngoài script (adversarial/edge-case).
- Bảo vệ thay đổi có sẵn của user; không reset/checkout destructive.

## Definition of Done

- [ ] Chức năng đúng scope.
- [ ] API contract không bị suy diễn hoặc sửa tay.
- [ ] UI không lộ enum kỹ thuật; label map tiếng Việt.
- [ ] UI không ghép mã với tên; entity có mã và tên chỉ hiển thị tên trong danh sách/select/chi tiết.
- [ ] Security/access control đã kiểm tra.
- [ ] Test/lint/build phù hợp đã chạy; Agent Review có bằng chứng 5-10 test case ngoài script đạt 100% PASS.
- [ ] Sequence/architecture docs cập nhật nếu flow/boundary thay đổi.
- [ ] Changelog và memory đã cập nhật khi cần.
- [ ] Báo rõ file, verification và pending.

## Không làm

- Không hardcode API contract trong nhiều page.
- Không dùng raw backend error/enum làm UI label.
- Không coi lỗi AI/network là xác minh thành công.
- Không xóa dữ liệu/migration/schema nếu chưa xác định target và khả năng khôi phục.
