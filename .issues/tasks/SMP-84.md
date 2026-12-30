id: SMP-84
title: Feature Showcase: the UI sample covers every station, and Animation is a crowd without names
status: done
priority: P3
assignee: skate-samples
deps: 
note: 
created: 2026-12-29
updated: 2026-12-30
---
- Do: (docs/audit/ux/qa-51/A10.md U1 to U5, both first ones major) make the UI sample a station that opens its own panel, as Clouds does. Space out the 25 characters of Animation and give each a World Text name. Send characters that walk away back after a few metres. Close the skill tree and Settings with the key that opened them. Stop the replay's recorded seconds at 20. Check the items under Verify in the report: the orange cube that looks pink, two missing string keys in the exported game, Duplicate item id skate.hat.
- Done when: shots show each change, and each item under Verify is fixed or explained.
- Accepted by the lead. The scenario shots/overview has a new baseline that was not run again after it was taken; CI does not run it (GPU), so skate-integrator's next quick GPU set checks it.
