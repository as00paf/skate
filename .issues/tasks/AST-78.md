id: AST-78
title: TLG-62 s2: AssetsManager reference-only mode for headless sessions
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-12-10
updated: 2026-12-11
---
- Do: (TLG-62 slice, docs/design/TLG-62.md, approved 2026-12-10 by the lead: Q1a TLG owns the framework, area op files belong to the command owner (EDT); Q2a generic skate op/ops/batch, old commands as aliases; Q3a save on success, --dry-run; Q4a stateful MCP session with undo/redo; Q5a VCS exempt) slice 2: promote the test-only gpuFreeAssets into a production reference-only mode (paths kept, missing files reported, no GL); QA-14's end-to-end test uses it.
- Done when: a headless open of a default project touches no GL; tests.
