# 10. Release, observability và recovery
## Readiness
Xác định artifact/revision, config/secret prerequisites, migration order, compatibility window, owners, health signals, rollback conditions. Unit tests pass không đủ chứng minh production readiness.

## Rollout
Theo runbook của repo. Dùng staged rollout/feature flag khi phù hợp; không tự thêm hạ tầng nếu không cần. Đo error, latency và business signal liên quan; threshold lấy từ authority, không bịa.
Deploy thực cần authorization đã có cho target/environment cụ thể. Readiness accepted không tự cấp quyền deploy.

## Migration
Khi cần compatibility giữa phiên bản, cân nhắc expand → migrate/backfill → contract. Kiểm idempotency/resume và partial failure. Down migration làm mất dữ liệu không được gọi “reversible”; recovery có thể là backup restore hoặc compensating change.

## Recovery
Trigger, người chịu trách nhiệm, thao tác cụ thể, xác minh sau recovery và escalation. Revert code không hoàn tác email đã gửi, payment hay dữ liệu đã biến đổi.

## Handoff
Scope, tested revision, gates, commands/results, remaining risks, rollout status, monitoring, recovery và unverified limitations. “Đã tạo CI file” không phải “đã deploy”.
