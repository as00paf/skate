# GPL-40h: characters are plain ECS components (human test)

Last slice of GPL-40. The old "behavior" path is gone: `PlayerController` has no **Behavior** dropdown and no
**Config Path** any more, and nothing else should look different. Scenes are now format 3. **Create a new project**:
a scene saved before this change fails to open with the "saved by an older Skate version ... Recreate it" message.
That is expected (no migration while the engine is in progress).

## MainScene (skate)

1. Open **MainScene** and select the **Skater**. The components are Input State, Player Controller, Ground State,
   Locomotion, Mount Rider, Skate State, Skate Combo, Skate Trick Input, Character Animation, Foot IK, Inventory and
   Equipment, next to the render, animator, skeleton, rigid body and collider.
2. **Player Controller** shows only **Water Response** and **Respawn Delay**: no Behavior, no Config Path.
3. Press Play and walk with WASD or the left stick, run, jump: same as before.
4. Get on the board (E / gamepad Y), push with Shift or the stick forward: the left foot pushes (ANI-42), the board
   rolls; ollie, grind the ledge, manual, bail and respawn in the pool: same as before.
5. Keyboard and gamepad still both work in the one control scheme (INP-20): switch between them mid-run.

## Feature Showcase

1. Open **FeatureShowcase**, go to the **Animation** area (Focus button) and select
   **[Gameplay] Walker (engine components only)** (next to the IK Setup character). It has Input State,
   Player Controller, Ground State, Locomotion and Character Animation, and no Skate component.
2. Press Play: it stands idle (Input State **Source** is None, so it ignores the WASD that flies the camera).
3. While playing, set its Input State **Source** to **Local**, then press W: it walks forward (the camera flies too),
   with Shift it runs, Space jumps. The Locomotion **Runtime** section shows the state (WALK, RUN, AIR) and speed.
   Set Source back to None: it stops.
4. Stop: it is back at its start, Source None.
