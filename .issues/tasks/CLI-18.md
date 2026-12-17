id: CLI-18
title: Scenario files and skate test (headless, MCP scenario_run)
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (docs/audit/2026-12-16-testing-load.md §3 CLI-a) scenario file: scene, frames|seconds, dt, input timeline, track, expect {positions in boxes, no ERROR logs, script PASS lines, fps.low1 (windowed), images}; skate test <project> [scenario...] reports pass/fail per expectation; MCP scenario_run; parity guard.
- Done when: a failing expectation exits non-zero naming the line; a sample scenario runs in CI-like headless mode.
