id: SMP-64
title: Racing 102h: new circuit and look (Quaternius assets)
status: doing
priority: P3
assignee: skate-samples
deps: SMP-63, GPL-122, PHY-93, GPL-123, AUD-41, GPL-124
note: 
created: 2026-12-23
updated: 2026-12-30
---
- Do: docs/design/GPL-102.md (approved; human 2026-12-23: arcade with weight, Quaternius Cars with Modular Streets, generated engine loops now, one 900 to 1200 m circuit replaces the small one) slice 102h, wiring in the camera, engine sound and tyre marks. Check the asset licence and that the wheels are separate meshes before importing; report BLOCKED if not.
- Done when: the autopilot laps in 40 to 60 s on both backends without a respawn; longest straight reaches 150 km/h; 60 fps at 1080p; runs exported.
- Lead: before importing the Quaternius Cars and Modular Streets packs, check the licence on their download pages. An unverified report (github.com/artsaraiva/gridline/issues/6) says some newer Quaternius packs use a licence that limits redistribution; report BLOCKED if these two are not CC0.
- Lead, 2026-12-30: licences checked, both packs CC0 (Cars from quaternius.itch.io/lowpoly-cars, Modular Streets from the author's OpenGameArt upload). The rear wheels share one mesh: reuse the two front wheel meshes at the rear, keep Quaternius.
