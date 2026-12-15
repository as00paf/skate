---
name: skate-scripting
description: "Game logic in scripts: the script lifecycle, `ctx`, events between scripts, saves, seeded random numbers and hot reload; Kotlin `.kts` first. Use for writing or fixing scripts and their inspector properties. Not for placing entities (skate-scenes) or testing a run (skate-testing)."
---

# Skate Scripting

Scripts live under `Assets/Scripts/` and are attached with a `ScriptComponent` (`script.setPath`). Each lifecycle
function receives `ctx`; `ctx.log` writes to the console that `logs.list` reads.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
- [`references/script-api.md`](references/script-api.md): Script API
