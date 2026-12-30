id: SCR-87
title: Scripts cannot read the rewards of a completed quest
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: (found in EDT-364) the Quests window now edits rewards, a custom kind included, but the script event quest.completed carries only the quest id, so a script cannot pay a custom reward; only code in Code/ can. Give scripts the rewards (kind, id, amount), in the event or through ctx.quests, in every script language. Check in the same place whether scripts can read an achievement's goal (SMP-85 needs it) and add that when it is missing.
- Done when: a script test pays a custom reward after a quest is completed and reads an achievement's goal; docs/scripting-api.md and the kit skill name both.
