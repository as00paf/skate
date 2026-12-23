id: SMP-67
title: Skate template: indoor skatepark inside a warehouse
status: todo
priority: P2
assignee: 
deps: SMP-60
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: human 2026-12-23: the Skate template's MainScene looks odd because the park floor just ends, with no boundaries. Put the whole skatepark inside a warehouse: walls, roof with trusses and skylights or high windows, a large closed door, concrete floor to the walls, and warehouse dressing (lamps, pallets, signs, graffiti) kept clear of the riding lines.
- Do: build the shell in SkateGameTemplate (templates/**) and leave the park pieces, trail patches and swim basin of PrefabsGenerator where they are (scenarios and MainScene tests depend on their positions); the basin and its water stay reachable inside the building. Walls and roof have colliders, so the skater, the board and the follow camera cannot leave or see through them. Report NEEDS GPL if PrefabsGenerator must change.
- Do: light it as an interior: daylight through the openings plus lamps, readable at every hour of the day/night cycle, and check the indoor reflections and exposure under the HDRI sky. Use bundled or generated assets; name the licence of any new one.
- Done when: a new Skate project shows a closed warehouse with no visible edge or void from the skate, first-person and fixed cameras; a test pushes the skater and the board against each wall and they stay inside; all Skate scenarios and MainScene tests pass; before and after pictures and the frame time are in docs/testing; docs/samples.md updated; a list of changed GPU baselines is reported.
