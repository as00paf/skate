id: GPL-96
title: Skate component registration through the Serializer module and the type registry (TLG-85 S1 remainder)
status: done
priority: P2
assignee: skate-gameplay
deps: TLG-90
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (TLG-90 NEEDS GPL) per TLG-85 slice S1, move the skate components' registration from GameComponents.register in SkateFeature to the Serializer module and the Component.kt type registry, like other engine features; then drop the boundary guard's GameComponents check for them (QA review).
- Done when: skate components register like swim's, saved scenes load unchanged, and the guard exception is gone.
- Cross-domain edits awaiting owner review at next integration: QA's boundary guard, EDT's ComponentCategory/AddableComponents, CLI's GameComponentsCliTest.
