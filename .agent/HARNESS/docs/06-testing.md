# 06. Kiểm thử và evidence
## Chiến lược
Test từ requirements và risks, không chỉ đọc code để lặp implementation. Chọn layer thấp nhất chứng minh behavior, thêm integration/E2E cho boundary/composition. Coder được viết unit tests; QA phải có đánh giá riêng.

| Thay đổi | Proof tối thiểu phù hợp |
| --- | --- |
| Logic thuần | Happy, equivalence partitions, boundary, error |
| Business rules nhiều điều kiện | Decision table, cases mâu thuẫn |
| Workflow | State-transition tests, transition bị cấm |
| API | Schema, validation, authz, persistence/errors |
| UI | Mapping, states, actions, accessibility, critical journey |
| Migration | Known fixtures, data preservation, compatibility/recovery |
| Retry/concurrency | Duplicate, race, timeout và partial success |
| Security | Abuse case tại boundary liên quan |

Không bắt every task có E2E hoặc coverage tùy ý. Coverage là chỉ báo vùng thiếu, không là chứng minh đúng.

## Test quality
Deterministic khi khả thi; isolated fixture và cleanup; không dùng production PII/secrets. Assertion khớp AC. Mock external boundary, không mock behavior cần chứng minh. Nếu flaky, điều tra nguyên nhân; rerun xanh không xóa lần fail.

## Regression
Tái hiện lỗi trên baseline trước sửa nếu an toàn/khả thi, rồi pass trên fix. Dùng fixture/worktree cô lập, không revert user files hoặc inject lỗi vào production. Nếu không có môi trường baseline, ghi thiếu bằng chứng thay vì claim red-to-green.

## Evidence ledger
AC ID | command/check | revision | environment | expected | actual | status | evidence path | limitation.
Not run, unavailable, fail, pass và inconclusive khác nhau. Không biến static structure check thành runtime proof.

## Kiểm tra enforcement
Local command, hook, CI definition, observed CI run, required branch check là năm mức khác nhau. Không có bằng chứng branch protection thì ghi unverified.

## Snapshot tích hợp
Tests của worker branch chưa chứng minh integrated snapshot. Sau tích hợp, chạy checks có thể ảnh hưởng và review lại diff liên quan. Lưu exact revision của bản bàn giao.
