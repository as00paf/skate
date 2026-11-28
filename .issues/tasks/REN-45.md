id: REN-45
title: Post-processing panel
status: doing
priority: P1
assignee: skate-render
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (EDT-106 audit, `docs/design/EDT-106.md`; UI written by the owner, reviewed by skate-editor): a post-processing panel; design note first: where the values live (per scene on `EnvironmentComponent` or a new scene component, or per project) and how they combine with the quality preset.
- Done when: The note is approved; every post effect is editable with undo; tests.
- Decision (human, 2026-11-18): project defaults with a per-scene override.
