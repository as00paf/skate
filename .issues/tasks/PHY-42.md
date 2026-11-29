id: PHY-42
title: BUG-022: JOLT-parameterized physics tests fail intermittently
status: done
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (docs/bugs.md BUG-022): capture the failure message from `build/test-results/test/TEST-*.xml` on a failing first run and make Jolt native init idempotent and thread-safe across test JVM forks.
- Done when: Two consecutive full test runs after a test recompile pass all JOLT cases.
- Round 46a dispatched 2026-11-29.
