id: GPL-94
title: Delete the dead SkateboardController
status: doing
priority: P1
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (TLG-90 NEEDS GPL) SkateboardController is @Serializable but nothing registers or uses it; delete it and its tests/strings before the TLG-90 package move (rule 8: no compatibility shims).
- Done when: no reference to SkateboardController remains and ComponentRegistrationGuardTest passes.
