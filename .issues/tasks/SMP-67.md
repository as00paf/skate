id: SMP-67
title: Skate template: indoor skatepark inside a warehouse
status: doing
priority: P2
assignee: skate-samples
deps: SMP-60
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: human 2026-12-23: the Skate template's MainScene looks odd because the park floor just ends, with no boundaries. Put the skatepark inside a warehouse and leave the swim basin outdoors beside it (human, same day: "so we could see the difference between inside and outside"): walls, roof with trusses and skylights or high windows, a large open loading door on the basin's side, wide enough to ride through, concrete floor to the walls, and warehouse dressing (lamps, pallets, signs, graffiti) kept clear of the riding lines.
- Do: build the shell in SkateGameTemplate (templates/**) and leave the park pieces, trail patches and swim basin of PrefabsGenerator where they are (scenarios and MainScene tests depend on their positions); the basin is in a small outdoor yard, reached from the park through the open door on foot and on the board. The yard has its own ground, and a fence or walls that close it, so no floor edge or void shows outside either. Warehouse walls, roof and yard fence have colliders, so the skater, the board and the follow camera cannot leave or see through them; the follow camera passes the doorway without jumping. Report NEEDS GPL if PrefabsGenerator must change.
- Do: make inside and outside look clearly different: the interior is lit by daylight through the openings plus lamps, the yard by the sun and sky, both readable at every hour of the day/night cycle. Check the exposure change when crossing the doorway, sunlight and sky reflections leaking indoors, and shadows at the door. Use bundled or generated assets; name the licence of any new one.
- Done when: a new Skate project shows the warehouse and the yard with no visible edge or void from the follow, first-person and fixed cameras; the skater walks and rides from the park to the basin and back; a test pushes the skater and the board against each warehouse wall and the yard fence and they stay in; all Skate scenarios and MainScene tests pass; before and after pictures (inside, outside, through the door in both directions, day and night) and the frame time are in docs/testing; docs/samples.md updated; a list of changed GPU baselines is reported.
