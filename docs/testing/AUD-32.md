# AUD-32: Parkour footsteps per surface (slice AUD-32c, SMP-52)

The Parkour course's blocks now have their own surfaces, so each material plays its own footsteps and landings
(AUD-33). Before this change every block used the default surface, `concrete`.

| Block (scene object) | Surface | Look |
|---|---|---|
| `Floor`, `Floor past the gravel`, `Floor beyond the pool *` | concrete | grey |
| `Gravel patch` (z -13 to -19, between the vault box and the stairs) | **gravel** | brown, new |
| `Vault box (run into it)` (a wooden crate) | **wood** | orange |
| `Stairs ...`, `Step up ...`, `Ledge ...`, `Drop ...`, `Shimmy wall ...` (concrete ledges) | concrete | as before |
| `Wall run ...`, `Side wall ...` | brick | red |
| `Shimmy roof`, `Ladder platform` (metal roofs) | **metal** | dark grey (the ladder platform was stone, it is now roof grey) |
| `Climbing wall ...`, `Balance beam ...` | wood | brown |
| `Ladder ...`, `Pole ...`, `Monkey bars ...`, `Swing bar ...`, `Slide bar ...`, `Crawl tunnel ...` | metal | as before |
| `Pool floor`, the pool walls, `Pool far edge` | tile | as before |

The sounds are placeholders: they tell the surfaces apart but are not final. To see a block's surface, select it: the
**Surface** field of its Render component's material.

## A. Automated check

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.ParkourSurfacesTest"`
   Expected: exit 0. `CourseBlocks_ResolveToTheirOwnSurfaces` reads the surface the engine resolves for each block.
   `WalkingEachBlock_PlaysItsOwnSurfacesFootsteps` builds the course on real Bullet physics with the ground probe and
   the audio system on a fake audio device, stands the runner on the floor, the gravel patch, the vault box, the
   ledge, the wall run wall, the shimmy roof, the climbing wall, the ladder platform and the balance beam, walks one
   second on each, and checks that the probe reads the block's surface and that only that surface's footsteps play.

## B. Editor Play (speakers on)

2. Create a new project from the **Parkour** template (or `skate sample parkour --dir <folder>`), open the **Parkour**
   scene, turn your speakers on and press **Play**.
3. Walk forward with **W**.
   - Expected: concrete footsteps on the grey floor.
4. Hold **Shift** and run at the orange **Vault box**; the runner vaults it and lands on the brown patch behind it.
   - Expected: the landing and the steps on the brown patch crunch (gravel), clearly unlike the concrete before it.
     Back on the grey floor before the stairs, the steps sound like concrete again.
5. Jump onto the vault box (stop in front of it, **Space**) and walk along its top with **A** or **D**.
   - Expected: hollow wooden steps.
6. Go up and down the **Stairs**, then walk onto the **Step up**.
   - Expected: concrete steps.
7. Grab the blue **Ledge** (**Space** at it), climb up (**W**) and walk along its top.
   - Expected: concrete steps.
8. Climb the yellow **Ladder** onto the **Ladder platform** (the dark grey roof) and walk on it.
   - Expected: metal steps, ringing. Run off the far side: the roll lands on the floor with a concrete landing.
9. Climb the brown **Climbing wall** and walk on its top.
   - Expected: wooden steps.
10. Past the pool, walk the brown **Balance beam**.
    - Expected: wooden steps, slower ones (the careful walk).
11. Press **Stop**.
    - Expected: every sound stops.

Optional, the run lane: `tools/herdr/build.sh run editor --project <parkour project> --play --input
docs/testing/AUD-32-walk.jsonl --video --seconds 16` holds W and Shift from Play: in the video the runner vaults the
box and runs over the brown gravel patch about 1.8 s after the clock starts, then up the stairs.

## Run by the agent (2026-12-21)

- `ParkourSurfacesTest` (both tests), `ParkourTemplateTest` and `ParkourFootstepAudioTest` (AUD-33's concrete check,
  unchanged by the split floor).
- Run lane on a project generated from this branch: job `20261221-212631-samples-1652` (video): the runner vaults the
  box and runs on the brown gravel patch (clock 0:01.8), then climbs the stairs. The saved scene keeps each block's
  surface (`"surface": "gravel"`, `"wood"`, `"metal"`, `"brick"`, `"tile"`).

Not run by the agent: listening (part B needs speakers and a human at the controls). No Parkour screenshot exists in
the repo to refresh; the look changes only by the brown gravel patch and the ladder platform's roof grey.
