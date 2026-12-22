id: GUI-61
title: Open the pause menu's options page from a script; large text drawn blocky
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-7 (CrashBang 754decf). A title screen cannot use the pause menu as an options page: showing it with visible leaves the Language and Volume rows stale, turning the entity off and on adds the Frame rate and Display rows again, and the kit does not describe this use nor {action:<id>} in texts. Give it one supported call. Also: large UI text (the CrashBang title, about 100 px high) has jagged edges in scene.capture; find out why and fix it.
- Done when: opening options twice shows each row once with current values, tested; the kit documents it; large text has smooth edges in a before/after picture.
