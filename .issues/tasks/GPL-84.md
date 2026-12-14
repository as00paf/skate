id: GPL-84
title: Inspector @Range lower bounds for gameplay components
status: doing
priority: P3
assignee: skate-gameplay
deps: QA-21
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (QA-21 NEEDS GPL) @Range lower bounds on GroundStateComponent (probeStartHeight, groundedDistance, snapDistance, sampleRadius, stepHeight, stepProbeDistance, maxSnapSpeed), FirstPersonCameraComponent.eyeHeight, InteractableComponent.radius, PickupComponent.count, TrailWriterComponent.wheelHeight (signed offsets state their own minimum); then delete their pendingGaps lines in ComponentInspectorWidgetTest (QA-21).
- Done when: ComponentInspectorWidgetTest has no GPL pendingGaps line and passes.
