id: AND-23
title: TLG-93 S11: Android loads the game module (dex)
status: doing
priority: P1
assignee: skate-android
deps: AST-87
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S11 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted) §7: ScriptDexer dexes module.jar, DexModuleLoader, EngineGame loads it; TS project scripts stop the Android export.
- Done when: device or JVM test runs the showcase module on Android.
