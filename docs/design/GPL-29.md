# GPL-29: Swimming, on the surface and underwater

Status: **APPROVED by the lead and the human, 2026-12-08.**
- The decisions are in §9; where they differ from the body, §9 wins.
- The final slices are in §8.

Source: REN-29 §8.3, human answer Q4 (2026-11-10). Today the skater bails in water and respawns. Later, the skater
swims, on the surface and underwater. This note designs that "later": the GPL swim states and controls, the
underwater follow camera, and what ANI (swim clips) and AUD (underwater filter) must provide, split into one slice per
domain (§8).

## 1. Goal

- Any player character (not only the skater) can **swim**:
  - tread water and swim at the surface;
  - dive, swim underwater in 3D and come back up;
  - wade out where the floor rises, or climb out at an edge.
- The **follow camera** follows underwater and never sits half in, half out of the water.
- **Sound** is muffled while the camera is underwater.
- A **breath meter** on the HUD: running out of breath underwater bails and respawns (§6A).
- The skater's board stays where it was left until the player **recalls** it into his hand (R / gamepad Y), in or
  out of water (§6B).
- The skater keeps **bail** as a choice. Its new default is **swim** once the clips are in (Q4).
- No hardcoded tuning: every speed and threshold lives in a serializable component that can be edited in the
  inspector.

## 2. What exists (read from the code)

| Piece | Where | What it gives swimming |
|---|---|---|
| `WaterQueries.sample(x, z, t, out)` | `engine/environment` | The surface height, normal, flow, density, drags and floor height, for bounded water and the ocean. |
| `WaterQueries.submersion(center, radius, height, t, out)` | same | For the character's capsule: depth of the feet, centre and head, and the submerged fraction. |
| `WaterEntered` / `WaterExited` | `engine/events/PhysicsEvents` | One event per body, with the water entity. |
| `BuoyancyMode.CONTROLLER` | `physics3d/water` | The default for a body with a `PlayerController`: water sends events but applies no force, so a swim controller applies its own. |
| `PlayerController.waterResponse` (`NONE`, `BAIL`) | `engine/gameplay/WaterResponse.kt` | Its comment already says "Swimming comes later as another value". |
| `TraversalSystem` / `TraversalStep` / `TraversalComponent` | `engine/gameplay/traversal` | The pattern to copy: a game-agnostic step that runs before `LocomotionSystem`, takes over while active, and asks the animator for its state's clip (`animationOf`). It also has the ledge and mantle planners and a 1 m climb-up clip (`ParkourClimbUp1m`). |
| `CharacterMotionSystem` + `MotionIntent` | `engine/ecs` | Sets horizontal velocity, heading and impulse, and follows the ground. **It has no vertical velocity:** swimming needs one (§4.4). |
| `FollowCameraRig` | `engine/gameplay/camera` | Pivot, orbit, spring arm and shake. Not aware of water. |
| Underwater view (REN-39) | `render/water/UnderwaterView`, fog mode 4 | Works **per camera**: any camera below the surface gets the underwater fog and the surface seen from below. Nothing to add in REN. |
| Water audio (AUD) | `AudioSystem` | A splash on `WaterEntered` and the water ambience; `AudioBus.lowPassGainHF` per bus. **No underwater state** for the listener. |
| `SurfaceParticles` `water_splash` (REN-64) | `render/particles` | A splash burst preset. |
| Body gravity | `IPhysics3D.setGravity` | **World-wide only:** there is no per-body gravity factor (§4.4, PHY slice). |

## 3. Swim states (GPL)

`SwimState`, in `engine/gameplay/swim` (game-agnostic, next to traversal):

| State | When | Motion | Clip (name the animator matches) |
|---|---|---|---|
| `NONE` | Not swimming | Locomotion or traversal moves the character | — |
| `TREAD` | At the surface, no input | Holds the head at `surfaceHeadHeight` above the waves (it bobs with them) and drifts with the flow | `swim_tread` |
| `SURFACE_SWIM` | At the surface, moving (sprint: faster stroke, the same clip played faster) | Horizontal, camera-relative, like walking | `swim_surface` |
| `DIVE_IN` | A running jump from the edge lands in deep water | Follows the dive arc into the water, then `UNDER_IDLE` or `TREAD` | `swim_dive_in` (Run To Dive) |
| `DIVE` | Dive pressed at the surface | A short pitched-down move to `diveDepth` (0.6 s, tunable) | no clip: a blend from `swim_tread` to `swim_under` at −60° `swimPitch` |
| `UNDER_IDLE` | Underwater, no input | Hovers, drifts with the flow, sinks or rises slowly (`neutralDrift`) | `swim_under_idle` (Treading Water) |
| `UNDER_SWIM` | Underwater, moving | 3D movement (§4.2); the body pitches toward the swim direction | `swim_under` (Swimming, pitched) |
| `SURFACING` | The head reaches the surface from below | Eases onto the surface height, then `TREAD` | (blend to `swim_tread`) |
| `CLIMB_OUT` | Jump pressed at an edge whose top is reachable | Handed to traversal's mantle: its `CLIMB_UP` path and the 1 m clip | `climb_up` (exists) |

How swimming starts and ends:
- **Into swimming:** `WaterEntered` with `waterResponse = SWIM`, or the submerged fraction above `enterFraction`
  (default 0.6, chest deep), turns `TREAD` on (`UNDER_IDLE` if the head is already under). `BAIL` and `NONE` work as
  today.
- **Out of swimming:**
  - **Wading out:** the floor is under the feet and the fraction is below `exitFraction` (default 0.45), so it goes back
    to `NONE` and locomotion walks. The gap between `enterFraction` and `exitFraction` stops the state flickering at the
    waterline.
  - **Climbing out:** `CLIMB_OUT` at an edge, as above.
  - **Leaving the water:** `WaterExited` (out of the volume).
- **Shallow water** (below `enterFraction`) stays walking. A slower walk in deep water is a later polish and is not
  in this design.

`SwimComponent` (serializable, edited in the inspector, with EN/FR strings) holds:
- **depths:** `enterFraction`, `exitFraction`, `surfaceHeadHeight`, `diveDepth`;
- **speeds:** `surfaceSpeed`, `surfaceSprintSpeed`, `underSpeed`, `underSprintSpeed`, `verticalSpeed`;
- **motion:** `acceleration`, `waterDrag`, `turnRate`, `neutralDrift`, `followFlow` (on/off);
- **clips:** `animations` (state → clip name, as `TraversalComponent.animations`).

The runtime state is `@Transient`.

`SwimStep` is pure (no ECS, no GL): `SwimInput` and a `WaterSample`/`Submersion` go in, and a `SwimMotion` (a 3D
velocity, a heading, a pitch, the state) comes out. It is a `StateMachine` like `LocomotionStep`. It is unit-tested for
every transition and for the motion maths, without a window or GL context.

## 4. Controls and motion

### 4.1 Actions

No new action. The existing ones mean:
- **move:** the stick or WASD, camera-relative.
- **jump:** at the surface, climb out at an edge, or a small surface hop. Underwater, rise.
- **crouch:** at the surface, dive. Underwater, sink.
- **sprint:** faster strokes.

So gamepad and keyboard bindings and `ControlHints` need no new rows. GPL adds the swim hints to the skater's HUD.

### 4.2 Underwater direction (Q1)

**Recommended:** the forward stick swims **where the camera looks, pitch included**, as most third-person games do.
Jump and crouch add straight up and down on top of that. At the surface the pitch is ignored (it only dives when you
press crouch, or when you look down more than `diveLookPitch`, default 35°, and swim forward).

### 4.3 Turning and body pitch

- The heading turns toward the swim direction at `turnRate`, as walking does.
- The body's **pitch** is not the physics body's: the capsule stays upright, so it never wedges in narrow gaps. Instead
  the pitch is an **animation parameter** `swimPitch` (−90..90°) that ANI applies to the hips (§6).

### 4.4 Moving the body (PHY slice)

The body stays **dynamic**, so it still collides with walls, the pool floor and the seabed, and `CharacterMotionSystem`
sets its velocity:
- `MotionIntent` gets `verticalVelocity` (NaN means leave it). While it is set, the ground following is skipped.
- Gravity must not pull the swimmer down between frames. **Recommended:** PHY adds a per-body
  `gravityScale` (Bullet `btRigidBody.setGravity` per body, Jolt `GravityFactor`, `CharacterBody3D` too). The swim
  system sets it to 0 while swimming and puts the old value back on exit.
- **Fallback without PHY:** set the full velocity every frame. It sags a little at low frame rates, because several
  fixed steps of gravity run between two updates.
- **Not kinematic** (unlike traversal moves): a kinematic swimmer would pass through the floor and walls unless every
  move were swept.

### 4.5 Water flow and the ocean

`followFlow` adds `WaterSample.flow` (currents, ocean drift) to the velocity. Waves move the surface height used by
`TREAD`, so a treading swimmer bobs with the ocean swell.

## 5. Underwater follow camera (GPL)

Changes to `FollowCameraRig` and `FollowCameraComponent`. They are tunable and help any game with water.

1. **Surface band.** A camera within `waterBand` (default 0.2 m) of the surface at its XZ is pushed out of the band,
   to the side the target's head is on. It never shows the split "half underwater" frame that the per-camera
   underwater view (REN-39) can't render cleanly. It eases with `followSharpness`.
2. **Pitch range underwater.** While the target swims underwater, the orbit's pitch limits widen to
   `underwaterMinPitch`/`underwaterMaxPitch` (−70..70°), so you can look down to dive and up to surface (§4.2).
3. **Pivot.** The pivot height follows the swim preset (`swimPivotHeight`, default 0.6 m: the head of a horizontal
   swimmer is lower than a walker's). This uses the existing per-target preset path (`target.preset`).
4. **Auto-align** behind the swim direction works as for walking: it uses the 3D heading, and the pitch auto-align is
   capped.
5. **Collision** is unchanged (sphere probe). Water is not a collider, so the arm passes through the surface freely,
   which the band (1) keeps clean.

The renderer side needs nothing: `UnderwaterView` already tests any camera with `WaterQueries`.

## 6. Animation (ANI)

ANI provides:
1. **Clips** for `swim_tread`, `swim_surface`, `swim_under`, `swim_under_idle` and `swim_dive_in` (§6.1), as
   `.skanim` clips built like the parkour ones (`MixamoParkourClips`, `tools/scripts/mixamo_parkour.sh`): a
   `MixamoSwimClips` spec list and `tools/scripts/mixamo_swim.sh`. Loops are **in place** (the gameplay moves the
   body). The dive-in keeps its root motion: GPL follows it as traversal follows its clips.
2. **Controller states** in `skater.controller.json` and in the generic humanoid controller: one state per swim
   state, blending `swim_tread`↔`swim_surface` and `swim_under_idle`↔`swim_under` by `swimSpeed` (0..1).
3. **`swimPitch`:** a parameter applied as a hips rotation (procedural, after the clip), so the swimmer lies along the
   swim direction underwater and is upright when treading.
4. **IK off while swimming:** foot IK and the deck lock must not plant feet. The `FootIkComponent` gets weight 0 in
   swim states. GPL sets it, ANI checks it.

### 6.1 Clips (Q5: supplied by the human, 2026-12-08)

The human downloaded three Mixamo clips into `~/mixamo/swim/`. Rules for them:
- The FBX files are **never committed** (Mixamo terms); only the derived `.skanim` clips ship.
- `THIRD_PARTY_NOTICES.md` gets a line, as for the parkour clips.
- `tools/scripts/mixamo_swim.sh` copies them into `build/mixamo/swim` (git-ignored) and runs the build test, as
  `mixamo_parkour.sh` does.
- There is no breaststroke, so the two underwater states reuse the surface clips.

| Clip name | Source FBX | Loop | Root motion | Plays in |
|---|---|---|---|---|
| `swim_tread` | `Treading Water.fbx` | yes | in place (hips height kept) | `TREAD` |
| `swim_surface` | `Swimming.fbx` | yes | in place | `SURFACE_SWIM` (sprint plays it faster) |
| `swim_under` | `Swimming.fbx` (the same clip, its own name) | yes | in place | `UNDER_SWIM`, pitched by `swimPitch` |
| `swim_under_idle` | `Treading Water.fbx` (the same clip, its own name) | yes | in place, played slower | `UNDER_IDLE` |
| `swim_dive_in` | `Run To Dive.fbx` | no | baked (the run-up and dive arc) | `DIVE_IN`: a running jump from an edge into deep water |
| `climb_up` | none: reuses `parkour_climb_up` / `ParkourClimbUp1m` | — | — | `CLIMB_OUT` |

The surface `DIVE` has no clip: it blends to `swim_under` at −60° `swimPitch`. Before building, ANI checks that the
Mixamo files were downloaded on the rig James uses, as the parkour clips were (otherwise it retargets).

## 6A. Breath (Q2: B, human)

**Rules** (GPL, engine, game-agnostic):
- `SwimComponent` keeps `breath` (seconds left, `@Transient`) and the tuning `breathSeconds` (default 20),
  `breathRefillRate` (seconds of breath per second at the surface, default 5) and `breathWarning` (fraction, default 0.3).
- Breath drains while the **head** is under water (from `Submersion.headDepth`, not the state, so a wave over the head
  counts) and refills when it is out. `breathSeconds` = 0 means unlimited (another game may want that).
- At 0, the swimmer bails and respawns through the existing water path: `WaterRespawns.enter` with a new
  `force = true`, as if `waterResponse` were `BAIL`. Breath refills on respawn.
- `SwimSystem` publishes `BreathChanged(body, fraction)` when the fraction moves by 1 % or more, and when it crosses
  the warning or reaches 0.

**HUD meter** (drawn by **GPL**, in `game/ui`):
- `GameUi` gets a `Breath` element: GUI's existing `UIProgressBarComponent` with a label key.
- `SkateHudSystem` fills it from `BreathChanged` for the controlled character (GPL-65's `isControlledCharacter`).
- It shows while breath is below full, turns the warning colour below `breathWarning`, and hides once full again.
- This needs no new GUI widget. Another game shows its own meter from the same event.

**Sound** (AUD, optional, slice u2): a gasp when surfacing after the warning, and a heartbeat below the warning.

## 6B. Board recall (Q3: new option, human)

> Changed by GPL-152 (human, 2026-12-31): no particle puff; the board moves to the hand in 0.25 s. It hangs at the side by the middle
> of the deck, in the left hand of a regular rider and the right hand of a goofy one. Getting on throws it down.

The board stays where it was left (floating in water, or lying anywhere) until the player presses **recall**. It then
reappears **in the skater's hand**, in or out of water. GPL, with the engine part game-agnostic (any mount):
- **Action:** `mount.recall` in the gameplay context. Defaults: **R** on the keyboard and **Y** on the gamepad. Both
  are unbound in every scheme today (B, C, E, F, T, G, H, V, I, J, K, L, U, O, Space, Shift and Ctrl are taken; the
  skate schemes use A, X and LB). Players can rebind it, and `ControlHints` shows it.
- **Carried state:** `MountRiderComponent.carried` (`@Transient`).
  - The mount object goes **kinematic** and follows a hand socket (`carrySocket`, default the right hand, through
    `BoneAttachmentSystem`'s bone lookup) with a `carryOffset`/`carryRotation`, all editable.
  - Physics, buoyancy and collisions are off while it is carried.
- **Recall:** pressing it while not mounted and not carrying moves the mount, wherever it is, into the hand at once
  (no flight path). It plays a short `recall` particle puff at both ends (REN-64's `dust` preset) and publishes
  `MountRecalled`.
- **Getting on from the hand:** the mount toggle (E / the current binding) while carrying, on the ground, drops the
  board under the feet and mounts, as today's mount does from nearby.
- **While carrying:**
  - **Swimming:** the board stays in the hand and swims along.
  - **Walking:** only one arm swings (ANI a3).
  - **Into deep water while riding:** the skater falls off. The board, no longer ridden, floats with normal buoyancy
    (`BuoyancyMode.AUTO` on its body) and stays where it fell until recalled (§9 Q3).
- **Release:**
  - Riding again from the hand ends the carried state.
  - A bail while carrying drops the board where the skater is.
  - On respawn, a ridden board respawns with the skater as today. A board left elsewhere (floating after a fall into
    water, say) stays there until recalled.

## 7. Audio (AUD)

AUD provides:
1. **Underwater listener.** When the listener (the active camera, as now) is below the water surface
   (`WaterQueries.sample` at its position: the same test as the underwater view), every bus except **UI** fades to
   a low-pass (`underwaterLowPassGainHF`, default 0.12) over `underwaterFade` (0.2 s), with a small extra reverb send.
   It fades back when the listener surfaces. The settings live in the audio config, editable.
2. **Underwater ambience:** an optional muffled loop while the listener is underwater (a CC0 sound, sourced by AUD).
3. **Swim sounds:** stroke splashes from `footstep`-style animation events on the swim clips (ANI places the
   markers, AUD plays them from the water sound set), and a breath on `SURFACING`. GPL publishes `SwimSurfaced` and
   `SwimDived` events (a body and a position) for these.

The splash on entry already exists (`WaterEntered`).

## 8. Slices (final; IDs to be assigned by the lead)

| # | Domain | Title | Do | Done when | Deps |
|---|---|---|---|---|---|
| p1 | PHY | Per-body gravity scale | Add `gravityScale` (1 = normal, 0 = none) to `RigidBody3D` and `CharacterBody3D`, applied live on Bullet (per-body gravity), Jolt (`GravityFactor`) and Simple; saved, with an EN/FR inspector row (GPL-29 §4.4). | Tests on each backend: a body at 0 holds its height while a body at 1 falls as before, and changing it at runtime takes effect; physics tests green. | — |
| a1 | ANI | Mixamo swim clips | `MixamoSwimClips` spec and `tools/scripts/mixamo_swim.sh` build `swim_tread`, `swim_surface`, `swim_under`, `swim_under_idle` and `swim_dive_in` from the human's `~/mixamo/swim/` (`Swimming.fbx`, `Treading Water.fbx`, `Run To Dive.fbx`) into `engine:Animations/Swim/Mixamo/` (§6.1). Loops in place; the dive-in keeps its root motion. Never commit the FBX; add a `THIRD_PARTY_NOTICES.md` line. | The build test writes the 5 `.skanim` clips; a test loads each and checks its name, loop flag, duration and in-place hips (the dive-in has root movement); animation tests green. | the human's files (supplied) |
| u1 | AUD | Underwater listener filter | While the listener is below a water surface (`WaterQueries.sample`, the same test as the underwater view), fade every bus except UI to a configurable low-pass and a small reverb send, and fade back on surfacing (§7.1). The settings are in the audio config. | Tests on the mixer: the listener under water reaches the configured gain on every bus but UI within the fade time, and surfacing restores them; works for bounded water and the ocean; audio tests green. | — |
| g1 | GPL | Swim core | `SwimState`, `SwimComponent` (tuning, inspector EN/FR), pure `SwimStep`, `SwimSystem` before `LocomotionSystem`; `WaterResponse.SWIM`; `MotionIntent.verticalVelocity`; gravity scale 0 while swimming (restored after); `swimSpeed`/`swimPitch` parameters and animation requests by state; foot IK weight 0. Controls: the stick follows the camera, pitch included; jump rises; crouch dives or sinks; sprint is faster (§3, §4). | Unit tests without GL: chest-deep entry treads; surface swim is camera-relative; crouch dives; underwater the stick swims where the camera looks (pitch included); jump and crouch rise and sink; the flow carries the swimmer; gravity is 0 while swimming and restored on exit; the `SWIM`/`BAIL`/`NONE` policies; gameplay tests green. | p1 |
| g2 | GPL | Breath and HUD meter | Breath on `SwimComponent` (`breathSeconds`, `breathRefillRate`, `breathWarning`; 0 = unlimited): drains while the head is under, refills out; at 0 bail and respawn through `WaterRespawns` (forced); `BreathChanged` events. **GPL draws the meter**: a `Breath` bar in `GameUi` (GUI's existing `UIProgressBarComponent`, no new widget) that `SkateHudSystem` fills for the controlled character; shown below full, warning colour below the threshold (§6A). | Tests: breath drains with the head under and not at the surface; refills; reaching 0 bails and respawns once; events at 1 % steps and at the warning; the HUD bar shows, warns and hides for the controlled character only; strings EN/FR; gameplay tests green. | g1 |
| g3 | GPL | Into and out of the water | Wade out on a rising floor (enter and exit depths apart); climb out at an edge through traversal's mantle (`CLIMB_OUT` → `CLIMB_UP`, 1 m clip); `DIVE_IN` when a running jump from an edge lands in deep water, following `swim_dive_in`'s root motion; `SwimSurfaced`/`SwimDived` events; REN-64 `water_splash` bursts on entering and leaving the water at speed (§3). | Tests: walking up a slope out of deep water returns to locomotion without flicker; jump at a reachable edge climbs out and at an unreachable one only hops; a running jump into deep water dives in and ends treading or underwater; events and splashes fire once; gameplay tests green. | g1, a1 |
| g4 | GPL | Underwater follow camera | `FollowCameraRig`/`FollowCameraComponent`: keep the camera out of a band around the surface (on the side of the target's head), widen the pitch limits while the target swims underwater, a swim pivot height preset (§5); all tunable, EN/FR. | Tests with a fake water query: the camera never ends within the band (above or below as the head is), the pitch range widens underwater and narrows back, the pivot eases to the swim height; camera tests green. | g1 |
| g5 | GPL | Board recall | Engine `mount.recall` action (R, gamepad Y; rebindable, in `ControlHints`); `MountRiderComponent.carried`: the mount goes kinematic on a hand socket (`carrySocket`, offset and rotation editable); recall brings it to the hand at once, in or out of water, with a puff at both ends and `MountRecalled`; the mount toggle from the hand drops it under the feet and mounts; riding into deep water drops the skater off and leaves the board floating (buoyancy AUTO) where it fell; a bail drops a carried board; a respawn leaves a distant board where it is (§6B). | Tests: a board left in water floats and stays until recall; recall puts it in the hand on land and while swimming; mount from the hand works on the ground; a bail drops it; respawn leaves a distant board; R and Y are free and bound by default; gameplay tests green. | g1 |
| a2 | ANI | Swim states in the controllers | Swim states and blends (`swim_tread`↔`swim_surface`, `swim_under_idle`↔`swim_under` by `swimSpeed`; `swim_dive_in`; the surface dive blend at −60°) in `skater.controller.json` and the humanoid controller; `swimPitch` as a hips rotation after the clip; stroke markers on the swim clips for AUD (§6). | Tests: each swim state name plays its clip; `swimPitch` tilts the hips by the parameter; markers fire once per stroke; foot IK stays off in swim states; animation tests green. | a1, g1 |
| a3 | ANI | Board carry pose | The arm holding a carried board: an upper-body pose or hand IK goal on the board's grip so the right arm holds it while walking and swimming, the other arm unchanged (§6B). | Tests: with a carried mount the right hand reaches the grip within tolerance while walking and swimming, and the left arm keeps the clip's pose; animation tests green. | g5 |
| g6 | GPL | Skater integration | The Skater prefab's `waterResponse` defaults to `SWIM` (Bail stays a choice); swim, breath and recall hints on the skater HUD; the skater's `SwimComponent` tuning; `docs/testing/GPL-29.md`. | A headless test on the real MainScene or Feature Showcase scene with real physics: the skater rides into deep water, falls off, treads, dives, surfaces, the breath meter drains and refills, recall puts the board in his hand, and he climbs out; gameplay tests green. | g1–g5, a2 |
| u2 | AUD | Swim sounds | Underwater ambience loop; stroke sounds on a2's markers from the water sound set; a breath or gasp on `SwimSurfaced` after the breath warning; a heartbeat below the warning (§6A, §7). CC0 sounds, credited. | Tests: the ambience plays only while the listener is underwater; one stroke sound per marker; the gasp only after the warning; audio tests green. | u1, a2, g2, g3 |
| t1 | TLG | Swimming in the Feature Showcase | A deep basin (≥ 3 m; the Nature pool is 1.5 m) with an edge to climb out and a slope to wade out, and a legend for swimming, diving, breath and recall (R / Y). | A showcase test finds the basin, its depth, the climb-out edge and the legend; tooling tests green. | g3 |

Order: p1, a1 and u1 can start at once. Then g1, then g2, g3, g4 and g5 (in that order or side by side), then a2,
a3, g6, u2 and t1.

## 9. Decisions (2026-12-08)

| # | Question | Decision | By |
|---|---|---|---|
| 1 | Underwater controls | **A:** the stick swims where the camera looks, pitch included; jump rises, crouch sinks. | human |
| 2 | Breath | **B:** a breath meter on the HUD; running out bails and respawns, as water does today (§6A). | human |
| 3 | The skater's board in deep water | **New option:** the board floats and stays where it fell until the player presses **recall** (Y on the gamepad, R on the keyboard); it then reappears in the skater's hand, in or out of water (§6B). | human |
| 4 | The skater's default water response | **A:** Swim once the swim clips are in (slice g6); Bail stays a choice in the Player Controller. | lead |
| 5 | Clip source | Mixamo, supplied by the human in `~/mixamo/swim/`: `Swimming.fbx`, `Treading Water.fbx`, `Run To Dive.fbx`. FBX never committed. No breaststroke: `swim_under` is Swimming pitched, `swim_under_idle` is Treading Water (§6.1). | human |
| 6 | Gravity while swimming | **A:** PHY adds a per-body `gravityScale` (slice p1). | lead |

## 10. Out of scope

- Slowed walking in deep water.
- Riding the board on water.
- Boats.
- Ragdolls in water.
- Caustics and god rays (REN-29 §6.6: not wanted).
- Fish and other underwater life.
- Network replication of swim states: it will follow the skater's prediction model when NET asks.
