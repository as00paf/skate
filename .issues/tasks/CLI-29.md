id: CLI-29
title: skate test: headless run after a capture in the same session crashes (no GL context)
status: doing
priority: P1
assignee: skate-cli
deps: CLI-19
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: in one skate test session, a headless scenario run after a scene.capture crashes the JVM: DestructionSystem → DebrisSystem.shatter → RuntimeMeshPool.upload → glGenBuffers, 'No context is current' (SMP-12). Keep GL work on a thread with a current context, or skip GPU uploads in headless runs.
- Done when: a test runs a capture scenario then a headless one in one session without crashing; skate test on a fresh Feature Showcase passes all scenarios in one run.
