id: GUI-40
title: How to play panel: unresolved {action:instructions.toggle}; bottom hint line overlaps the panel
status: doing
priority: P1
assignee: skate-gameui
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (TLG-96 first real screenshot, /home/alex/.skate-builder/jobs/20261215-124948-tooling-7fed/shot-6s.png, exported skate scene) the instructions panel prints the raw placeholder {action:instructions.toggle} instead of the bound key, and the control-hint line at the bottom of the screen runs under the panel. Resolve the placeholder (and test every {action:...} used by the templates' instructions resolves) and lay the hint line out so it never overlaps the panel at any aspect ratio.
- Done when: tests assert no {action:...} placeholder survives in any template's instructions and the two widgets' rects don't intersect at 16:9, 16:10, 4:3 and 21:9; a build.sh run game screenshot shows both fixed.
