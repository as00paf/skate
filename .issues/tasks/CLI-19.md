id: CLI-19
title: Scenario image expectations against baselines (diff PNG, --update-baselines)
status: doing
priority: P2
assignee: skate-cli
deps: CLI-18, REN-114
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (docs/audit/2026-12-16-testing-load.md §3 CLI-b) expect.images compares capture shots with baselines (tolerance, masks, perceptual threshold), writes diff PNG and sheet; skate test --update-baselines.
- Done when: a one-material colour change fails with a diff image; an unchanged scene passes three runs in a row.
- Also depends on CLI-21 (terrain streaming settle).
