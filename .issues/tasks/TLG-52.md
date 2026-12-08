id: TLG-52
title: Big Island: add the Ocean (REN-39 acceptance)
status: doing
priority: P3
assignee: skate-tooling
deps: REN-39
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from REN-39) add an Ocean to Big Island (sea level 0, shore mask Auto), check the shoreline and the dry inland areas, update docs/samples.md. The shore follows the largest terrain in the scene. Merge agents/render.
- Done when: Big Island has a sea with a correct shoreline (test checks a coastal point is water and an inland point is dry); sample tests green.
