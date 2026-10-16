# Worker registry

Mỗi role cần session/task riêng khi được kích hoạt; registry này không tự spawn runtime. Theo [worker contract](../docs/03-worker-contract.md). Orchestrator có thể chạy tuần tự khi capacity thấp; không gộp tác giả và reviewer của cùng artifact.

| Role | Profile | Playbook |
| --- | --- | --- |
| Orchestrator | [orchestrator](orchestrator.md) | [orchestration](../playbooks/orchestration.md) |
| Discovery | [discovery](discovery.md) | [repository-discovery](../playbooks/repository-discovery.md) |
| Requirements analyst | [requirements-analyst](requirements-analyst.md) | [requirements-analysis](../playbooks/requirements-analysis.md) |
| Product/UX designer | [product-ux-designer](product-ux-designer.md) | [product-presentation](../playbooks/product-presentation.md) |
| Architect | [architect](architect.md) | [software-design](../playbooks/software-design.md) |
| Design reviewer | [design-reviewer](design-reviewer.md) | [design-review](../playbooks/design-review.md) |
| Planner | [planner](planner.md) | [implementation-planning](../playbooks/implementation-planning.md) |
| Implementer / Coder | [implementer](implementer.md) | [implementation-and-debugging](../playbooks/implementation-and-debugging.md) |
| QA / Tester | [qa](qa.md) | [test-design](../playbooks/test-design.md) |
| Code reviewer | [code-reviewer](code-reviewer.md) | [code-review](../playbooks/code-review.md) |
| Security reviewer | [security-reviewer](security-reviewer.md) | [threat-modeling](../playbooks/threat-modeling.md) |
| UX/content reviewer | [ux-content-reviewer](ux-content-reviewer.md) | [ux-review](../playbooks/ux-review.md) |
| Release manager | [release-manager](release-manager.md) | [release-readiness](../playbooks/release-readiness.md) |
| Learning analyst | [learning-analyst](learning-analyst.md) | [causal-learning](../playbooks/causal-learning.md) |
| Learning reviewer | [learning-reviewer](learning-reviewer.md) | [lesson-validation](../playbooks/lesson-validation.md) |
