# Issue Loop — Vòng lặp ghi nhận và phòng tránh lỗi

## Mục đích

Issue Loop là bộ nhớ bắt buộc cho các lỗi, workaround, nguyên nhân và cách phòng tránh đã được phát hiện trong quá trình làm dự án. Mục tiêu là để agent/người phát triển không lặp lại cùng một lỗi ở các task sau.

## Quy định bắt buộc trước khi coding

Trước mỗi task có thay đổi code, tài liệu, API, database hoặc cấu hình:

1. Đọc `AGENTS.md`.
2. Đọc `memory/memory-required.md`.
3. Đọc file này.
4. Đọc `.agent/ISSUE_LOOP/issue-log.md` và lọc theo module, keyword, công nghệ hoặc loại task đang làm.
5. Nếu issue đã có cách xử lý, áp dụng cách đó trước khi thử hướng mới.
6. Nếu issue đã lặp lại, phải ghi rõ `Recurrence` và bổ sung biện pháp ngăn tái diễn trong cùng entry.

Không được bắt đầu coding khi chưa hoàn thành bước đọc Issue Loop. Với task chỉ trả lời/phân tích không thay đổi repository, có thể đọc ở mức cần thiết nhưng vẫn phải tra cứu nếu câu hỏi liên quan issue đã biết.

## Quy trình vòng lặp

```text
READ -> MATCH -> PLAN -> CODE -> VERIFY -> RECORD -> PREVENT
  ^                                             |
  └────────────── đọc lại ở task kế tiếp ───────┘
```

- `READ`: đọc các issue cùng module và các issue `Open`, `Workaround`, `Recurring`.
- `MATCH`: đối chiếu `Tags`, `Symptom`, `Root cause`, `Prevention`; không tạo issue trùng.
- `PLAN`: ghi issue liên quan vào kế hoạch task, ví dụ `Đã kiểm tra IL-004`.
- `CODE`: triển khai theo nguyên nhân và prevention đã biết.
- `VERIFY`: chạy test, lint, build, Playwright, API contract hoặc kiểm tra log phù hợp.
- `RECORD`: ghi issue mới hoặc phát hiện mới trong cùng task.
- `PREVENT`: mọi issue `Resolved` phải có biện pháp phòng tránh kiểm tra được.

## Trạng thái issue

- `Open`: đã ghi nhận nhưng chưa có cách xử lý hoàn chỉnh.
- `Investigating`: đang xác minh nguyên nhân.
- `Workaround`: có cách tránh tạm thời nhưng chưa xử lý gốc.
- `Resolved`: đã xử lý và có bằng chứng verify.
- `Recurring`: lỗi tái diễn; bắt buộc bổ sung prevention mạnh hơn.
- `Obsolete`: không còn áp dụng vì kiến trúc/công nghệ đã thay đổi.

## Quy tắc ghi issue

- Mỗi issue có ID tăng dần dạng `IL-001`.
- Không ghi secret, token, password, PII hoặc dữ liệu khuôn mặt thật.
- Phân biệt rõ `Observed`, `Verified root cause` và `Hypothesis`.
- Nếu lỗi do môi trường bên ngoài, ghi rõ boundary và không tự đánh dấu module đã sửa.
- Nếu cùng một lỗi xuất hiện lần thứ hai, tăng `Recurrence`, ghi task gây tái diễn và cập nhật prevention.
- Issue thay đổi convention hoặc quyết định lâu dài phải đồng bộ vào `memory/`.
- Mọi thay đổi `issue-log.md` phải được ghi vào changelog tương ứng.

## Mẫu issue

```markdown
## IL-XXX — Tiêu đề ngắn

- Status: Open | Investigating | Workaround | Resolved | Recurring | Obsolete
- Severity: Low | Medium | High | Critical
- Module: frontend | core-backend | ai-face-service | docs | infrastructure
- Tags: `keyword-1`, `keyword-2`
- First seen: YYYY-MM-DD
- Last seen: YYYY-MM-DD
- Recurrence: 0
- Owner/agent: tên agent hoặc người xử lý

### Symptom
- Triệu chứng quan sát được, route/command/context liên quan.

### Reproduction
- Các bước tái hiện và điều kiện môi trường.

### Root cause
- Verified root cause: nguyên nhân đã có bằng chứng.
- Hypothesis: giả thuyết chưa xác minh, nếu có.

### Resolution / workaround
- Cách xử lý hoặc workaround hiện tại.

### Prevention
- Biện pháp cụ thể để không lặp lại.

### Verification
- Test/log/build/API check đã chạy và kết quả.

### History
- YYYY-MM-DD: thay đổi trạng thái, recurrence hoặc phát hiện mới.
```

## Definition of Done liên quan Issue Loop

- [ ] Đã đọc Issue Loop trước khi coding.
- [ ] Đã tra cứu issue theo module/tag.
- [ ] Issue mới hoặc phát hiện mới đã được ghi lại.
- [ ] Issue tái diễn đã tăng `Recurrence` và có prevention mới.
- [ ] Đã ghi bằng chứng verification.
- [ ] Changelog đã cập nhật.
