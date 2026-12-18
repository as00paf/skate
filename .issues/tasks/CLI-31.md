id: CLI-31
title: skate test papercuts: raw string keys in captures, .meta files in Scenarios/
status: doing
priority: P2
assignee: skate-cli
deps: CLI-19
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: captures load the project's localization so game UI shows text, not raw keys; skate test stops writing .meta files into Scenarios/ (SMP-12).
- Done when: a capture of a showcase with UI shows translated text; Scenarios/ holds no .meta after a run; tests cover both.
