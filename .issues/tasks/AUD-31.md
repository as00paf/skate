id: AUD-31
title: ECS-65e: AudioSystem scans emitters, reverb zones, water ambience and listener through a cached ALL query
status: doing
priority: P2
assignee: skate-audio
deps: ECS-66
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: Design: docs/design/ECS-65.md (on agents/ecs until merged); migrate the systems your domain owns in its System table (AUD row): cached ComponentQuery with ALL nesting and world positions; listener is the first enabled in pre-order.
- Done when: emitters and listener nested one group deep work; test.
