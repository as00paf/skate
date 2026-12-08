id: GPL-66
title: Skater plays surface particle bursts on landings, sharp turns and bails (REN-64)
status: doing
priority: P3
assignee: skate-gameplay
deps: REN-64
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from REN-64) play bursts at the contact point with SurfaceParticles.emit(emitter, surface, scale, seed, ground); surface from SurfaceQueries.surfaceAt or surfaceOf(hit); ground colour from SurfaceParticles.macroColorAt(runtime.macro, runtime.layout, localX, localZ, out) when the terrain has a macro map (REN-44 §7). Visible in MainScene. Merge agents/render.
- Done when: tests show a landing, a sharp turn and a bail emit the surface's preset at the contact point; gameplay tests green.
