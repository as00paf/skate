id: PHY-39
title: VehicleComponent and JointComponent inspector
status: doing
priority: P2
assignee: skate-physics
deps: ECS-29
note: 
created: 2026-11-28
updated: 2026-12-06
---
- Do: (QA-20 gap, docs/design/QA-20.md) `VehicleComponent.wheels` (`WheelConfig` list) has no editor and suspension/engine/brake/steer/tyre fields have no keys; `JointComponent.connectedBodyGuid` needs a label, tooltip and GameObject picker.
- Done when: every listed field is shown, editable with the right widget and range, tooltipped and translated (EN+FR); its entries leave `src/test/resources/architecture/component-inspector-allowlist.txt`; tests.
