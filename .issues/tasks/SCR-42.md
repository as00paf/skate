id: SCR-42
title: Script API list: ScriptMaterial, ScriptUiText, ScriptAudioSource in ApiIndex with doc strings
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CLI-28 NEEDS SCR, QA-53 G8) add ScriptMaterial::class, ScriptUiText::class and ScriptAudioSource::class to the API list in engine-runtime scripting/completion/ApiIndex.kt, with doc strings on their members (UiText key/args/visible/color, Material color/emissive, AudioSource), so script-api.md and editor completion include them; regenerate the kit (AiKitSyncTest).
- Done when: script-api.md and the kit list the three types; ScriptingApiDocTest and AiKitSyncTest green.
