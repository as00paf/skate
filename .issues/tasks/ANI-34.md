id: ANI-34
title: Foot IK is editable in the inspector and the walk looks right again (off by default since round 41a via FootIkConfig.enabled; do after GPL-40)
status: doing
priority: P1
assignee: skate-animation
deps: GPL-38
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (human, round 41a test): since GPL-38 foot IK runs on the skater and the walk looks wrong, and `PlayerController.footIk` (`FootIkConfig`) is not editable in the editor. Expose it in the PlayerController inspector: enabled toggle, global weight, per-leg bones and probe offset, blend speed, plus a debug view of the targets and resolved bones (strings and tooltips EN+FR). Find why the walk is distorted (targets, hip offset, weight while moving) and fix it; default to IK only when standing or slow if needed.
- Done when: The Skater in MainScene can toggle and tune foot IK live from the inspector; walking looks natural with IK on and off; tests.
- Round 47b (own PR) = GPL-40g dispatched 2026-11-29 to skate-animation; GPL and EDT review.
- 2026-11-29: agent reported DONE on agents/<domain>; paused (usage credits cap) before review/integration. On restart: reviews (skate-editor for editor files; skate-gameplay for ANI-34 Skater.kt), then integrate round 47.
