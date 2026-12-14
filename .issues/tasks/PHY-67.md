id: PHY-67
title: Inspector @Range lower bounds for collider and rigid body fields
status: doing
priority: P3
assignee: skate-physics
deps: QA-21
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (QA-21 NEEDS PHY) @Range min 0 on BoxCollider3D.margin and RigidBody3D.mass, friction, linearDamping, angularDamping; then delete their pendingGaps lines in ComponentInspectorWidgetTest (QA-21).
- Done when: ComponentInspectorWidgetTest has no PHY pendingGaps line and passes.
