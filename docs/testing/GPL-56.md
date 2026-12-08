# GPL-56: parkour ledges: grab, hang, shimmy, climb up, drop (ANI-33 slice i6)

A character with the **Traversal (Parkour)** component (GPL-55) can now also use ledges. A ledge is an edge 1.2 to
2.2 m above the feet, with a wall under it and a top to stand on.

- **Grab:** press **Space** within about half a metre of the wall, facing it. The body jumps up and hangs under the
  edge. It is kinematic, so it stays attached to the edge: it does not fall or slide. Pressing Space far from the
  wall is a normal jump.
- **Hang:** the hands are on the edge. On a character with an IK Setup using the PARKOUR preset (ANI-46), the feet
  go on the wall and the hips press against it.
- **Shimmy:** while hanging, move sideways along the edge. Movement stops with a hand at the edge's end. It never
  goes past the end and never lets go there.
- **Climb up:** while hanging, press **Space**, or push toward the wall. The body rises up the wall and stands on the
  top. If there is no room to stand there (a low ceiling, say), the climb is refused and the character keeps hanging.
- **Drop:** while hanging, press **Left Ctrl** (crouch), or pull away from the wall. The character lets go at once:
  the body is dynamic again and falls.

Movement while hanging is camera-relative, as for walking. With the camera behind the character, looking at the
wall:

| Key | Action |
|---|---|
| **W** | climb up |
| **S** | drop |
| **A** / **D** | shimmy left / right |

The component's inspector has a new **Ledges** toggle and a **Ledge** tuning section, with EN/FR tooltips: durations,
hang depth, wall gap, shimmy speed, hand spread, stick threshold, drop push, feet, hips and body size. The **Live
State** section also shows:

- **Move:** GRAB, HANG, SHIMMY or CLIMB_UP.
- **Last Ledge Refusal:** EDGE_TOO_SHORT, BLOCKED or NO_ROOM.

There are no ledge animation clips yet (slice i8 imports them). The body moves, but the pose stays the Walker's
idle or walk pose. The Walker has no IK Setup, so its hands and feet do not reach.

## Steps (Feature Showcase)

1. Open **FeatureShowcase** and go to the **Animation** area (Focus button). Find
   **[Animation] Ledge wall (jump near it: hang, shimmy, climb up, drop)**. It is a blue wall, 2 m high and 3 m long,
   0.9 m to the left (toward -X) of **[Gameplay] Walker (engine components only)**.
2. Select the Walker.
   - Expected: its **Traversal (Parkour)** component has **Ledges** ticked and a **Ledge** section, each field with a
     tooltip. **Animations** lists GRAB, HANG, SHIMMY and CLIMB_UP.
3. Press **Play**, select the Walker, and set its Input State **Source** to **Local**. Turn the view so that the wall
   is straight ahead and the Walker is between you and the wall. The camera flies with WASD too.
4. **Grab.** Walk (W) into the wall until the Walker stops against it, then press **Space**.
   - Expected: the Walker rises and hangs with its feet just off the ground, close to the wall and still.
     **Live State › Move** reads GRAB briefly, then HANG. **Ahead** read LEDGE before the jump.
5. **Shimmy.** Hold **D**.
   - Expected: it slides along the wall at a slow walk (Move: SHIMMY), and stops about a hand's width from the wall's
     end. Keep holding D: it stays at the end, still hanging. Hold **A**: it goes back and stops at the other end.
     Release: Move reads HANG.
6. **Drop.** Press **Left Ctrl**.
   - Expected: it lets go and falls to the ground, a little away from the wall. Move reads NONE. Walking works again.
7. **Climb up.** Grab again (Space by the wall), then press **Space** again.
   - Expected: it rises up the wall and ends standing on the top, near the edge (Move: CLIMB_UP, then NONE). Walk
     off the top and it falls back down. Grab again and hold **W** instead: it climbs up the same way.
8. **Pull away.** Grab, then press **S**.
   - Expected: it drops, as in step 6.
9. **No room on top.** Stop. Select **[Animation] Vault box (run into it, or jump near it)** and set its position
   to X **9.9**, Y **2.55**, Z **17** (the Walker's Z). It now sits on the wall's top, 0.3 m back from the edge, in
   front of the Walker. Play, set Source to Local, walk straight into the wall (W, no turning), grab (Space), then
   press **Space** again.
   - Expected: no climb. **Last Ledge Refusal** reads NO_ROOM, and the Walker keeps hanging. Ctrl drops it. Stop and
     undo the move.
10. Stop.
    - Expected: everything is back where it started.
