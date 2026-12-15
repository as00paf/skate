id: TLG-92
title: TLG-85 S7: ownership map and agent files after the split
status: doing
priority: P2
assignee: skate-lead
deps: TLG-90, SMP-5
note: 
created: 2026-12-14
updated: 2026-12-15
---
- Do: slice S7 of docs/design/TLG-85.md (approved 2026-12-14; on master after round 60b-30, meanwhile ../skate-worktrees/tooling/docs/design/TLG-85.md): GameEngine.md ownership rows, copilot-instructions architecture, agent files (lead does this).
- Done when: the map names engine/gameplay/skate and templates/showcase owners; sync-agents passes.
- QA-50 found unmapped paths (owner LEAD?): engine/utils, skate/engine (EngineExtensions), engine/core, engine/events, engine/environment, terrain/**, engine/procedural, gameplay/traversal, gameplay/items, gameplay/camera, engine/gameplay, engine/platform. For the QA-50 cleanup they went to ECS (utils/core/events), REN (environment/terrain/procedural) and GPL (gameplay/*); put them in the ownership map.
