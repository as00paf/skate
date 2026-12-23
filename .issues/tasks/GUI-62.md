id: GUI-62
title: UI text draws a line break as a question mark
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-6 (CrashBang 7ee5f52): a line break in a UI text is drawn as ?. Draw it as a new line, with measure, alignment and wrapping to match. (Names above 3D objects: GUI-60 world text and REN-143, no work here.)
- Done when: a layout test and a picture show a text of several lines, aligned left, centre and right.
