id: PHY-38
title: DestructibleComponent inspector
status: done
priority: P1
assignee: skate-physics
deps: ECS-29
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (QA-20 gap, docs/design/QA-20.md) 15 serialized fields with no keys (mode, integrity, impactThreshold, fractureSource, brokenPrefab picker, fractureSeed `Long`, ...); `broken` is runtime state and becomes `@Transient`.
- Done when: every listed field is shown, editable with the right widget and range, tooltipped and translated (EN+FR); its entries leave `src/test/resources/architecture/component-inspector-allowlist.txt`; tests.
- Sent back 2026-11-28 (rule 12): no scene has a DestructibleComponent, so the inspector cannot be tested without building one by hand. Add a labeled demo object in the Feature Showcase.
