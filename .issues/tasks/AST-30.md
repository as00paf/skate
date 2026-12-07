id: AST-30
title: Linux and macOS exports: per-platform natives
status: blocked
priority: P3
assignee: skate-assets
deps: REN-69, PHY-48
note: REN-69 and PHY-48 done; code complete, needs one run of a Linux and a macOS export on a real machine (human)
created: 2026-11-28
updated: 2026-12-07
---
- Do: From AST-15 Q1 (human, 2026-11-10): add per-platform native classifiers (LWJGL, Bullet, Jolt) to `gameJar` and a platform choice in the export dialog (one export per platform).
- Done when: A Linux and a macOS export start with rendering and physics; `verify-game-jar.sh` covers each platform.
