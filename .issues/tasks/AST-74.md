id: AST-74
title: GPL-74 AST: baked .nav asset and .aiprofile asset type
status: todo
priority: P2
assignee: 
deps: GPL-75
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (GPL-74 slice, docs/design/GPL-74.md §8, approved 2026-12-08 (lead Q1 own grid, Q2 editor bake + .nav, Q3 character controller via AI input; human Q4 tinted humanoid + new clips, Q5 ragdoll then gone after 5 s)) .nav binary format (versioned) with loader and writer, GUID reference from the Navigation component, export packing, hot reload; the .aiprofile JSON asset type.
- Done when: round-trip and version tests; an exported project loads its nav.
