id: GPL-59
title: Walking feet sink on soft ground (ANI-50)
status: todo
priority: P3
assignee: 
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from ANI-50) in SkateCharacter.advance set footIk.sinkDepth = if (!mounted) SkateSurfaceResponse.sink(surface, tuning) else 0f so walking feet sink in sand, snow and mud.
- Done when: a test shows walking feet sink on sand and not on concrete or while mounted; gameplay tests green.
