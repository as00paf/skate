id: ECS-25
title: Write saved scenes in the background
status: doing
priority: P3
assignee: skate-ecs
deps: 
note: 
created: 2026-11-28
updated: 2026-12-06
---
- Do: (QA-19 audit, `docs/design/QA-19.md`, rule 10): `SceneManager.saveScene` encodes on the main thread and writes the file on a worker; failures through the existing save result. Measured 28–52 ms for the showcase.
- Done when: Saving does no file I/O on the main thread; test.
