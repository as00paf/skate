id: SMP-57
title: Showcase: place AUD-34's SurfaceZone demo in AUDIO_PUDDLE_SLOT and refresh the surfaces shot baseline
status: doing
priority: P2
assignee: skate-samples
deps: AUD-34, SMP-46
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: merge agents/audio cb08d9cfa (AUD-34 SurfaceZone demo: asphalt strip, puddle and glass zone patches) into your branch, which has SMP-46's Systems zone and ShowcaseLayout.AUDIO_PUDDLE_SLOT (world x 55..63, z 23..31). Move the demo into that slot (or keep it where the layout note puts surface demos) so it clashes with nothing, then re-take shots/surfaces.baselines/frame-0040.png (and overview if it changed) with a CLI built from the merged branch.
- Done when: demo inside its slot, known-clash lists do not grow, showcase scenarios and shot tests green, new baselines named in the DONE line for lead sign-off.
