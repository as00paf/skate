id: TLG-31
title: Feature Showcase music: remove the 5-10 s loop region (loops before the end)
status: doing
priority: P1
assignee: skate-tooling
deps: 
note: 
created: 2026-11-29
updated: 2026-11-29
---
- Do: (AUD-17 finding) FeatureShowcase.MUSIC_IMPORT sets a 5-10 s loop region, so the song repeats after 10 s. Remove it or make it opt-in; update FeatureShowcaseMusicTest and docs/testing/AST-52.md.
- Done when: Showcase music plays to its end before looping; tests updated.
