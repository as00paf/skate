# GPL-29: Swimming, on the surface and underwater

Status: **DRAFT, awaiting approval.** Questions for the human are in §9.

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
| `DIVE` | Dive pressed at the surface | A short pitched-down move to `diveDepth` (0.6 s, tunable) | `swim_dive` |
| `UNDER_IDLE` | Underwater, no input | Hovers, drifts with the flow, sinks or rises slowly (`neutralDrift`) | `swim_under_idle` |
| `UNDER_SWIM` | Underwater, moving | 3D movement (§4.2); the body pitches toward the swim direction | `swim_under` |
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
1. **Clips** for `swim_tread`, `swim_surface`, `swim_dive`, `swim_under_idle` and `swim_under`, as `.skanim` clips
   built like the parkour ones (`MixamoParkourClips`, `tools/scripts/mixamo_parkour.sh`): a `MixamoSwimClips` spec
   list and `tools/scripts/mixamo_swim.sh`. Loops are **in place** (the gameplay moves the body). The dive keeps its
   root motion for the pitch-down, used as a pose only.
2. **Controller states** in `skater.controller.json` and in the generic humanoid controller: one state per swim
   state, blending `swim_tread`↔`swim_surface` and `swim_under_idle`↔`swim_under` by `swimSpeed` (0..1).
3. **`swimPitch`:** a parameter applied as a hips rotation (procedural, after the clip), so the swimmer lies along the
   swim direction underwater and is upright when treading.
4. **IK off while swimming:** foot IK and the deck lock must not plant feet. The `FootIkComponent` gets weight 0 in
   swim states. GPL sets it, ANI checks it.

### 6.1 Clips for the human to download (Q5)

Following ANI-33 §9.1:
- First ANI checks the **free Quaternius Universal Animation Library** editions (CC0, can be committed) for swim loops.
- For any clip still missing, the human downloads from **Mixamo**. The FBX is never committed; only the derived
  `.skanim` ships.
- Download settings: **FBX Binary, Without Skin, 30 fps**. **In Place** ticked for the loops; for Diving, as
  noted in the table.

| State | Mixamo clip to search | In Place | Notes |
|---|---|---|---|
| `swim_tread` | **Treading Water** | yes | The surface idle. |
| `swim_surface` | **Swimming** (front crawl) | yes | The surface loop; sprint plays it faster. |
| `swim_under` | **Breaststroke** (search "breaststroke" or "swimming") | yes | Pitched horizontal by `swimPitch`. The front crawl works if there is no breaststroke. |
| `swim_under_idle` | **Treading Water** again, or a "floating" idle | yes | The same clip is fine: pitch 0 and a slower rate. |
| `swim_dive` | **Diving** (search "dive") | no (root motion for the pitch) | Optional: without it, a 0.4 s blend from tread to `swim_under` at −60° pitch. |
| `climb_up` | none: reuses `parkour_climb_up` / `ParkourClimbUp1m` | — | Already shipped. |

Mixamo's names change over time, so the names above are **search terms, to check on the site**. If one is missing,
ANI picks the closest clip and says which in its slice. The minimum set is **Treading Water and Swimming (2 clips)**.
The other states fall back to them (pitched, slowed).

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

## 8. Slices (one domain each; IDs to be assigned by the lead)

| # | Domain | Slice | Needs |
|---|---|---|---|
| p1 | PHY | Per-body `gravityScale` on `RigidBody3D` and `CharacterBody3D` (Bullet, Jolt, Simple), serialized, editable; 0 means no gravity on that body. | — |
| g1 | GPL | Swim core: `SwimState`, `SwimComponent`, pure `SwimStep`, `SwimSystem` (before `LocomotionSystem`, like traversal); `WaterResponse.SWIM`; `MotionIntent.verticalVelocity`; gravity off while swimming; the `swimSpeed`/`swimPitch` parameters; animation requests by state; foot IK weight 0. Unit tests for transitions and motion. Inspector strings EN/FR. | p1 (fallback: velocity override) |
| g2 | GPL | Leaving the water: wade out on the floor (hysteresis), climb out at an edge through traversal's mantle (`CLIMB_OUT` → `CLIMB_UP`); `SwimSurfaced`/`SwimDived` events; the water splash particles on entering and leaving water at speed. | g1 |
| g3 | GPL | Underwater follow camera (§5): surface band, underwater pitch range, swim pivot preset; tests with a fake water query. | g1 |
| g4 | GPL | Skater: riding into deep water drops the skater off the board into `TREAD` (no bail); the board (Q3); the Skater prefab's `waterResponse` (Q4); swim hints on the HUD; `docs/testing`. | g1–g3, a1 |
| a1 | ANI | Swim clips (§6.1): Quaternius check, Mixamo spec list and build script, `.skanim` files. | human download |
| a2 | ANI | Swim states and blends in the skater's and the humanoid controller; `swimPitch` on the hips; footstep-style stroke markers. | a1, g1 |
| u1 | AUD | Underwater listener low-pass and reverb (§7.1), configurable; tests on the mixer values. | — |
| u2 | AUD | Underwater ambience, stroke sounds and the surfacing breath (§7.2–7.3). | u1, a2, g2 |
| t1 | TLG | Feature Showcase: a **deep** basin (≥ 3 m; the Nature pool is 1.5 m, deep enough only for wading and treading) with an edge to climb out, a swimmer, and a legend. | g2 |

Order: p1, u1 and a1 can start at once. g1 → g2 → g3 → g4. a2 after a1 and g1; u2 and t1 last.
Each GPL slice ends with its own `docs/testing/GPL-29*.md` steps.

## 9. Questions for the human

1. **Underwater controls.**
   - **A (recommended):** the stick swims where the camera looks, pitch included; jump rises, crouch sinks.
   - **B:** the stick stays horizontal; only jump and crouch change depth.
2. **Breath.**
   - **A (recommended):** no breath limit in the first version.
   - **B:** a breath meter on the HUD; running out bails and respawns, as water does today.
3. **The skater's board when he rides into deep water.**
   - **A (recommended):** the board floats where it fell (normal buoyancy). When the skater leaves the water, it is put
     back beside him, as the respawn does.
   - **B:** it stays floating, and he must swim to it and get back on (no riding in water).
   - **C:** it vanishes and respawns at the last safe spot.
4. **The skater's default water response.**
   - **A (recommended):** **Swim** once the swim clips are in (slice g4). **Bail** stays a choice in the Player
     Controller.
   - **B:** keep **Bail** as the default.
5. **Clip source.**
   - **A (recommended):** ANI first checks the free Quaternius editions (CC0, committed). For what is missing, you
     download the Mixamo clips in §6.1 (2 minimum: Treading Water and Swimming; 4 for the full set).
   - **B:** Mixamo only. ANI builds the spec list for the clips in §6.1 directly.
6. **Gravity while swimming.**
   - **A (recommended):** PHY adds a per-body gravity factor (p1), so the swimmer floats without sagging.
   - **B:** no PHY work; the swim system overrides the velocity every frame, and may sag slightly at low frame rates.

## 10. Out of scope

- Slowed walking in deep water.
- Riding the board on water.
- Boats.
- Ragdolls in water.
- Caustics and god rays (REN-29 §6.6: not wanted).
- Fish and other underwater life.
- Network replication of swim states: it will follow the skater's prediction model when NET asks.
