# ANI-94 test steps (fades start from the pose shown)

A character without an animation controller now goes into every new clip from the pose on screen, at the speed his limbs
had, and the last frame of the fade is exactly the new clip. Characters with a controller play as before.

![Before and after, frame by frame: jump, grab, bars, vault (every third frame)](ANI-94/strips.jpg)

## Try it

1. Create a project from the **Parkour** template, open its `Parkour` scene and press **Play**.
   The sign at each obstacle names its keys.
2. Run and jump in the open.
   - Check: he goes up from his running step. He never stands upright for a moment at the start of the jump.
3. Run at the green wall and jump just before it, so he grabs its edge. Do the same under the monkey bars.
   - Check: his arms go up to the edge or the bar in one movement, without a flash of another pose.
4. Run over the vault box, and slide under the purple bar.
   - Check: no kick of the legs as he starts to run again.
5. Hang from the green wall and let go.
   - Check: his legs do not jerk as he lets go.

Still there, and not part of this task: his head whips round after a vault or a climb, the vault moves in a hurry, and a
side wall run has a jump in its clip.

## Measured

"Pop" is the change in a bone's movement from one frame to the next. "Fade" columns are measured before IK, the pose
that the fade itself makes.

| Move | Pop shown, before | after | Fade, cm | Fade, degrees | End of a fade, cm |
|---|---|---|---|---|---|
| Jump | 40 | 7 | 7 | 22 | 5 |
| Slide | 91 | 10 | 10 | 17 | 4 |
| Wall run | 30 | 12 | 8 | 27 | 7 |
| Grab and climb | 94 | 36 | 12 | 40 | 15 |
| Ladder | 291 | 38 | 22 | 22 | 15 |
| Bars | 141 | 33 | 28 | 10 | 5 |
| Swing | 66 | 41 | 39 | 16 | 6 |
| Vault | 68 | 71 | 36 | 78 | 53 |

Why some stay over the targets (15 cm, 20 degrees, 10 cm at the end):

- **Vault:** the clip itself, played three times as fast as it was made. The 53 cm and the 71 cm come after the fade has
  ended; the 71 is the hand let go by IK. Tasks 5 and 6 of `docs/design/ANI-90.md`.
- **Grab, ladder:** 36 cm is the climb clip's own foot, long after the fade; the 15 cm at the end is the same clip, also
  played fast. The 38 cm is a hand that IK takes to the edge. The 22 cm is the roll off the ladder: its clip ends
  2.8 m from the body (task 5), so he now glides back in 0.2 s instead of jumping.
- **Bars, swing:** the body is pulled to the bar in one frame while the pose stays in place. Seen in the world, the
  pops are 16 cm (bars) and 30 (swing, a hand that IK lets go). Task 6.
- **22 to 40 degrees:** toes, feet and small joints of clips that turn that fast themselves.
- **Pole** is worse: 15 cm before, 26 now. IK takes the hands to the pole while the arms still leave the run. Before
  IK it is 7 cm.

The head turns 13 degrees a frame in a jump (10 before), because it keeps the speed it had, and up to 133 after a vault
(131), which is the look at the goal (task 10).

**Cost:** 50 characters (53 bones) that all fade at once: 0.57 ms a frame, 1.19 before. Not fading: 0.35 ms, as before.
The fade allocates nothing per frame (17 KB per fading character and frame before).

**Not changed:** the movement that root motion gives the object still blends the two clips' own movements.
