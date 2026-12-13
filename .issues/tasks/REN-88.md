id: REN-88
title: Drop the 'impostor bake is GL only' notes after VK-15
status: doing
priority: P3
assignee: skate-render
deps: VK-15
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (VK-15 result) the ImpostorBaker class comment (render/vegetation/ImpostorBaker.kt) and the 'Not in 38d' list in docs/design/REN-38.md still say the impostor bake is GL only; VK-15 showed bake and drawing work on Vulkan. Remove both notes.
- Done when: neither note claims GL-only; comment-only diff.
