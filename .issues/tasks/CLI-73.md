id: CLI-73
title: project.pack packs test scenes, and project.setLanguages takes any code
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from CLI-72: project.pack says it packs as an export does but includes the test scenes an export leaves out; project.setLanguages accepts a language code that does not exist.
- Done when: project.pack and project.export hold the same scenes by default, and an invalid language code fails with its name.
