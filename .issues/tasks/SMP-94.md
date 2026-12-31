id: SMP-94
title: Parkour: a course that tests every interaction with the environment
status: doing
priority: P2
assignee: skate-samples
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: SMP-3 note, task 1, with the human's reference (2026-12-31, two screenshots and a video link in /home/alex/skate-refs/parkour, look only, never commit). The look: a clean test-level playground. Large tiles with thin grid lines on every block and on the ground, mostly light and mid greys with a few orange, green and tan blocks as accents; a wide tiled ground that runs into haze under a soft pale sky, never a void; soft long shadows; a street strip with an orange line, lamp posts, fences, stacked blocks and ladder frames in the distance; ladders and bars with real orange rungs; rows of small material patches on the floor. Make our own grid texture (or CC0 with credit), scaled in metres so a player can read distances. The course keeps its stations, colliders, positions and names; pits stay pits with a tiled bottom. Beside the course, an open part to run about freely with blocks of rising height, walls, ledges and poles. Hints on a dark panel. The character stays.
- Done when: the existing Parkour tests pass with unchanged positions; pictures of the start, the wall run, the pool, the monkey bars and the free part, next to the reference, show no plain block and no void; every traversal move can be done in the free part; 60 fps at 1080p.
- Human, 2026-12-31, changes the priority: the colours do not matter much, the COURSE does, because it helps us test the interactions with the environment. So first a short plan (one page: the list of stations with their sizes, a top view) for the lead, then build. Every traversal, swim and jump state gets several variants a tester can reach in seconds: heights and gap widths below, at and just past each move's limit (written on the block), approaches at angles, walking and running, moving and thin obstacles, corners, slopes, stairs, low roofs, ledges round a corner, and at least two free lines where moves follow each other without a stop. Labels name the move and the size. The present stations and their tests stay; the look (grid tiles, haze, no void) comes with it and is not the point. The character stays for now (AST task: default humanoid).
- Lead, 2026-12-31: plan docs/design/SMP-94.md approved. Build order: step 1, then step 3 (lines, yard), then 2, then 4; ANI-90's follow-ups need the lines. Section 5's gaps: PHY-110 (platforms carry), GPL-153 (holds follow, steps at a run), ANI-92 (missing moves), ANI-93 (foot IK speed), SCR-93 (states for scripts).
- From PHY-110: drive platforms and the lift with a Kinematic body's linearVelocity / angularVelocity, not its transform; row 12 is PHY-110's demo and human test (it was not seen in a window).
- 2026-12-31: rows 5 to 12 (a452c97e8) reviewed and accepted: 158 stations. Lands when landings reopen. Lead's decision on the test time: CI plays every station, ParkourLabTest split into classes by rows so that shards share them. Faults: GPL-162, ANI-108. Then the look, with Jimbo.
- Lead, 2026-12-31: step 4, the look (1b61b3757), accepted; lands after the rows (a2e294220) and Jimbo. Then only the last run of the rows with Jimbo is left.
- Lead: GPL-153 (holds follow moving objects) lands first; then stations 12.6 (ledge) and 12.8 (bars) expect him to go along (text EN, FR and goal), 12.5 (vault) is checked.
