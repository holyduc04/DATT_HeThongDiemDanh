# Issue Loop

Sổ issue là nguồn sự thật cho lỗi đã gặp, nguyên nhân, cách xử lý và biện pháp tránh tái diễn. Quy trình này áp dụng trước mọi thay đổi repository.

## Trước khi sửa

1. Lọc `.agent/ISSUE_LOOP/issue-log.md` theo module, tag và triệu chứng.
2. Đọc các issue còn liên quan, gồm `Open`, `Investigating`, `Workaround`, `Recurring` và các issue `Resolved` có prevention áp dụng được.
3. Đưa issue liên quan vào quyết định triển khai; không lặp workaround đã biết.

Task chỉ phân tích không sửa repository không cần ghi issue mới, trừ khi phát hiện nguyên nhân hoặc recurrence có giá trị phòng ngừa.

## Khi cập nhật sổ

- Tạo ID tăng dần `IL-XXX`; kiểm tra trùng symptom/root cause trước khi thêm.
- Ghi riêng điều đã quan sát, nguyên nhân đã xác minh và giả thuyết chưa xác minh.
- Lỗi tái diễn: tăng `Recurrence`, ghi task và thêm prevention có thể kiểm tra.
- Lỗi do hệ thống ngoài phạm vi: nêu rõ boundary và module chịu trách nhiệm.
- `Resolved` cần bằng chứng xác minh; `Obsolete` cần lý do không còn áp dụng.
- Thay đổi issue log phải có entry changelog ở module/root tương ứng. Quyết định lâu dài được ghi vào memory theo `memory/README.md`.
- Không ghi secret, token, password, PII hoặc dữ liệu khuôn mặt thật.

## Trạng thái

`Open` — chưa xử lý; `Investigating` — đang xác minh; `Workaround` — có cách tránh tạm; `Resolved` — xử lý và xác minh; `Recurring` — tái diễn, cần recurrence/prevention; `Obsolete` — không còn áp dụng.

## Mẫu entry

```markdown
## IL-XXX — Tiêu đề ngắn

- Status: Open | Investigating | Workaround | Resolved | Recurring | Obsolete
- Severity: Low | Medium | High | Critical
- Module: frontend | core-backend | ai-face-service | docs | infrastructure
- Tags: `tag-1`, `tag-2`
- First seen: YYYY-MM-DD
- Last seen: YYYY-MM-DD
- Recurrence: 0

### Symptom
### Reproduction
### Root cause
- Verified:
- Hypothesis:
### Resolution / workaround
### Prevention
### Verification
### History
```
