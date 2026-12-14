id: GUI-35
title: Game UI text shows an action's current bindings: {action:<id>} placeholder
status: doing
priority: P1
assignee: skate-gameui
deps: INP-28
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (TLG-64 split) a {action:<id>} placeholder in game UI text, resolved from ActionMap bindings + InputSchemeTracker.active (keyboard/mouse vs gamepad), refreshed when the device or the bindings change; binding names from game string tables EN/FR using INP's button name table. Optional script accessor ctx.input.bindingName(action) (coordinate with SCR via NEEDS if you add it).
- Done when: a label with {action:ui.pause} shows Esc on keyboard and Start on gamepad and updates on device switch and on rebind; tests.
