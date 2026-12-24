id: SCR-80
title: Unsaved text in the Script Editor is lost without a warning
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from EDT-296 (agents/editor 25586b44d): the Script Editor's unsaved text is not in UnsavedAssetRegistry, so closing the project, quitting the editor or exporting neither lists nor saves it. Register it as animation clips are (kind, save, discard), one entry per open file.
- Done when: quitting, closing the project and exporting with changed script text all list the file, and save it or leave it out as chosen.
