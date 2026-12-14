id: TLG-60
title: GPL-74 TLG: Feature Showcase [AI] area
status: doing
priority: P2
assignee: skate-samples
deps: GPL-77, ANI-57, EDT-167
note: 
created: 2026-12-08
updated: 2026-12-14
---
- Do: (GPL-74 slice, docs/design/GPL-74.md §8, approved 2026-12-08 (lead Q1 own grid, Q2 editor bake + .nav, Q3 character controller via AI input; human Q4 tinted humanoid + new clips, Q5 ragdoll then gone after 5 s)) Feature Showcase [AI] area: a baked floor with a wall, a patrol guard (Shooter profile, slow fire, low damage) and a Rusher in a pen, tinted humanoids; Take Control of the Walker to be chased (rule 12).
- Done when: showcase test: the area exists and is baked; a headless Play in which the guard spots the Walker.
- From GPL-75: place a Navigation object over the demo floor and remove Navigation from ShowcaseCoverageTest's excluded list.
- Note (GPL-76): Navigation object with Debug Draw over a floor with walls, Nav Agents (Character mode, Input State source AI) following the Walker.
- Owner: skate-samples (TLG split, 2026-12-13).
