id: GUI-34
title: In-game pause on its own action: Start and Esc, not ui.cancel
status: doing
priority: P1
assignee: skate-gameui
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (human, 2026-12-13, GPL-81 Q4) give the in-game pause its own input action bound to gamepad Start and keyboard Esc instead of ui.cancel (gamepad B), so B is free while riding. ui.cancel still closes menus.
- Done when: Start/Esc open and close the pause menu, B during play does not pause, B still backs out of menus; binding tests.
