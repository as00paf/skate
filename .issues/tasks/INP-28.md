id: INP-28
title: Friendly binding names for keys and gamepad buttons, EN/FR
status: doing
priority: P1
assignee: skate-input
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (TLG-64 split) a name table for ActionBinding: keys (Space, Esc, Left Shift, arrows...), mouse buttons, gamepad buttons by face (A/B/X/Y, LB/RB, LT/RT, left/right stick, Start/Back, D-pad), axes; EN and FR via game string tables; API used by GUI's {action:<id>} placeholder.
- Done when: every Keys/GamepadConstants value used in default bindings has an EN and FR name; unit test checks completeness.
