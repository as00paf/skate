# SMP-3: Samples overhaul, what is still missing

Status: proposal for the lead's approval. No code.

**Main finding: three of the eight samples are good enough (Marble Run, Tetris, Feature Showcase). Parkour is the one
that still looks unfinished; it was never overhauled. The other four need one or two small tasks each.**

## How it was checked

2026-12-31, on landing's engine: each template created with `skate create`, exported, and run in the run lane with an
input timeline, two runs each for all but Marble Run and Tetris. The test monitor is 1920x1200, so the full-screen game
is 1920x1200, not 1080p. Not judged: sound, French, a real gamepad, the editor's own view of the project, and most
Showcase stations (seen: the overview and the Characters zone; the stations were reviewed in SMP-81 to SMP-87).

![First view and play of each sample](SMP-3/samples.jpg)

## Each sample

The number is the one in the picture.

| Sample | Shows | Verdict | Still missing |
|---|---|---|---|
| 1 Parkour | Traversal moves, IK, swimming | **Not good enough** | The moves and the hint at each station are good. The place is not: plain coloured boxes with no texture, on nothing. The pits and the space round the course are the grey underside of the sky. The monkey bars are one flat slab, without bars. White hints lie over pale blocks and cloud. |
| 2 Skate (default template) | Board, tricks, cameras, replay | Good, two flaws in the first minute | The hall and the riding look finished. The two dark cubes in front of the player are the hat and glasses: plain crates, although `skate_cap.glb` and `skate_glasses.glb` are bundled. A player who walks off first and then presses E gets no answer: the board is out of reach and nothing says to press R. |
| 3 FPS arena | Weapons, AI, destruction, minimap | Plays well, looks bare | Guns, hands, crates and the target range look good. Walls, floor, cover and platform are flat colours. Enemies are one solid red or blue from head to foot, because their colour replaces the character's material. |
| 4 Big Island | Terrain streaming, scatter, ocean | Good as a test world, one defect | W is the first key a user presses, and from the start view it flies through the ground: after 15 s the camera is under the island and sees only sky (headless: y = -29.8). The first view has no trees and no rocks (none within 600 m), so scatter, one of its three subjects, is not seen. It says "Aim at a crate" while the plateau in the crosshair is 110 m away and the reach is 60 m. |
| 5 Racing | Vehicle, surfaces, chase camera | Good, one flaw | Circuit, car and handling look finished. The lap, time, speed and hint texts have no panel and get lost on the buildings, the trees and the clouds. |
| 6 Feature Showcase | Every feature | **Good enough** | Nothing to propose. It is dense, but zones, list and instructions lead the way. |
| 7 Marble Run | Script game, ocean, particles | **Good enough** | Nothing to propose. The best first minute of the eight: goal, arrows and gems are clear at once. |
| 8 Tetris | Menu, 2D-style game, saves | **Good enough** | Nothing to propose. Its name is question 3. |

Every sample shows its instructions at the start, and they match the controls used here. Frame time after loading was
about 8 ms (the display's limit) in seven samples and 16 ms in the Showcase.

## Proposed tasks

In the order a user notices them. S is one small change in a few files; M reworks how a whole scene looks.

1. **Parkour: a real place instead of coloured blocks** (SMP, M)
   - Do: textured concrete, brick, wood and metal by each block's surface, with the station colour kept as an accent
     (edge or stripe); something under and round the course, so no pit or side shows the sky's underside; real rungs
     on the monkey bars and the ladder; hints on a dark panel. Colliders, station positions and names stay. Theme:
     question 1.
   - Done when: the existing Parkour tests pass with unchanged positions; pictures of the start, the wall run, the pool
     and the monkey bars show no untextured block and no void; 60 fps at 1080p.
2. **Skate: hat and glasses you can recognise, and a hint for a board out of reach** (SMP, S)
   - Do: show the bundled cap and glasses models on a low stand instead of the two crates; when the player presses E
     too far from the board, the HUD says to call it with R (by action, EN and FR). Correct "small boxes" in the
     instructions.
   - Done when: the first view shows a cap and glasses; a scenario walks away, presses E, sees the hint, calls the
     board and rides; pickup and wearing still work.
3. **FPS arena: textured arena and dressed enemies** (SMP, M)
   - Do: textures by surface on walls, floor, cover, platform and ramps, in both scenes; enemies keep the character's
     own texture, tinted red or blue. Layout and colliders stay.
   - Done when: every `Scenarios/` file passes (the minimap baseline unchanged); a picture at 15 m tells a Rusher from
     a Shooter; 60 fps at 1080p with wave 3 in the arena.
4. **Free-fly camera stays above the ground** (GPL, S)
   - Do: an option on `FreeFlyCameraComponent` that keeps the camera a set height above terrain, on by default for new
     components. Water does not stop it: Big Island's test 8 goes under the sea.
   - Done when: a test holds W from Big Island's start view for 15 s and the camera never goes below the terrain; test
     8 still works.
5. **Racing: a HUD that can be read over anything** (SMP, S)
   - Do: dark panels behind the lap and time block, the speed and the hint, as in Marble Run.
   - Done when: every HUD text is readable in pictures at the start gate, beside the town and against cloud, EN and FR.
6. **Big Island: scatter and a crate in the first view** (SMP, S; after 4)
   - Do: scatter rules with the engine's round and pine trees on the lowland, seen from the start; start the camera
     near enough that one crate is within reach. Update the test list in `docs/samples.md`.
   - Done when: the first view shows trees and a crate that B breaks without moving; the 2 km flight has no worse
     frame than today by more than 10%; streaming and scatter tests pass.

Tasks 1, 2, 3 and 5 do not depend on each other. SMP-3 is done when the approved ones are.

## Questions for the human

1. **Parkour: which place?**
   - a) City rooftops (recommended): the pits become gaps between buildings, and Racing's generated buildings can be reused.
   - b) An indoor training hall, in the style of the Skate warehouse.
   - c) An outdoor concrete training park.
2. **Racing: should the player race against something?** Today it is a time trial, alone on the track.
   - a) Leave it a time trial (recommended for now): the driving is the subject, and nothing is broken.
   - b) A ghost of the best lap: one more task.
   - c) Computer-driven cars: needs a driving AI from GPL first, clearly the largest.
3. **Tetris: keep the name?** It is a registered trademark, and users can publish what they make from the template.
   - a) Rename the template and its title to a neutral name such as "Falling Blocks" (recommended; one S task for SMP).
   - b) Keep it.
