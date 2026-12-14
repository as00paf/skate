id: CLI-2
title: CLI runtime classpath carries the host OS's LWJGL natives (Linux, macOS)
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (QA-47, BUG-032) tools/cli/build.gradle.kts: add runtimeOnly("org.lwjgl:<module>:3.3.6:natives-<host>") chosen by host OS (natives-linux, natives-macos/-arm64) for the root's LWJGL module list (at least lwjgl, lwjgl-assimp), so the CLI can create and open projects on Linux. Unblocks android-smoke.yml.
- Done when: skate project.create works on Linux (WSL JDK 17 by hand, or a test); QA-47 closes after gh workflow run android-smoke.yml passes.
