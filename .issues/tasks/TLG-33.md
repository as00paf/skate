id: TLG-33
title: Design: build orchestrator agent for the herdr setup
status: doing
priority: P1
assignee: skate-tooling
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (human 2026-12-05, skill review): parallel agents kill each other's builds (a shared 'gradlew --stop' kills every daemon; many concurrent compiles run the Kotlin daemon out of memory). Design a herdr build orchestrator agent (e.g. skate-builder) that owns every Gradle run and the daemon lifecycle: agents submit build/test requests (worktree, tasks, filters), it queues them with a concurrency cap, runs them, returns results, and is the only one allowed to stop or restart daemons. Cover the herd.sh/sync-agents.sh wiring, the request/response protocol, how Copilot/OpenCode agents use it, and the failure modes. Design note docs/design/TLG-33.md; no code before approval.
- Done when: docs/design/TLG-33.md approved by the human.
- Design approved with changes by the human 2026-12-05: Q1 script service; Q2 CHANGED: no gradlew.bat guard and no hook, just a rule in the agent files (use build.sh, never run Gradle directly or --stop); Q3 CHANGED: share the human's Gradle home (no separate home); Q4 3 slots; Q5 yes, -Pskate.testForks with agent runs at 2 forks. Implement slices 1, 2 and 4; slice 3 shrinks to the rule text.
- Slices 1 and 4 done 2026-12-05 (d7b86ec7, 7fe4760b on agents/tooling); slice 2 = lead applies the Build & test text after merge.
