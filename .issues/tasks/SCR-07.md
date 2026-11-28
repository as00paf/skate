id: SCR-07
title: Compile scripts off the main thread, with a disk cache
status: doing
priority: P1
assignee: skate-scripting
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (QA-19 audit, `docs/design/QA-19.md`, rule 10): `ScriptRuntime` compiles on a `JobSystem` worker and starts the script (`onCreate`) on the main thread when ready; Play keeps drawing with "Compiling scripts…" shown. Precompile open scenes' scripts on open and save; give the host a `cacheDir` under the project cache. Hot reload uses the same path. Measured 7–13 s cold, 0.45–0.77 s warm on the main thread today.
- Done when: The main thread never calls `KotlinScriptHost.load`/`reload`; a fake blocking host shows `ScriptRuntime.update` returning without waiting.
