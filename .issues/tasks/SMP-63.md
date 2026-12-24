id: SMP-63
title: Racing 102b wiring: race.kts and the RacingTemplate car use the drive model
status: doing
priority: P3
assignee: skate-physics
deps: GPL-121
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: docs/design/GPL-102.md (approved; human 2026-12-23: arcade with weight, Quaternius Cars with Modular Streets, generated engine loops now, one 900 to 1200 m circuit replaces the small one) slice 102b, template part, with racing-pace autopilot runs in RacingTemplateTest.
- Done when: the generated Racing sample meets the slice 102b figures on both backends.
- Also (PHY-93): set VehicleComponent.surfaceGrip = true on the Racing car (off by default); gravel stops it in about 19% of the asphalt distance, grass corners at about 57%.
- From GPL-121: copy the car setup from the table in docs/design/GPL-102.md (the figures depend on it, not only on the assists). The tuned car leans only about 1 degree in corners; the human wants arcade with weight, so make the lean visible (3 to 5 degrees) while the figures still pass, or say why not.
- From GUI-67: on agents/physics AiKitSyncTest fails: templates/ai/skills/skate-physics/SKILL.md has 203 lines (max 200) and docs/ai-kit lacks the VehicleDriveComponent lines. Shorten the source and regenerate the copy.
- From GPL-123 (agents/ecs): on RacingTemplate's FollowCameraComponent set maxTrail 0.5, speedFov 13, lookAhead 0.6; keep distance 8, pivot height 1.2, pitch 12, autoAlignDelay 0, autoAlignSharpness 4. Wire it here if this task is still open when that branch is merged, else in GPL-122.
