id: REN-94
title: GL ES 3.0 picking without float color buffers returns a wrong entity
status: doing
priority: P2
assignee: skate-render
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (REN-91 F2, docs/design/AND-10-review.md) on a GL ES 3.0 device without float color buffers, picking reads a lossy fallback and returns the wrong entity. Encode IDs in an integer or RGBA8 target there.
- Done when: a test forces the no-float caps path and picking returns the right entity.
