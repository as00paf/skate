id: ECS-15
title: Remove unused GridLines fields
status: doing
priority: P3
assignee: skate-ecs
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: From REN-25: `lodCloseDistance`, `lodFarDistance`, `edgeFadeEnabled` and `edgeFadeStart` on `GridLines` are unused now that the shader handles LOD and fade. Remove them and update the default scenes.
- Done when: The fields are gone and scenes load; tests updated.
