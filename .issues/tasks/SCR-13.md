id: SCR-13
title: CQ: companion objects and fully qualified names in engine/scripting
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (code-quality round 49, human Discord 2026-12-05; GameEngine.md rule 14) convert the clear companion-object cases in engine/scripting (constants-only or stateless companions become top-level consts/functions or an object; shared Json/config is passed in) and replace fully qualified com.pafoid names with imports; delete unnecessary comments in the files you touch (rule 13).
- Done when: no clear companion case and no fully qualified com.pafoid name left in engine/scripting; domain tests green.
