id: TLG-76
title: Builder: Smart App Control native-load blocks are host failures (exit 70)
status: doing
priority: P2
assignee: skate-tooling
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: add 'An Application Control policy has blocked this file' to INFRA_SIGNATURES in tools/herdr/builder.py (infra: smart_app_control, with a count); let full run testGpu even when :test fails (--continue inside the builder). docs/bugs.md already documents the cause (PHY-42).
- Done when: a builder_test case with the SAC message returns infra_failed/exit 70, not exit 1.
