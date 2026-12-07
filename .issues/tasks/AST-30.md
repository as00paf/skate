id: AST-30
title: Linux and macOS exports: per-platform natives
status: blocked
priority: P3
assignee: skate-assets
deps: REN-69, PHY-48
note: jars, export targets and checks done (fb599af44); waits on REN-69 (macOS window) and PHY-48 (Jolt natives); then needs a run on a real Linux/macOS machine
created: 2026-11-28
updated: 2026-12-07
---
- Do: From AST-15 Q1 (human, 2026-11-10): add per-platform native classifiers (LWJGL, Bullet, Jolt) to `gameJar` and a platform choice in the export dialog (one export per platform).
- Done when: A Linux and a macOS export start with rendering and physics; `verify-game-jar.sh` covers each platform.
