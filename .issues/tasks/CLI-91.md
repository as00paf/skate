id: CLI-91
title: skate validate does not say that the AI kit is outdated when the engine kept its version
status: doing
priority: P3
assignee: skate-cli
deps: 
note: 
created: 2026-12-29
updated: 2026-12-30
---
- Do: (CB-28) the kit check compares the version string only: an engine refreshed under the same version (v0.46.0.1.19) carries newer kit files, and validate gives no warning, while skate ai update then rewrites 9 files. Compare the contents (.skate-ai-kit.json has the hashes).
- Done when: a test shows the warning for a kit with the same version and other contents, and none for a current kit or for files the user changed.
