id: CLI-97
title: material.edit on an entity with a linked material says changed but changes nothing
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: found by skate-modeler (CB-32). In a project: material.assign --kind load --path Assets/Materials/<x>.skmat on an entity, then material.edit --values '{"baseColor":[0.95,0.1,0.1,1]}' on that entity, then scene.capture: the answer is {"changed":true}, the picture keeps the old colour. After material.assign --kind unlink the edit works. Decide by what the editor's Material section does for a linked material: edit the .skmat (and say so in the answer), or refuse with a message that names the file and the two ways out (edit the file with its operation, or unlink). No silent no-op. The same for its undo and for MCP.
- Done when: a test covers a linked and an unlinked entity, the answer matches what scene.capture shows, and docs/cli.md says what happens with a linked material.
