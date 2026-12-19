id: SMP-32
title: ECS-65f: drop ROOT_ONLY_COMPONENTS and the FeatureShowcase mount-target special case; showcase rows move into their area groups
status: doing
priority: P3
assignee: skate-samples
deps: ANI-67, GPL-101, PHY-78, AUD-31
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: docs/design/ECS-65.md follow-up 6: after the system migrations, remove ROOT_ONLY_COMPONENTS and the mount-target special case so all ~30 rows sit in their area groups.
- Done when: Feature Showcase demos still work with every row nested in its area group; showcase tests pass.
