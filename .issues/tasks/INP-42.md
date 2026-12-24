id: INP-42
title: Rebinding: a shared input drops another binding of the same action, sticks are misnamed, no add or remove
status: doing
priority: P1
assignee: skate-input
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found by CrashBang! (CB-18). (1) ctx.controls.rebind(action, code, "share", slot) silently drops a binding when the action already holds that input in another slot, and later slots shift; repro in a script: ctx.controls.rebind("cb.steer", "key.d", "share", 1) leaves 4 bindings of 5. Keep slots stable, or refuse with a result the script can read, and document it in docs/scripting-api.md. (2) A whole-stick axis is named "Left Stick Right" in {action:cb.steer} and in bindings[].name; name the whole stick (English and French). (3) Let scripts add and remove a binding of an action, kept between runs like rebind. Kotlin and Lua.
- Done when: unit tests cover the duplicate input, the whole-stick name and add/remove surviving a reload; the docs state what a duplicate does.
