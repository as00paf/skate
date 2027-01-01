# Cameras

| Component | Use |
|-----------|-----|
| `FollowCameraComponent` (GPL-05) | Third-person game camera: follow, orbit, spring-arm collision, shake. Driven by `FollowCameraSystem` while the scene runs. |
| `FreeFlyCameraComponent` (TLG-09) | Fly the camera while the scene runs: WASD/E/Q, Shift and right-drag look, or a gamepad (the left stick flies, the right stick looks, RT / LT go up and down and LB is faster). It holds still while a modal menu is open. It stays `groundClearance` metres (2 by default) above the terrain, also under water; 0 lets it fly through the ground. |
| `CameraFocusComponent` (TLG-09) | Fly the camera to named viewpoints, optionally from runtime UI buttons. |
| `FirstPersonCameraComponent` (GPL-22) | Camera at a target's eyes, looking the way it faces. Driven by `CameraCycleSystem` while the scene runs. |
| `CameraCycleComponent` (GPL-22) | Switch the active camera between several scene cameras from an input action and/or a runtime UI button. |

## Follow camera

Add **FOLLOW_CAMERA** to a camera object (Properties > Add Component). It follows the top-level object named by
`targetName` (default `Skater`, which is what the default project's `Camera` follows). The inspector does not edit
text fields yet, so set another target in code or in the scene file. Every value below is a field of the component, so it is
tuned in Properties and saved with the scene. In edit mode the camera stays where it was placed; each Play snaps it
behind the target.

| Group | Fields | Behaviour |
|-------|--------|-----------|
| Follow | `distance`, `pivotHeight`, `followSharpness` | Looks at a pivot `pivotHeight` above the target's origin from `distance` behind it; the pivot trails the target (higher sharpness = tighter). |
| Hanging and swinging | `bodyAimSharpness` | While the target hangs from a ledge or swings on a bar (`TraversalComponent`), the camera aims at the middle of its body instead of above its feet, so head and feet stay in view with the feet in the air. The aim eases there and back at `bodyAimSharpness`. Under monkey bars the camera ducks instead (see Low ceilings). |
| Player presets | `usePlayerPresets`, `presetSharpness` | When the target has a `MountRiderComponent` with Camera Framing on, its walk or ride framing (the Skater: walk 4 m / 1.4 m, ride 6 m / 1.0 m) replaces `distance` and `pivotHeight`, blended smoothly. |
| Orbit | `pitch`, `minPitch`, `maxPitch`, `orbitSensitivity` | The target's look input (`InputStateComponent.cameraLook`: right stick, or the mouse when captured) turns the camera around the pivot. A held stick turns it at the same speed at any frame rate (`LocomotionComponent.lookStickSensitivity`, degrees per 1/60 s: the default 2 is 120 degrees per second); the mouse turns it by its travel. Pitch is in degrees, + looks down. |
| Auto align | `autoAlign`, `autoAlignDelay`, `autoAlignSharpness`, `autoAlignMinSpeed`, `autoAlignMaxAngle` | After `autoAlignDelay` seconds without look input, while the target moves faster than `autoAlignMinSpeed`, the camera swings back behind it and returns to `pitch`, but only while the target faces within `autoAlignMaxAngle` degrees of the view (default 40, for a character that runs sideways or toward the camera; use 180 for a vehicle, which can spin). |
| Spring arm | `collision`, `probeRadius`, `minDistance`, `returnSharpness` | A sphere of `probeRadius` is swept from the pivot to the camera (`CameraObstacles`, ignoring the target's own body and triggers). The arm shortens at once to stop in front of the hit, never below `minDistance`, and eases back out at `returnSharpness` when clear. Bars never pull it in: a Climbable swing bar or pole, or box, capsule and cylinder colliders at most 0.2 m thick in two directions (a rail, a lamp post). Walls behind a bar still do. |
| Low ceilings | `duckUnderCeilings`, `duckHeadroom`, `duckSharpness` | Where a fixed ceiling is within `duckHeadroom` above the pivot (a bar, a tunnel), the pivot drops below it and the pitch levels out as far as the arm needs to reach full length. The camera stays down until its usual pose is clear, then rises at `duckSharpness`. The player's distance, height and pitch are kept. While the target hangs from monkey bars (`TraversalComponent`), the bars count as such a ceiling at any headroom, so the camera stays under them with his hands in view. Monkey bars over a target on foot count up to the camera's height, and they never pull the arm in. A single bar is no ceiling. Needs `collision`. |
| Speed and corners (for vehicles, off by default) | `speedFov`, `speedFovAt`, `lookAhead`, `lookAheadMax`, `maxTrail` | The field of view widens by up to `speedFov` degrees at `speedFovAt` m/s, by the horizontal velocity of the target's physics body: a target moved by its position, or with a kinematic body, widens nothing. The player's own FOV setting widens in proportion. The view turns up to `lookAheadMax` degrees into a corner, to where the target will be heading in `lookAhead` seconds, unless the player is looking around. The pivot never trails the target by more than `maxTrail` metres (0 = no limit). |
| Shake | `shakeDecay`, `shakeMaxOffset`, `shakeMaxRoll`, `shakeFrequency`, `impactShakeImpulse`, `impactShake` | `shake(amount)` adds trauma (0..1), which decays at `shakeDecay` per second; offset and roll scale with trauma². A collision on the target with an impulse of at least `impactShakeImpulse` adds `impactShake`. |

A script's `teleport` of the target's body puts the camera behind it at once, at the component's `pitch`. A script that
calls it every frame therefore holds the camera there and takes the player's look away.

Scripts reach the speed and corner fields, the shake, the field of view (`fov`, and `currentFov` for the widened one) and a turn round the target (to look back) through
`ScriptFollowCamera`: see [scripting-api.md](scripting-api.md).

The maths is in `engine/gameplay/camera` (`FollowCameraRig`, `ChaseView`, `SpringArm`, `CameraShake`) and runs without GL or
physics, behind a `SphereProbe`; see `FollowCameraRigTest`, `FollowCameraSystemTest` and `FollowCameraFromDiskTest`.

## Camera cycle and first-person camera

Add **CAMERA_CYCLE** to any object (the default project puts it on `Camera`). While the scene runs, each press of
`actionId` (default `camera.cycle`: C, gamepad Back/View; rebind it under Gameplay > Camera in the key bindings) or
click on the runtime UI button named `buttonName` makes the next camera of `cameraNames` (comma-separated object
names) the active one. The position in the cycle comes from the active camera, so Restart and Stop/Play, which go
back to the scene's default camera, start the cycle over. The action is added by `CameraCycle.bindDefaults`, next to
the UI actions, so the input domain's `DefaultActions` are unchanged.

Add **FIRST_PERSON_CAMERA** to a camera object for an eye view of `targetName`: `eyeHeight` above its origin,
`forwardOffset` ahead of it (so the head mesh does not block the view), tilted down by `pitch` degrees and eased at
`followSharpness`. It stays ahead of the target's eyes when he leans forward or outruns the easing. When the target dies the camera drops to `deathEyeHeight` and leans by `deathRoll` degrees in
`deathFallSeconds`, and stops looking.

While it looks, a first-person camera also shows what its target's weapon does (`WeaponHolderComponent`):

| Part | Fields | Behaviour |
|------|--------|-----------|
| Aim down sights | the weapon's `aim`: `zoom`, `seconds`, `spreadScale`, `moveScale`; the holder's `aimAction` | Holding the action (right mouse button by default) narrows the camera's `fov` until the view is magnified `zoom` times, in `seconds`, and back when let go. The spread shrinks to `spreadScale`, the character walks at `moveScale` and never runs, and the look slows by the zoom. A reload, a weapon switch and death lower the weapon. |
| Recoil | the weapon's `recoil`; `recoilRecovery` | Each shot pushes view and aim up by `recoil` degrees; they come back at `recoilRecovery`. |
| Shake | `explosionShake`, `explosionShakeRange`, `shakeDecay`, `shakeMaxOffset`, `shakeMaxRoll`, `shakeFrequency` | An explosion (`Exploded`) adds `explosionShake` of trauma inside its radius, fading to none `explosionShakeRange` metres further. It moves and rolls the view; the aim stays on the crosshair. |

The player sets the look on the pause menu's [Camera page](#the-pause-menus-camera-page). The choices multiply the
scene's `lookSensitivity` and `invertY`.

A fixed camera needs no extra component: place a plain camera and aim it.

## The pause menu's Camera page

The pause menu shows a **Camera** row, which opens a page of settings, when the scene has at least one of these cameras.
Nothing has to be added for it. The page holds the rows of each kind the scene has:

| The scene has | Rows | Option ids |
|---|---|---|
| An enabled `FollowCameraComponent` | Distance, height, field of view, invert (X, Y or both) | `camera.distance`, `camera.height`, `camera.fov`, `camera.invert` |
| An enabled `FirstPersonCameraComponent` with `look` on | Mouse, stick and aimed sensitivity (25 to 300 %), vertical invert for mouse and stick | `look.mouse`, `look.stick`, `look.aimed`, `look.invert_mouse`, `look.invert_stick` |

The choices are saved with the player's game settings and apply on top of the values set in the scene.

To hide the whole page, untick **Camera page** in Project Settings > Game > Pause menu options, or run
`skate op project.setPauseMenuEntryShown . --entry Camera --shown false`. To hide one row, untick that option in the same
list, or run `skate op project.setPauseMenuOptionShown . --option camera.fov --shown false`. A page with every row
hidden is not shown. Both lists are in the project's `game.settings.json` (`hiddenEntries`, `hiddenOptions`), and editor
Play, the exported game, `skate run`, `skate test` and `scene.capture` all follow them. A hidden setting still applies its
saved value or its default. New projects from most templates start with some of these rows hidden.

The maths is in `CameraCycle` and `FirstPersonCameraRig` (`engine/gameplay/camera`); see `CameraCycleTest` and
`CameraCycleSystemTest`.
