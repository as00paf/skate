id: AUD-33
title: AUD-32b: Parkour footsteps by stride and landing sounds, per surface
status: doing
priority: P2
assignee: skate-audio
deps: GPL-107
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/AUD-32.md slice AUD-32b: FootstepCadence per character with GroundStateComponent and a body; marker footsteps take groundSurface; without markers within markerTimeout a step every strideLength metres (human 2026-12-21: stride fallback now); volume by speed; LAND on landing by impact speed; settings in SurfaceAudioConfig.
- Done when: Parkour runner makes material-based footsteps and landings; cadence and surface-choice unit tests green.
