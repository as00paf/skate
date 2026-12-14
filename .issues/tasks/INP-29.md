id: INP-29
title: Input backend from the platform, not a hard-coded GlfwInputBackend
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (TLG-61 design Q1a, approved by the lead 2026-12-13; docs/design/TLG-61.md §1.2 on agents/tooling, on master after round 60b-14a) core/Engine.kt:142 and input/InputProvider.kt:20 default to GlfwInputBackend(). Get the InputBackend from the platform (ServiceLoader or PlatformHost) as AudioDevice does; desktop registers GLFW.
- Done when: no runtime-home file references input/glfw/*; desktop input unchanged; tests.
