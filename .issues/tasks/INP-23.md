id: INP-23
title: Use the shared Json from AST-55 instead of companion Json in ProjectActionSet/BindingProfile
status: blocked
priority: P2
assignee: skate-input
deps: AST-58
note: waits on AST-58 (shared Json)
created: 2026-12-05
updated: 2026-12-06
---
- Do: pass the shared Json configuration (rule 14e, introduced by AST-55) as a parameter and remove the Json held in the ProjectActionSet and BindingProfile companions.
- Done when: no Json instance is defined in engine/input; input tests and architecture tests pass.
