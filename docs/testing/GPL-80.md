# GPL-80: Parkour controls and jump rework

Setup: in the editor, **New Project**, pick the **Parkour** template, any name (an older Parkour project keeps the old
runner: make a new one). The project opens on the `Parkour` scene. Press **Play** (the first Play compiles
`course.kts`; wait for it).

Controls: **W A S D** move (relative to the camera), **Shift** run, **Space** jump / vault / grab / climb, **Left Ctrl**
let go, **A / D** shimmy while hanging, **hold the right mouse button and drag** to turn the camera, **R** restart.
A gamepad works too: left stick move, right stick camera, A jump, LB let go.

## Defects fixed

| # | Defect | Fix |
|---|---|---|
| 1 | The jump left the ground 0.9 s after Space (a wind-up), while the runner kept running. | `takeOffTime` defaults to 0: the jump leaves on the next frame. |
| 2 | The jump was an impulse added to the vertical speed: its height depended on the mass and was lower going down a slope or after a ground snap. | `jumpHeight` (m) replaces `jumpImpulse`: the take-off sets the vertical speed that reaches that height under the scene's gravity. |
| 3 | Coyote time did nothing: a jump just after walking off an edge was ignored. | A jump within `coyoteTime` (0.12 s) of leaving the ground takes off. |
| 4 | A Space press just before landing was lost. | The press is buffered for `jumpBufferTime` (0.15 s) and jumps on landing. |
| 5 | Every jump had the same height. | Letting go of Space while rising keeps `jumpReleaseScale` (0.5) of the rising speed: tap for a hop, hold for the full jump. |
| 6 | In the air, the stick turned the flight around at once; without Shift a running jump slowed to walking speed in mid-air. | The stick bends the flight at `airControl` (0.3) of the ground acceleration, and the run-up's speed is kept. |
| 7 | No camera control on keyboard and mouse: nothing captures the cursor, and the look action has gamepad bindings only. | Dragging with the right mouse button turns the camera (the cursor stays free). |
| 8 | The camera swung back behind the runner whatever its direction, so A or D (camera-relative) ran in a circle. | It swings back only while the runner faces within `autoAlignMaxAngle` (40°) of the view. |
| 9 | The runner was a box rigid body with friction 1.2: it caught on box corners and stair edges, could tip over, and stuck to walls in mid-air. | The runner is a `CharacterBody3D` capsule (as the Feature Showcase walker). The course script still teleports it on R and on a fall. |
| 10 | Ledges were only grabbed with Space while standing: jumping at a wall from a step too far, or falling past an edge, never grabbed it. | `airGrab`: in the air, an edge at hand height ahead is grabbed. `regrabDelay` (0.5 s) stops a let-go from grabbing the same edge again. |
| 11 | R while hanging put the runner back on the ledge on the next frame. | A body moved more than 1.5 m away from where its move placed it ends the move. |

Every tuning value above is on the runner's **Locomotion**, **Traversal (Parkour)** and the camera's **Follow Camera**
components, with EN/FR labels and tooltips.

## In the editor

1. Select `Runner`.
   - Expected: it has **Character Body** (no Rigid Body, no Box Collider). **Locomotion** shows **Jump Height (m)** 1, **Take-off Time** 0, **Coyote Time** 0.12, **Jump Buffer (s)** 0.15, **Jump Release Scale** 0.5, **Air Control** 0.3. **Traversal (Parkour)** shows **Grab in the Air** ticked and **Regrab Delay (s)** 0.5.
2. Select `Camera`.
   - Expected: **Follow Camera**, Orbit section, has **Auto Align Max Angle (°)** 40, greyed out when **Auto Align** is unticked.

## In Play

3. Press **Space** while standing still.
   - Expected: the runner leaves the ground at once (no crouch delay) and rises about 1 m. Tap Space quickly: a lower hop (about a quarter of the height).
4. Hold **Shift + W** and press **Space** while running toward the first orange box from about 4 m.
   - Expected: before the box, it vaults it on its own (auto-vault) and keeps running. Away from the boxes, a running jump keeps its speed in the air.
5. In a running jump, pull **S** in mid-air.
   - Expected: the runner slows a little and lands short. It does not turn around in the air.
6. Walk off the side of the stairs' landing and press **Space** just after the feet leave the edge.
   - Expected: it still jumps (coyote time).
7. Jump, and press **Space** again just before landing.
   - Expected: it jumps again as soon as it lands, without a second press.
8. Hold the right mouse button and drag left and right, then up and down.
   - Expected: the camera turns around the runner. Releasing the button stops it; the cursor stays visible.
9. Without touching the mouse, hold **A** (or **D**) for 3 s.
   - Expected: the runner runs to the left (right) of the screen in a straight line; the camera does not swing behind it and it does not run in a circle. Then hold **W**: after about 1.5 s the camera eases back behind it.
10. Walk into the first blue wall: the runner stops against it, does not stick to the wall, and slides down if it jumps against it.
11. Step back about one metre from the first blue wall, face it, and press **Space**.
    - Expected: the runner jumps and grabs the edge in the air, then hangs. Press **W**: it climbs onto the top.
12. Hang on the first blue wall again, press **Left Ctrl**.
    - Expected: it lets go and falls to the floor; it does not grab the edge again on the way down.
13. Hang on the second blue wall, shimmy with **D** to the open end and climb (as in TLG-41 steps 8 and 9); while hanging anywhere, press **R**.
    - Expected: the runner is back at the start, standing, and walks normally.
14. Run the course to the yellow pad.
    - Expected: *Finished in m:ss.s!*; every station (vault, stairs, climb, shimmy) can be crossed without fighting the controls.

## Automated

- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.gameplay.LocomotionStepTest"`: jump timing and height
  (`Jump_*`, `JumpArc_*`: the held apex equals `jumpHeight` under any gravity; a tap is cut), coyote time, the jump
  buffer and air control; `LocomotionMathTest` for the pure rules.
- `--tests "com.pafoid.skate.engine.ecs.systems.CharacterBodyGameplayTest"` and
  `--tests "com.pafoid.skate.game.samples.FeatureShowcaseWalkerTest"`: a held jump peaks at `jumpHeight` on Bullet,
  Simple and Jolt.
- `--tests "com.pafoid.skate.engine.gameplay.traversal.TraversalLedgeTest"`: the air grab, no grab below the hands,
  the regrab delay, the teleport letting go. Vault, step-up, wall run, climb and ladder triggers stay covered by
  `TraversalVaultTest` and `TraversalClimbTest`.
- `--tests "com.pafoid.skate.templates.ParkourTemplateTest"`: the runner's body and tuning; a jump short of the climb
  wall catches its edge in the air.
- `--tests "com.pafoid.skate.engine.gameplay.camera.FollowCameraRigTest"`: auto-align only within the max angle.
