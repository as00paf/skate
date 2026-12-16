id: ECS-59
title: Engine passes the active camera position to LoopbackPredictionSystem
status: doing
priority: P2
assignee: skate-ecs
deps: NET-21
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (NET-21 NEEDS ECS) in Engine.initializeSystems build the system with the camera eye: val eye = Vector3f(); LoopbackPredictionSystem { cameraManager.transform.worldMatrix.getTranslation(eye) }. LoopbackPredictionSystem's camera-position parameter is on agents/online 74dba22ce: merge that commit into agents/ecs first.
- Done when: a test shows the Showcase Netcode demo idle when the camera is beyond its Active Radius through the real Engine wiring; docs/testing/NET-21.md steps pass by the test equivalent.
