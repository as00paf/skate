id: TLG-85
title: Engine/game separation: design note
status: doing
priority: P1
assignee: skate-tooling
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (phase 61 step 1, docs/plans/phase-61.md) design note docs/design/TLG-87.md: inventory game code living in the engine (com.pafoid.skate.game.*, SkateGameplay, samples, templates) and engine code living in games; how a user project ships its own code (scripts only, or compiled Kotlin modules), the module boundaries (engine-runtime, engine-desktop, editor, game, samples), what moves where, a guard test for the boundary, and the migration slices per owner. Measure lines moved/removed. Questions for the human in the note.
- Done when: the note is approved by the lead (and the human for its questions) and its slices are filed.
