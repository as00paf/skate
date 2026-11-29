id: AUD-16
title: Sound import settings Apply becomes an undoable Command
status: todo
priority: P2
assignee: 
deps: 
note: 
created: 2026-11-29
updated: 2026-11-29
---
- Do: (skate-editor review of AST-45, 2026-11-29) the sound import settings panel (AUD-14) saves the .meta directly on Apply, with no Command and no undo; make it a Command with a translated command.* name, like SaveMaterialFileCommand (REN-48).
- Done when: Apply in the sound import settings can be undone and redone from Command History; test through the inspector.
