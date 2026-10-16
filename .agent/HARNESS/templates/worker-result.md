# Worker result
```yaml
task_id: TASK-001
attempt_id: ATTEMPT-01
actor_id: "<actual session ID>"
role: "<assigned role>"
status: ready_for_review
input_revision: "<snapshot>"
output_revision: "<snapshot or unchanged>"
artifacts: []
claims: []
checks: []
findings: []
lesson_applicability: []
limitations: []
next_owner: "<role>"
```
Claims: statement, classification, source. Checks: command, environment, revision, expected/actual, status, evidence. Không lưu secret.
