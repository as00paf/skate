id: AND-4
title: d8 of cooked scripts, InMemoryDexClassLoader, LuaJ check
status: doing
priority: P2
assignee: skate-scripting
deps: AND-3, SCR-19
note: 
created: 2026-12-08
updated: 2026-12-14
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) d8 the cooked script classes and load them with InMemoryDexClassLoader behind ScriptLoader; check LuaJ (SCR reviews).
- Done when: instrumented test: the Showcase's .kts scripts run on the emulator.
- From SCR-19 (4bf0106c0): implement ScriptLoader with InMemoryDexClassLoader (extension dex); d8 each skate/scripts/<hash>.jar into skate/scripts/<hash>.dex; register PrecompiledKotlinScriptHost(paths::readBytes, loader = <dex loader>) with no fallback.
- Lead-assigned to skate-scripting (2026-12-14) to run AND-4..6 in parallel; skate-android reviews.
