id: SCR-22
title: Cut the first Kotlin script compile cost in test JVMs
status: doing
priority: P2
assignee: skate-scripting
deps: QA-38
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (QA-38) the first .kts compile in each test JVM costs 20–30 s, across many domains' tests. Investigate a shared warm compiler/host, a compiled-script cache keyed by source hash, or a precompiled fixture for tests that don't test compilation.
- Done when: the first compile in a test JVM is measured before/after and is under 10 s, or the note explains why not.
