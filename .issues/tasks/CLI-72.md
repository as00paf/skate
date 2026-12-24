id: CLI-72
title: project.export ignores unknown names in excludedScenes and exports those scenes
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from CLI-70 (agents/cli d64717fa7): plain scene names and unknown paths in excludedScenes are ignored without a warning, so the scenes are exported; only full scene file paths work. Accept scene names as well as paths, and fail on a scene that does not exist, naming it. Check the other export lists and operations that take scenes.
- Done when: excluding a scene by name leaves it out, and an unknown scene fails the export with its name.
