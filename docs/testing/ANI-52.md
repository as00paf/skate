# ANI-52: Mixamo swim clips (GPL-29 slice a1)

The three Mixamo swim downloads are now five engine clips under `engine:Animations/Swim/Mixamo/`. The FBX files are
not in the repository. No gameplay plays them yet: the swim states come with GPL-29 (g1 to g5, then a2 wires them
into the controllers). For now you can only look at them on their own.

| Clip | From | Loops | Moves |
|---|---|---|---|
| `swim_tread` | Treading Water | yes | in place |
| `swim_surface` | Swimming | yes | in place |
| `swim_under` | Swimming (the same motion, its own name) | yes | in place |
| `swim_under_idle` | Treading Water (the same motion, its own name) | yes | in place |
| `swim_dive_in` | Run To Dive | no | 1.8 m forward and 1.7 m down over 0.53 s (the dive from the top of the jump; ANI-55 cut the run-up) |

To build the clips again (only needed when the downloads change), run `tools/scripts/mixamo_swim.sh` from WSL. It
reads `~/mixamo/swim`.

## Steps

1. Create a **new** project, open the **Feature Showcase** scene and go to the Animation area.
2. Find the five characters in the row of the `[Animation] Parkour state: ...` characters, right of them. They are
   named `[Animation] Swim clip: swim_tread`, `swim_surface`, `swim_under`, `swim_under_idle` and `swim_dive_in`, left
   to right.
   - Check: `swim_tread` and `swim_under_idle` tread water (legs kicking, arms sculling), upright.
   - Check: `swim_surface` and `swim_under` do a front crawl, the body lying forward at about hip height (it floats
     in the air here: there is no water under them).
   - Check: `swim_dive_in` dives head first from the top of a jump. It stays on its spot: the root is pinned here, and gameplay
     follows its movement in the water.
   - Check: no character slides away and snaps back, and the loops have no visible jump when they restart.
3. Optional: open one of the clips in the Animation editor and check the length (3 s for treading, 4.5 s for the
   crawl, 0.53 s for the dive).

Known limits:

- On dry ground the crawl clips float at hip height: the water and the swim states (GPL-29) place the body. The
  underwater tilt (`swimPitch`) is added by the controller (a2), not by the clip.
- The underwater clips are copies of the surface ones (no breaststroke was supplied); `swim_under_idle` is played
  slower by the controller (a2), not by the clip.
