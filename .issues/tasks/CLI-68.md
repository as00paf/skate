id: CLI-68
title: Running a project leaves .lwjgl/ in its folder
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from CB-9: skate run unpacks native libraries into .lwjgl/ in the project folder and New Project's .gitignore does not list it. Unpack into the .skate folder or the user cache instead; if that is not possible, add it to .gitignore.
- Done when: git status is clean after skate run on a new project.
