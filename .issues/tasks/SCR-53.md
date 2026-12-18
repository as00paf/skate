id: SCR-53
title: Scripts set button labels (ScriptUiButton labelKey/labelArgs) in Kotlin, Lua, TypeScript
status: doing
priority: P2
assignee: skate-scripting
deps: GUI-46
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (GUI-46, on agents/gameui until merged) interface ScriptUiButton { var labelKey: String; var labelArgs: List<String> } in ScriptApi.kt; UiButtonFacade(b: UIButtonComponent) like UiTextFacade in ScriptBindings.kt, setters call b.setLabel(key, b.labelArgs) / b.setLabel(b.labelKey, args); getComponent(ScriptUiButton::class), 'UiButton' in LuaScriptHost and TypeScriptHost; ApiIndex entries; script-api.md regenerated.
- Done when: a script test in each language sets a button's labelArgs = listOf('@items.sword') and the label renders the localized arg.
- Also (CLI-41): docs/scripting-api.md line 90 spawns 'Prefabs/Snowball.prefab'; prefab paths resolve from the project folder, so check it should read 'Assets/Prefabs/Snowball.prefab' and fix it.
- Also (NET-33): drop docs/testing/SCR-47.md line 80 ('the engine's session does not use the online service for codes yet'): NET-33 wired OnlineJoinCodes into Engine.newNetSession.
