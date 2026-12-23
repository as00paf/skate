# PHY-83: Cloth for character clothing (speed and wind)

From GPL-106 ("clothing floating in wind", Skate template). Design note only; no code until approved.

## 1. Summary

Recommended: a small **XPBD cloth solver of our own** in `engine/physics3d/cloth/` (pure Kotlin, same result on
every physics backend and on Android) that simulates a **coarse proxy** (about 16 to 32 particles per garment) and
drives the garment through **cloth bones** in a garment-own skinning palette. The renderer does not change: the jacket
stays GPU-skinned, only some of its vertices now follow cloth bones instead of body bones.

- **Speed** needs no special input: the proxy lives in world space, so it lags behind when the skater accelerates, and
  the drag term uses the air velocity relative to each particle (`wind − particle velocity`). At 8 m/s with no wind the
  hem blows back as in an 8 m/s head wind.
- **Wind** is the scene's `EnvironmentComponent.wind()` (`WindField`), sampled per particle at
  `env.runtime.renderTime()`: the same gusts that bend the foliage (`wind.glsl`) flap the jacket at the same moment.
- **Skeleton binding (ANI)**: the top row of the proxy is pinned to bones (bone-space offsets taken at bind), every
  free particle has a *max distance* from its animated position, and body capsules (from the ragdoll profile) keep the
  cloth out of the legs and hips.
- **Cost**: tens of microseconds per garment on desktop, roughly 0.1 ms on a phone (§4), against 1 to 10 ms for
  per-vertex soft bodies.

## 2. What exists today

| Piece | Where | What cloth uses |
|---|---|---|
| Physics backends | `Physics3DFactory` → `BulletPhysics3D` (libbulletjme 22.0.3, a rigid-only `PhysicsSpace`), `JoltPhysics3D` (jolt-jni 8.0.0), `SimplePhysics3D` | Nothing in the recommended design: the solver is backend-free |
| Fixed step | `PhysicsSystem.fixedUpdate` / `onFrame(dt, alpha)` | The same fixed rate and the interpolation pattern |
| Wind | `engine/environment/WindField.kt` (pure, pinned by `WindFieldTest`, mirrored by `wind.glsl`), `EnvironmentComponent.wind*`, `WindCycle` presets (calm 0.5, breeze 3, strong 8, storm 16 m/s) | `sample(x, z, t, out)` per particle |
| Clothing | `AppearanceSystem.skinnedChild`: `Equip:<slot>` runtime child, joints remapped to the body by name (`JointRemap`); `EquipDef` in `*.item.json` (`skate.jacket` → `engine:Models/skate_jacket.glb`) | Where a cloth rig is attached |
| Skinning | `SkinSource.owner`: the child's own `SkeletonComponent` first, else the nearest ancestor's (the jacket uses the skater's palette today); `SkinningUbo`, `MAX_BONES = 100`, GL ES 3.0 devices may skin only 56 joints (`warnIfOverLimit`) | A garment-own palette, under 56 entries |
| Pose order | `AnimationSystem` (UPDATE), `TransformSystem`, `FootIkSystem` (LATE_UPDATE, after `TransformSystem`) | Cloth reads the final pose after foot IK |
| Body shapes | `RagdollProfile` (capsules per bone, `MIXAMO` preset, `RagdollBuilder.autoProfile`) | Collision capsules |
| Editor | `RagdollInspector`, `ItemFileInspector` | The models for the cloth inspector |

Nothing simulates cloth, spring bones or secondary motion today.

## 3. Options

### A. Bullet soft bodies (libbulletjme `PhysicsSoftSpace`, `PhysicsSoftBody`)

- Needs the whole world to become a `PhysicsSoftSpace` (soft-rigid dispatcher): every Bullet scene pays for it,
  and `LayeredPhysicsSpace` must be rebuilt on it.
- Per-vertex: a jacket mesh has thousands of nodes. The renderer would need dynamic vertex buffers and per-frame
  normals on GL, GL ES and Vulkan (REN, AND, VK work).
- Pins are anchors to rigid bodies: about 15 kinematic bodies per character, moved from the bones every step.
- Has an aero model and `setWindVelocity`, but nothing on Jolt or SIMPLE.
- Cost: native, about 1 to 3 ms per 2k-node garment on desktop and several times that on a phone (estimate, to be
  measured if chosen), plus the vertex upload.

### B. Jolt soft bodies (jolt-jni `SoftBodyCreationSettings`, `SoftBodySharedSettings`)

- Built for this: skinned constraints (vertices that follow the skin with a max distance and a back stop), edge
  and bend constraints, pressure. The best quality of the three for dense cloth.
- Jolt is not the default backend; Bullet and SIMPLE scenes would have no cloth unless a Jolt world runs on the side
  for cloth only (a second native world per scene).
- Still per-vertex output: the same renderer work as A.
- jolt-jni wraps the soft-body classes; each class we need (skinned constraints, `SkinVertices`) must be checked in
  8.0.0 before this option is chosen.
- Cost: lower than Bullet per vertex (multi-threaded job system), but the same order once the vertex upload is counted.

### C. Our own XPBD solver on a proxy, output through cloth bones (recommended)

- Pure Kotlin in `engine/physics3d/cloth/`, no native code, works with every backend, deterministic, unit-testable
  without a GPU (fits the domain's headless tests).
- A proxy of R rows × C columns of particles (jacket: 3 × 8 = 24) built from the garment mesh (§6). Each particle
  becomes a cloth bone; the garment's vertices below the pin line are reweighted from their body bones to the nearest
  cloth bones, blended by a cloth weight.
- No renderer change: GPU skinning as today, through a garment-own `SkeletonComponent` (§6.3).
- Limits: no self-collision, folds only as fine as the proxy, so it suits jackets, shirts, hoodie strings, capes,
  skirts, scarves and flags, not a detailed tablecloth.

### D. Our own solver, per-vertex output (later, if needed)

Same solver as C, simulating the mesh's vertices and writing a dynamic vertex buffer. Needs the REN/AND/VK dynamic
vertex buffer work of A and B. Kept as an upgrade path for dense flags and capes; the solver API takes particles and
constraints, so the solver does not change.

## 4. Cost on desktop and Android

Per garment, per 60 Hz fixed step, option C (24 particles, about 70 distance and bend constraints, 4 iterations,
2 sub-steps, 8 body capsules):

| Work | Operations per fixed step |
|---|---|
| Integrate + aero (wind sample, drag, lift) | 2 × 24 × ~60 flops ≈ 3k |
| Constraints | 2 × 4 × 70 × ~30 flops ≈ 17k |
| Capsule collision with friction (in every iteration, as built in S1) | 2 × 4 × 24 × 8 × ~30 flops ≈ 46k |
| Cloth bone frames + palette (24 + ~18 body copies) | ~3k |

About 70k flops: an estimate of **10 to 30 µs on desktop** and **50 to 150 µs on a phone big core** (Pixel 8 Pro,
the AND reference device) per garment, without allocations. The skater wears one cloth garment; ten NPCs in view with
cloth stay under 1.5 ms on the phone, and LOD (§5.5) stops the far ones.

**Measured (S1, `ClothSolverBenchmarkTest`, run with `SKATE_BENCHMARK=1`)**: one jacket (3 × 8 cylinder, 8 body
capsules, breeze with gusts and turbulence, the wearer moving at 3 m/s), one 60 Hz frame per `advance`, 20 000 warm-up
frames, then 10 batches of 5 000 frames; desktop JVM 17 on the shared build host (Windows, other builds running), two
runs:

| Quality | Iterations × sub-steps | Median µs per frame | Batch range µs |
|---|---|---|---|
| Default | 4 × 2 | 21 to 22 | 16 to 30 |
| LOW (`lowQuality`, halved) | 2 × 1 | 5.5 to 7 | 4.8 to 11 |

The solver allocates nothing per frame. **Phone estimate** (not measured, no device run in S1): ART on a Pixel 8 Pro big
core runs this kind of tight float-array loop roughly 3 to 5 times slower than desktop HotSpot, so about **65 to 110 µs**
per garment at default quality and **20 to 35 µs** at LOW, the Android default. Ten clothed characters in view at LOW
stay under 0.4 ms. The AND reference-device run belongs with S4 (the first slice that puts cloth in a scene).

**Measured (S4, GPL-113)**: the whole `ClothSystem.update` with the bundled jacket in MainScene (4 x 8 cylinder, breeze
3 m/s, riding at 5 m/s), same method on the same host: median about **25 µs** per frame at HIGH (23 to 26) and about
**10 µs** at LOW (9 to 11). Putting the jacket on costs about 4 ms once. No phone run.

For comparison, options A, B and D at 2k vertices are 50 to 100 times the work, plus a 64 kB vertex upload per
garment per frame: fine for one hero cape on desktop, too much for the phone's 33 ms frame, which is already tight
(`docs/design/AND-*` frame-time tables).

## 5. Simulation

### 5.1 Solver (`engine/physics3d/cloth/ClothSolver.kt`)

- Particles: position, previous position, inverse mass (0 = pinned), animated position (the skinned target).
- XPBD constraints, compliance per kind: stretch (structural edges), shear (diagonals), bend (every second particle
  in a row or column), **max distance** to the animated position (per particle, from a per-row curve), capsule
  collision (push out of each body capsule, with friction).
- Forces: gravity (the world's `getGravity()`), aero per particle: with `v_rel = wind(x, t) − v`, the surface normal
  `n` from the proxy, `F = drag · |v_rel| · (v_rel · n) · n + lift · …`, plus a small per-particle flutter from
  `WindField.turbulence` so a steady wind still moves the hem.
- Damping per profile; `maxParticleSpeed` clamp so one bad frame cannot explode.

### 5.2 Fixed step with interpolation (domain rule)

The cloth needs the final pose, which exists only after `FootIkSystem` in LATE_UPDATE, every rendered frame. So
`ClothSystem` runs in LATE_UPDATE (after `FootIkSystem` and `TransformSystem`) and keeps its own accumulator at the
physics fixed rate:

1. Store this frame's pin and animated targets; for each whole fixed step, lerp them from the previous frame's targets
   to this frame's by the step's position in the frame, then step the solver.
2. Render: free particles at `lerp(previous step, last step, alpha)`; pinned particles exactly at this frame's pose,
   so the collar never lags the neck.

Simulation is therefore the same at 30, 60 or 144 frames a second, and stops when the game is paused.

### 5.3 Speed

World-space simulation makes inertia and relative wind appear by themselves. Two profile knobs keep a skater readable:

- `inertiaScale` (0..1, default 0.6): share of the character's root motion the free particles feel. 1 is physical;
  lower values stop the jacket from streaming flat at top speed or whipping through a kickflip.
- `resetDistance` (default 2 m): when the root moves farther than this in one frame (respawn, teleport, scene load),
  the proxy snaps to the animated pose with zero velocity.

### 5.4 Wind

`ClothSystem` reads the scene's `EnvironmentComponent` once per frame (`env.wind()`, no allocation) and samples
`WindField.sample(x, z, t)` per particle with `t = env.runtime.renderTime()`, the time `WindUniforms` gives
`wind.glsl`. No environment: no wind, speed still works. Per-garment `windScale` (default 1) lets a heavy coat ignore
a breeze. Local wind zones are out of scope (a later task, for every wind user at once).

### 5.5 LOD and edit mode

- Simulated only when visible and within `simulateDistance` (default 25 m); beyond it, the cloth blends to the
  animated pose over 0.3 s and stops. Uses the visibility test and viewer position of `AnimationLod`.
- `graphicsQuality = LOW` (Android default) halves the sub-steps and iterations.
- Edit mode: the rest (animated) pose, unless the inspector's *Simulate in editor* preview is on (§7).

## 6. Binding to the skeleton (ANI)

### 6.1 Proxy from the garment mesh (`ClothRig.build`)

At equip time, from the garment's skinned mesh, the wearer's skeleton and the profile:

1. The **free region**: vertices whose cloth weight is above 0. By default, a height cut in bind pose (`freeBelow`: a
   bone and an offset, for the jacket `Hips` + 5 cm) with a soft band (`blendBand`, 8 cm), so the collar, shoulders
   and sleeves stay on body bones and the hem moves. A painted vertex-colour channel (`weightSource = VERTEX_COLOR_R`)
   overrides the cut for art that wants it.
2. **Proxy layout**: the free region is parameterised around the pin bone's axis (cylinder: angle × height; flat
   garments such as a flag: plane), and a grid of R × C particles is placed on it at the mean surface. The top row
   sits on the pin line.
3. **Pins on bones**: each top-row particle is pinned to the body bone that weighs most on the vertices around it,
   with a bone-space offset taken in bind pose. Profile `pinBones` can force a bone per column.
4. **Reweighting**: each free vertex keeps `(1 − w)` of its body weights and gets `w` spread over its 2 to 4 nearest
   particles (inverse distance in bind pose), then the weights are pruned to 4 influences and normalised.

### 6.2 Cloth bone frames

Each particle's bone frame: origin at the particle, axes from its row and column neighbours (tangent, bitangent,
normal), so the mesh around it turns as the cloth folds. Its inverse bind is the frame in bind pose. The frame is built
after the solve, from the interpolated particles.

### 6.3 Garment-own palette

The jacket child gets its own runtime `SkeletonComponent` on a synthetic skeleton: the body bones the garment uses
(after `JointRemap`, about 18 for the jacket) plus its cloth bones. `SkinSource.owner` already prefers the child's own
skeleton, so the renderer and shadows need no change. Every frame `ClothSystem` copies those body bones from the
wearer's `matrixPalette`, writes the cloth bones, and calls `markPaletteDirty()`. About 42 entries for the jacket:
under the GL ES 3.0 limit of 56, which a full Mixamo body (about 65 joints) already exceeds.

The synthetic skeleton has no `Animator`, so `AnimationSystem` leaves it alone; S2 checks that, and that the
bounds used for culling cover the free region at full max distance.

### 6.4 Body collision

Capsules from the wearer's `RagdollComponent` profile, or `RagdollProfile.MIXAMO` / `autoProfile` when it has none,
filtered to the bones the profile lists (`colliderBones`, jacket default: hips, spine, upper legs). They follow the
animated bones every sub-step. Ragdolled characters work too: the cloth reads the final pose whatever wrote it.

## 7. Data and editor authoring

### 7.1 Data

```kotlin
@Serializable
data class ClothProfile(
    var rows: Int = 3, var columns: Int = 8, var shape: ClothShape = ClothShape.CYLINDER,
    var freeBelowBone: String = "Hips", var freeBelowOffset: Float = 0.05f, var blendBand: Float = 0.08f,
    var weightSource: ClothWeightSource = ClothWeightSource.HEIGHT_CUT,
    var pinBones: List<String> = emptyList(), var colliderBones: List<String> = listOf("Hips", "Spine", "LeftUpLeg", "RightUpLeg"),
    var maxDistanceTop: Float = 0.02f, var maxDistanceBottom: Float = 0.25f,
    var stretchCompliance: Float = 0f, var bendCompliance: Float = 1e-3f, var damping: Float = 0.05f,
    var drag: Float = 1f, var lift: Float = 0.3f, var windScale: Float = 1f,
    var inertiaScale: Float = 0.6f, var resetDistance: Float = 2f, var simulateDistance: Float = 25f,
)
```

- Inline on `EquipDef.cloth: ClothProfile?` (the item JSON), so a jacket carries its cloth wherever it is worn.
- Inline on a `ClothComponent` for cloth that is not equipment: a flag or banner pinned to its own transform's top
  edge (`shape = PLANE`, pins on the transform instead of bones), a cape on an NPC prefab. Any game, not only skating.
- No new asset type: inline only, as ragdoll profiles started. A shared `*.cloth.json` can come later if items
  repeat profiles.

### 7.2 Editor

- **Cloth inspector** (`ClothComponent`, and a *Cloth* section in `ItemFileInspector` for `EquipDef.cloth`), modelled
  on `RagdollInspector`: presets (Jacket, Shirt, Cape, Skirt, Flag), the profile fields with ranges, *Rebuild proxy*.
- **Viewport overlay** when the object is selected: particles (pinned ones in another colour), constraints, max
  distance spheres, body capsules, the free-region cut. Drawn through the physics debug draw path.
- **Simulate in editor** toggle: runs the cloth on the animated or rest pose in edit mode, with a *wind preview*
  that reads the scene's environment, so wind and profile can be tuned without Play.
- **CLI and MCP (rule 15)**: profile fields through the generic component and asset edit ops; *Rebuild proxy* and a
  `cloth.inspect` report (particle count, pins, palette size against the 56 limit, warnings such as "no vertices
  below the cut") as operations in `editor/operations`, used by the editor buttons.

## 8. Slices and owners

Each slice is under 50 files and at most two domains.

| Slice | Owner | What | Tests |
|---|---|---|---|
| S1 | PHY | `engine/physics3d/cloth/`: `ClothProfile`, `ClothSolver` (XPBD constraints, max distance, capsules, aero with `WindField`, fixed sub-steps, interpolation, reset), benchmark numbers into §4 | Unit: a pinned strip hangs to rest length; wind and relative speed bend it the same way; max distance holds; capsules push out; frame-rate independence (30 vs 144 fps); teleport reset |
| S2 | ANI | `ClothRig`: free region, proxy layout, pins on bones, reweighting, synthetic skeleton and palette writer; `JointRemap` onto it | Headless on the real `skate_jacket.glb` and James rig: weights sum to 1, max 4 influences, collar vertices unchanged, palette ≤ 56, bind pose reproduces today's skinning exactly |
| S3 | PHY | `ClothComponent`, `ClothSystem` (LATE_UPDATE after `FootIkSystem`; environment wind; LOD; edit-mode rest; flag/plane mode on a transform) | Unit on systems with a fake pose: order, wind source, LOD stop and blend, pause |
| S4 | GPL (equipment) | `EquipDef.cloth`; `AppearanceSystem` builds the rig for skinned items that have one; `skate.jacket` gets a profile; the MainScene skater wears it | Unit on `AppearanceSystem`; `docs/testing`: MainScene, skate fast, change wind with the wind presets |
| S5 | EDT + CLI | Cloth inspector, `ItemFileInspector` section, viewport overlay, *Simulate in editor*; `Rebuild proxy` and `cloth.inspect` operations with CLI/MCP parity | Editor unit tests; operation tests in `tools:cli` / `tools:mcp` |
| S6 | SMP | Feature Showcase: a flag and a caped figure in wind, labelled, with a wind preset switch; `docs/samples.md` checklist | `FeatureShowcaseSmokeTest` |

Order: S1, then S2 and S3 in parallel (S3 against a test rig), then S4, S5, S6. REN, AND, VK and AST have no slice
with option C. Option B or D would add REN (dynamic vertex buffers, normals), AND (GL ES) and VK slices.

## 9. Risks

- Proxy too coarse for a garment: raise rows/columns per profile (palette limit checked by `cloth.inspect`), or
  option D later.
- Cloth through the board or the legs in tricks: max distance is the hard stop; capsules on the lower legs can be
  added per profile.
- Reweighting changes the bind-pose look: S2's test pins "bind pose matches today's skinning".
- Replays and multiplayer: the cloth is cosmetic and local; it never feeds gameplay, so it is not recorded or
  replicated.

## 10. Questions for the human

One decision each, recommended option first.

- **Q1: Which cloth solver?**
  A (recommended): our own XPBD solver in Kotlin, same on Bullet, Jolt, SIMPLE, desktop and Android.
  B: Jolt soft bodies (best dense cloth, Jolt worlds only or a second Jolt world for cloth).
  C: Bullet soft bodies (whole world becomes a soft-rigid world, Bullet only).
- **Q2: How does the simulated cloth reach the mesh?**
  A (recommended): a coarse proxy driving cloth bones through GPU skinning; no renderer change, fits the GL ES bone
  limit, about 0.1 ms per garment on the phone.
  B: per-vertex cloth written to dynamic vertex buffers; finer folds, needs REN, AND and VK work and costs several ms
  on the phone.
- **Q3: What does the cloth collide with?**
  A (recommended): the wearer's body capsules only.
  B: also the world (ground, rails, ramps) through physics queries, at a higher cost per particle.
- **Q4: Cloth on Android?**
  A (recommended): on, with LOD and halved iterations at `graphicsQuality = LOW`.
  B: off on Android (clothing stays skinned, as today).

## 11. Decisions for the lead (assumptions until overruled)

- `ClothSystem.kt` and `ClothComponent.kt` sit with the physics systems and components (`engine/ecs/systems`,
  `engine/ecs/components`), owned by PHY like `RagdollSystem.kt` and `RagdollComponent.kt`.
- `AppearanceSystem` and `EquipDef` changes go to GPL as the equipment owner.
- Profiles are inline (equipment item JSON and `ClothComponent`); no `*.cloth.json` asset yet.
- Self-collision, tearing and cloth-to-cloth layering are out of scope.
