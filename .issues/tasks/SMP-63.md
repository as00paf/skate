id: SMP-63
title: Racing 102b wiring: race.kts and the RacingTemplate car use the drive model
status: todo
priority: P2
assignee: 
deps: GPL-121
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: docs/design/GPL-102.md (approved; human 2026-12-23: arcade with weight, Quaternius Cars with Modular Streets, generated engine loops now, one 900 to 1200 m circuit replaces the small one) slice 102b, template part, with racing-pace autopilot runs in RacingTemplateTest.
- Done when: the generated Racing sample meets the slice 102b figures on both backends.
- Also (PHY-93): set VehicleComponent.surfaceGrip = true on the Racing car (off by default); gravel stops it in about 19% of the asphalt distance, grass corners at about 57%.
