# ANI-53: swim states in the controllers (GPL-29 slice a2)

The swimmer now plays the swim clips (ANI-52) through its controller:

- **At the surface:** treading (`swim_tread`) fades into the breaststroke (`swim_surface`) as the swimmer speeds up
  (`swimSpeed`, 0 to 1).
- **Underwater:** the same pair, the idle played slower (`swim_under_idle`, `swim_under`).
- **Dive from the surface:** fades into the underwater stroke over 0.6 s while gameplay tips the body nose down.
- **Body pitch:** the whole body turns about the hips by `swimPitch` (degrees, + nose up), on top of the clip, so it lies
  along the swim direction underwater. It applies only in the four swim loops and fades in and out with them.
- **Strokes:** each pull of the arms fires a `swim_stroke` animation event, two per stroke loop, for the swim sounds
  (AUD).
- **Feet:** foot IK and the foot chains are off in every swim state: the feet never reach for the pool floor.
- `swim_dive_in` (a running dive into deep water) is ready in the controllers; gameplay plays it in slice g3.

Both `skater.controller.json` (the skater on foot) and a new generic `humanoid.controller.json` (on-foot states and
swimming, for any humanoid) have these states.

Mixamo's "Swimming" is a breaststroke, not a front crawl: both arms pull together.

## Steps

1. Open the main scene of a new project (or any scene with the skater). Stop Play mode.
2. Add deep water as in `docs/testing/GPL-67.md` step 2: **GameObject › Water**, Size X and Z 20, Depth 4,
   **Position Y = 2.5**, on flat ground next to the skater.
3. Select the skater. In **Player Controller**, set **Water Response** to **Swim**, and add a **Swim** component
   (Add Component › Gameplay › Swim).
4. Press **Play**, stay on foot (do not get on the board) and walk into the water. Hold **Space** until the head is
   out.
   - Check: at the surface with no input it treads water, upright, legs kicking.
   - Check: the feet do not reach down for the floor.
5. Push **W**.
   - Check: it fades into the breaststroke, lying forward on the water, and the stroke slows back into treading when
     you let go.
6. Press **C** (crouch) once.
   - Check: it tips nose down and fades into the underwater stroke as it dives.
7. Underwater, look down and swim, then look up and swim.
   - Check: the body points down along the swim direction, then up. With no input it hangs upright, treading slowly.
8. Rise to the surface and swim to the edge, then walk out.
   - Check: it treads again at the surface, and out of the water it walks upright (no leftover tilt).
9. Optional, events: open the **Animator** window on the skater's controller in Play mode while swimming forward.
   - Check: the `swim_surface` box flashes twice per stroke loop (the `swim_stroke` events).

Known limits:

- **Sprint:** the stroke does not play faster when sprinting. `swimSpeed` stops at 1 (the full stroke), so sprinting
  looks like normal swimming.
- **Other characters:** the humanoid controller is not in the Animator inspector's controller list yet. Other
  characters get it from gameplay or an editor change.
