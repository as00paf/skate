id: SMP-9
title: TLG-93 S13: Feature Showcase game code demo and user doc
status: doing
priority: P1
assignee: skate-samples
deps: EDT-197, SCR-32, SCR-30, SCR-36
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S13 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted): Code/ Spinner component and system plus a project option, a Lua project script with a Coin data component, a HUD text driven by TrickCompleted from a script; docs/user/game-code.md; docs/testing steps (rules 9 and 12).
- Done when: the showcase demo works in Play and its test passes.
- SCR-38 (agents/scripting, done 2026-12-15): Lua/TS getComponent returns UiText and ctx.scene.destroy works in project-script systems; when resuming, make collected coins disappear and consider the HUD in Lua.
