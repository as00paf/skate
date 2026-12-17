id: CLI-23
title: Capture script start is deterministic (StreamedTerrainCaptureGpuTest one frame off)
status: doing
priority: P2
assignee: skate-cli
deps: REN-115
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (REN-115 NEEDS CLI) in EnginePlayWorld.start() (ScenePlayer.kt), once runtimePlaying is set, run one engine.update(0f) so script instances exist, then waitForScripts() again, so the compiled script applies the same way before frame 1 on every run (or ScriptRuntime waits for a first cached compile). Then re-enable StreamedTerrainCaptureGpuTest.
- Done when: StreamedTerrainCaptureGpuTest enabled and bit-identical in three consecutive GPU-lane runs.
