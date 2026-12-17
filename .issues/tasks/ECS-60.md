id: ECS-60
title: GUI-38b: camera fovAxis (VERTICAL/HORIZONTAL/FIT), referenceAspect, orthoSize
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: docs/design/GUI-38.md §2 (on agents/gameui until it merges): CameraComponent.fovAxis + referenceAspect (16:9) + orthoSize replacing the pixel-based ortho extent (today's 1080p framing unchanged); pure CameraFov.verticalFov helper used by CameraManager and the editor frustum gizmo; cameras the editor creates default to FIT at 16:9 (human, 2026-12-17), existing scenes keep today's framing. REN reviews shadow/cascade use.
- Done when: CameraFovTest covers Hor+/Vert+/FIT at 9:16, 16:9, 32:9 and ortho at two resolutions gives the same world extent; editor-created cameras are FIT.
