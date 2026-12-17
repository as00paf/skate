id: SMP-24
title: Skate template keeps the skate splash (SPLASH_SKATE)
status: doing
priority: P3
assignee: skate-samples
deps: TLG-138
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: TLG-138 made the neutral splash the export default; set project.splashPath = EngineDefaults.Textures.SPLASH_SKATE in SkateGameTemplate.configure.
- Done when: a template test asserts the Skate template's splashPath is SPLASH_SKATE.
