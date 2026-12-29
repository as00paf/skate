id: CLI-86
title: skate-mcp and skate run print a physics line into their JSON output
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-25
updated: 2026-12-29
---
- Do: (docs/audit/ux/qa-51/A14.md A14-6) 'Libbulletjme version ... initializing' comes on the standard output, likely from the native library itself, so System.setOut does not catch it. Keep it off the standard output (NEEDS PHY if the loader must change).
- Done when: a test on the real process shows only JSON on the standard output of skate-mcp (scene_run) and of skate run.
