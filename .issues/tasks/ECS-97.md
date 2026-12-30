id: ECS-97
title: addComponent refuses a value typed as Component
status: done
priority: P3
assignee: skate-ecs
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: (observation 0115) the reified GameObject.addComponent(component) replaces all components of type T, so a value typed as the base class Component removes every component of the object, without an error. Fail with a clear message, or use the value's own class.
- Done when: a test adds a collider through a variable typed Component and the Transform is still there, or the call fails and says why.
- Result 2026-12-29: already fixed on master by EDT-336 (b1aa53ffe): a value typed Component replaces only its own class; EngineExtensionsTraversalTest covers it.
