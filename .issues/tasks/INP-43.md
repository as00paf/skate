id: INP-43
title: Stick look turns per frame instead of per second
status: doing
priority: P1
assignee: skate-input
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: engine fault found in SMP-69: the same push of the look stick turns 45 degrees at 30 fps, 90 at 60 and 216 at 144. InputSampleSystem.sample adds the stick's lookX/lookY (times stickSensitivity) to the mouse delta. Scale the stick part, not the mouse part, by the frame time, so that a saved stickSensitivity turns as fast as it does today at 60 fps. Check every user of cameraLook (first person, follow camera, others), replays, split screen players, slow motion and pause, and any script or template that reads the look actions itself; a camera must not scale twice.
- Done when: a test turns the same angle at 30, 60 and 144 fps with the stick, and the mouse stays frame-rate independent; replay tests green; FPS arena scenarios that use the stick still pass at 60 fps.
