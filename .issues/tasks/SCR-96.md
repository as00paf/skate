id: SCR-96
title: Scripts can load prefabs ahead of time (ctx.scene.preload)
status: doing
priority: P2
assignee: skate-scripting
deps: AST-133
note: 
created: 2027-01-01
updated: 2027-01-01
---
- Do: ctx.scene.preload(paths) in every language over AST-133, with progress 0..1 and a ready event or callback, so a game can load its riders behind a menu or a loading screen. Docs in docs/scripting-api.md with a loading screen example, and the AI kit.
- Done when: tests per language host; the docs example runs; CrashBang! can use it in CB-38's or a follow-up's next install.
- Lead, 2027-01-01: AST-133's call is engine.preloads.preload(references): Preload with progress 0..1, isReady, onReady, failures, isCancelled. A scene change cancels what is still loading; what is loaded stays. Sounds, UI images and scripts of a prefab are not preloaded: say so in the docs.
