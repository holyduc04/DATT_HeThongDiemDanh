# Worker input packet
Schema minh họa; runtime cần implement validation.
```yaml
task_id: TASK-001
attempt_id: ATTEMPT-01
role: code-reviewer
objective: Review implementation theo AC
input_revision: "<immutable snapshot>"
authority_sources: ["<repo path và version>"]
acceptance_criteria: [AC-01]
input_artifacts:
  - path: "<design path>"
    digest: "<computed digest>"
read_scope: ["<assigned paths>"]
write_scope: []
playbooks: [code-review]
related_lessons: ["<id@version>"]
dependencies: ["<accepted packet ID>"]
required_outputs: [findings, evidence, limitations]
budget:
  max_attempts: "<configured>"
stop_conditions:
  - revision_drift
  - unresolved_authority
  - missing_capability
```
