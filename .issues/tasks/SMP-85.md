id: SMP-85
title: Feature Showcase: the achievements panel has the goal written in its script
status: todo
priority: P3
assignee: 
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: (found in EDT-363) ShowcaseAchievements.kts has the goal 3 in it, so the panel of the area still says / 3 after the goal is edited in the Achievements window. Scripts have no call that returns an achievement's goal: check first, and file an SCR task for ctx.achievements when it is missing.
- Done when: the panel shows the goal of game.achievements, by test.
