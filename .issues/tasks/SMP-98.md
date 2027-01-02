id: SMP-98
title: Music and Effects rows in the Feature Showcase settings
status: done
priority: P3
assignee: skate-samples
deps: SCR-95
note: 
created: 2026-12-31
updated: 2027-01-02
---
- Do: ShowcaseSettings.kts has only a master volume: add Music and Effects with ctx.game.musicVolume and effectsVolume, as an example for users.
- Done when: both rows work with keyboard and gamepad, survive a restart, EN and FR.
- Lead, 2027-01-02: accepted, NOT landed yet (work stops after batch 111): d066372a6 (both commits) on agents/samples.
