# SMP-63: the Racing car drives with weight

The car of the **Racing** template is tuned, has driver assists, and its tyres follow the ground's surface.

An engine bug came up on the way: in the editor's Play, a rigid body could only turn about the vertical axis, so no car
leaned and no crate tipped over. Exported games did not have it. It is fixed for every scene.

1. Create a new project from the **Racing** template (an older project keeps its old car), open the scene `Racing` and
   press Play.
2. Hold W down the start straight. The car pulls away with a short chirp of the rear tyres and reaches 80 to 90 km/h
   before the corner.
3. Lift and press S before the corner, then hold D. The car turns in at once, its body leans to the outside, and it
   stays on its wheels. Try the corner too fast: it runs wide, it does not roll over.
4. At speed on the straight, hold D, then A: the car changes direction without spinning.
5. Miss a corner after a long straight and drive into the gravel: the car slows down quickly and turns badly. The brown
   and green strips beside the track slow it less.
6. Drive a clean lap: 17 to 20 s is fast.
7. Optional: set the project's physics backend to Jolt and drive again. It feels the same, with a little less lean.
8. Open the **Feature Showcase**, press Play and push or shoot a crate: it tumbles in the editor as in an exported game.

To watch the launch and the first corner without driving: `tools/herdr/build.sh run editor --project <project> --play
--input docs/testing/SMP-63.jsonl --seconds 36` (the car sets off after about 26 s, so that loading is over).

Automated, on Bullet and on Jolt: `RacingCarFiguresTest`, `RacingTemplateTest` (three laps at racing pace) and
`RigidBody3DInitTest` (a body still tips after its component is initialised or reset).

## The physics fix in the other scenes, checked by the agent (2026-12-23)

Played in the editor's window with scripted input, on Bullet, on new projects. Nothing relied on the old lock, so no
scene needed a change.

- **Skate, MainScene** (`--input docs/testing/SMP-63-skate.jsonl`): the skater mounts, turns both ways and lands a
  kickflip; skater and board stay upright. In a second run he walks into the crate, which pushes the barrel: both slide
  and stay upright. The character's own body is locked upright by `RigidBodyCharacter`, not by the removed code.
- **Feature Showcase**, 50 s of play, tilt and spin of 14 bodies logged every 8 s: the crate stack and the 10-box tower
  stand still, the ball, hull, crate and barrel come to rest, the pendulum swings in its plane, the lamp hangs at its
  limit, the slider stays level, and the car drives and stops on its wheels. The ragdoll falls and lies still. In the
  destruction area only the crates meant to break do; in the water the floating crates tilt with the waves.
- Not played: a bail, a gamepad, and Jolt in a window.
