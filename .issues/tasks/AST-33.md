id: AST-33
title: Keep mesh part and material names on import (GPL-24)
status: doing
priority: P3
assignee: skate-assets
deps: GPL-24
note: 
created: 2026-11-28
updated: 2026-12-06
---
- Do: Per (`docs/design/GPL-24.md` §8): keep Assimp mesh part names and material names on `MeshPart`/`Material`, including the packed/exported model path.
- Done when: Imported and exported models expose part and material names; tests.
