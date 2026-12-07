id: PHY-32
title: Vehicle wheel offsets: viewport handles
status: doing
priority: P2
assignee: skate-physics
deps: EDT-107
note: 
created: 2026-11-28
updated: 2026-12-06
---
- Do: (EDT-106 audit, `docs/design/EDT-106.md`; UI written by the owner, reviewed by skate-editor): add / remove wheels, viewport handles for wheel offsets.
- Done when: Wheels are edited in the inspector and viewport with undo; tests.
- Narrowed 2026-12-07 (skate-physics, PHY-46 report): PHY-39 already covers the wheel list inspector (add, remove, edit wheels with undo); what remains is viewport handles to drag wheel offsets, undoable.
