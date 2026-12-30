# SMP-75: Parkour puts the runner back at the last station, and its hints name your buttons

## Steps

Create a new project from the **Parkour** template (an older project keeps its old script and texts) and press **Play**.
W A S D move, Shift runs, Space jumps and grabs.

1. Run past the orange box and stop on the grey stairs. Turn right and walk off the side of the course.
   - Expected: after a short fall the runner stands in the middle of the course between the box and the stairs. The time
     keeps running.
2. Go on to the blue wall under the low roof (after the red, blue and green walls). In front of it, walk off the side.
   - Expected: he is back a few metres before that wall, not at the start.
3. Walk back towards the start, past the green wall, and walk off the side there.
   - Expected: he is back before the low roof again, the last station he reached.
4. Press **R**, then walk straight off the side without going forward.
   - Expected: both put him at the start with the time at 0:00.0.
5. Run to the stairs again, open the pause menu (**Esc**) and choose **Restart**, then walk off the side at the start.
   - Expected: he is at the start, not at the stairs.
6. Read the line at the top at each wall.
   - Expected: it names the keys: "Space to grab", "Left Ctrl to let go", "D / A".
7. With a gamepad, push a stick, press **R** (or Y) and look at the **How to play** panel (right stick click), then read
   the line at the top on the way.
   - Expected: the move line reads "Left Stick   move, shimmy", the stick once. The hints name A, Left Stick and the
     shoulder buttons, no key.
8. Stop. In **Window > Key Bindings**, change **Jump** to **F**, press Play and go to the blue wall.
   - Expected: "Ledge: walk to the wall, F to grab, then F again to climb up". Reset the binding afterwards.

The template offers no Save. A game that adds one keeps the last station in its save: after a load the runner stands at
that station, with the time he reached it.

## Automated

- `ParkourStationsTest`, the real scene with its physics, no window: a fall off the side at the shimmy wall and one near
  the pole end at their stations; after save, restart and load the runner is at the saved station, and a fall from
  before it ends there; no hint names a key on a gamepad, 14 name one on the keyboard, a changed key shows.
- `ActionPlaceholdersTest`: move names the stick once.

## Run by the agent (2026-12-29)

- Exported game in a window, scripted gamepad, the runner moved to the ladder (job `20261229-182939-samples-52c8`): the
  panel reads "Left Stick   move, shimmy" and the ladder hint, the longest, fits on one line at 1920x1200.
- Not seen in a window: the fall off the side and a changed key (both covered above without a window), and a real
  gamepad.
