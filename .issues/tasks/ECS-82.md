id: ECS-82
title: Camera keeps a 16:9 picture after a scene switch or SetCamera on screens of another ratio
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: CameraManager remembers the frame size and gives it to whichever camera becomes active (init(scene) and CameraAction.SetCamera), instead of Renderer.resize and resizeFrameBufferWithMsaa writing viewportWidth/Height on the camera active at that moment only. A newly active camera keeps its 1920x1080 default today, so every non-16:9 screen (phones, ultrawide, the editor viewport) is stretched after ctx.scene.load. Renderer.kt's two resize functions then call the manager (REN file, two-line change; REN-133 is working near it, keep the edit small). Once the active camera always has the frame's size, delete CaptureCameraRig.fitActive if nothing else needs it. Found in SMP-56 (docs/testing/SMP-56.md, Known engine issue): drop that paragraph.
- Done when: tests show the projection's aspect is the frame's after a scene switch and after SetCamera at 2244x1008 and at 21:9; a resize while a second camera is active still works; capture tests stay green.
