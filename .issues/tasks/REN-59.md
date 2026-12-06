id: REN-59
title: CQ: FastNoiseLite to Kotlin; review ProjectShaders; render TODOs
status: doing
priority: P1
assignee: skate-render
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (code-quality round 49, human Discord 2026-12-05; GameEngine.md rules 13-14) rewrite engine/procedural/noise/FastNoiseLite.java in idiomatic Kotlin (same output; delete src/main/java); review why editor/assets/ProjectShaders.kt exists when no other project asset type has such a class and move or fold it if it belongs elsewhere (state the verdict); resolve the TODOs in render/data/Light.kt and render/renderer/DebugRenderer.kt; convert the clear companion-object cases in engine/render.
- Done when: no Java sources remain; noise output equal to the old implementation in a test; ProjectShaders verdict in the result; no TODO in engine/render; render tests green.
