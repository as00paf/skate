# AUD-32: surface-material footsteps, tyre and wheel sounds

Status: design, awaiting approval. No code changed.
Scope: how a contact (a foot, a tyre, a skate wheel) finds the surface under it, and which sounds it plays. It covers footsteps (Parkour), tyres (Racing) and skate wheels (Skate), and compares a sound-map texture with material zones.

## 1. What already exists

Most of the mapping is already in place. The gaps are the producers (nothing sends some of the contacts) and where on a mesh the surface is looked up.

| Piece | Where | What it does |
|---|---|---|
| `SurfaceType` / `SurfaceTypes` | `engine/terrain/surface` (REN) | One record per surface: friction, grip, particles, wetness, and `audio`, the prefix of its sound sets (`surface.<id>`). 13 general and 6 skate built-ins. Projects override them or add new ones with `.sksurface` files (`ProjectSurfaces`); a new id sounds like its `base` until it names its own `audio`. |
| `Material.surface` | `engine/assets/data/models/Material.kt`, `.skmat` | The surface of a mesh. Defaults to `concrete`. |
| Terrain layers | `TerrainLayer.surface` | One surface per splat layer. `SurfaceQueries.surfaceAt` gives the dominant layer, `blendAt` gives the two strongest layers with their weights, plus water above the ground and snow cover. |
| `SurfaceQueries.surfaceOf(hit)` / `surfaceOfMesh(go)` | same | A physics hit becomes a surface: the terrain at the point, water above it, or the mesh's material. |
| `SurfaceAudio.kt` | `engine/audio` (AUD) | Sound kinds `FOOTSTEP`, `LAND` (one-shots) and `ROLL`, `SLIDE` (loops). Sets are named `surface.<id>.<kind>`, with placeholder WAVs in `assets/Sounds/Surfaces/<id>/`. `SurfaceAudioConfig.clips` lets a game replace any set. `SurfaceLoopMix` cross-fades loop layers across a border. |
| `AudioSystem` | AUD | Footsteps come from `footstep*` animation markers. Landings come from `SurfaceLanded`, roll and slide loops from `SurfaceContact` (one layer per surface, terrain cross-fade). Voices are stolen by priority, and at most 6 one-shots start per frame. |
| `SkateSurfaceAudioSystem` | `engine/gameplay/skate/player` (GPL) | Sends the board's `SurfaceContact` every fixed step (roll and slide speed, mesh surface id or null for terrain) and `SurfaceLanded` when it lands. |
| `RaycastVehicleSolver` | PHY | Gives wheels on terrain the friction of the surface under them. `WheelState` exposes grounded, load, spin and slip, but not the contact point or the surface. |

## 2. Gaps per game

### 2.1 Footsteps (Parkour)
1. **Footsteps never fire.** No built-in clip (`ParkourClips`, `MixamoParkourClips`) has `footstep` markers, so the runner makes no sound. `TrailWriters` already handles the same problem for footprints: it plants a foot every `strideLength` metres when markers are missing.
2. **Footsteps on meshes always sound like concrete.** A marker footstep is queued with `surface = null`, which reads the terrain at the character's XZ position. Parkour has no terrain: every step falls back to `SurfaceTypes.DEFAULT`, so a metal roof or a wooden crate sounds like concrete. On a multi-level map the XZ lookup is also wrong: a rooftop above a terrain street would report the street.
3. **The step plays at the character's root**, not at the foot. This is fine for 3D panning at gameplay distances; the note keeps it.
4. **Characters make no landing sound.** Only the board sends `SurfaceLanded`.
5. **The Parkour blocks all use the default material** (`concrete`): there is nothing to tell apart yet.

### 2.2 Tyres (Racing)
1. **Vehicles make no sound at all**: no tyre roll, no skid, no engine.
2. `WheelState` has no contact point and no surface. On a mesh, a wheel takes the body's friction, and nothing records which material it touched.
3. Tyres need their own sets. A car tyre on gravel does not sound like a skate wheel on gravel (`roll`), and a skid is not a skate powerslide (`slide`).

### 2.3 Skate wheels (Skate)
1. Rolling, powerslides and landings work.
2. **Grinds are silent.** `BoardSurfaceEvents.rolling` excludes `GRIND`, so a grind sends an ungrounded contact and the roll fades out. Nothing plays the rail or coping surface.
3. Pop, tail and nose taps are not tied to a surface and are out of scope here (they go to a GPL/AUD skate-SFX task if wanted).

## 3. Sound-map texture vs material zones

The question is how one big surface (a road, a plaza) gets local variation: a puddle on asphalt, broken glass on a pavement, a sand drift on concrete.

### Option A: sound-map texture
A low-resolution texture painted in the editor, where each texel holds surface ids and weights (for example RGBA8: two ids and two weights, or four weight channels against a 4-entry palette). There are two ways to place it:
- **World-space XZ projection** over a region, like a terrain splat map. It is cheap to sample (the same code as `TerrainWeights`). It breaks on stacked geometry: the rooftop and the street under it share one texel. That rules it out for Parkour and for any city with bridges, tunnels or interiors.
- **Per-mesh UV (UV2) texture.** Correct on stacked geometry, but the lookup needs the hit's triangle and barycentric coordinates. No physics backend returns those today: it would be new PHY work on Bullet, Jolt and Simple. It also needs a CPU copy of the texture (render textures live on the GPU), and every mesh that uses it needs a second UV set.

Pros: painterly blends, fine detail (scattered glass), and natural cross-fades from the weights.
Cons: a new paint tool (EDT), a new asset type with packing (AST), a CPU-side sampler, and with UV2 a physics API change. It also drifts from gameplay: physics friction reads `Material.surface`, so a puddle painted only into the sound map would sound wet but grip like dry asphalt, unless physics reads the texture too. For open ground the engine **already has this**: the terrain splat layers are a world-space surface map, with blending.

### Option B: material zones (recommended)
Keep one source of truth, which already exists: **the surface is whatever the contact touches** (the terrain splat, the mesh's `Material.surface`, water above it). Add one small component for local variation:

`SurfaceZone` (component, AUD-owned): a box or sphere volume (from the `Transform`'s scale) with
- `surface: String`: a surface id (built-in or `.sksurface`);
- `mode: REPLACE | LAYER`. `REPLACE` hears the zone's surface instead of the ground (a carpet in a concrete hall). `LAYER` plays the zone's set **on top of** the ground's (a puddle on asphalt: asphalt step + splash; glass on pavement: pavement step + crunch);
- `falloff: Float` (metres): the weight fades from 1 inside to 0 at the edge, so loops cross-fade through `SurfaceLoopMix` just as at terrain borders;
- `priority: Int`: the highest priority wins where zones overlap, the same rule as `ReverbZone`;
- (later, not in this task) `affectsPhysics`, so a puddle could also lower grip. Physics would then read the same zone, so sound and grip cannot disagree.

Pros: no new asset type and no paint tool. It is placed with the existing transform gizmos, works on stacked geometry (it is a volume, not a projection), and stays inspectable and scriptable (a script can spawn a glass zone when a window breaks). It costs a few AABB tests per contact, against a handful of zones near the listener. `LAYER` gives the "blend" effect the texture promised for the common cases (wet, debris), without losing the base surface.
Cons: scattered fine detail needs several small zones, and a zone is a shape, not a painted mask.

### Recommendation
**B: material zones**, layered on what exists (mesh material, terrain splat, water), plus `SurfaceZone` with `LAYER` and `REPLACE`. Terrain already covers the texture case for open ground. Revisit a per-mesh sound map only if a game needs painted detail that zones cannot place. That would come after a PHY task exposing hit barycentrics, and it would read through the same `SurfaceQueries` entry point, so producers would not change.

## 4. Mapping model (final)

- **Look up the surface at the contact, in this order:** an explicit surface id from the producer, then the highest-priority `REPLACE` zone around the point, then the hit's surface (mesh material / terrain blend / water), then `SurfaceTypes.DEFAULT`. `LAYER` zones then add their sets on top, weighted by falloff.
- **Producers send the surface id when they hit a mesh.** `null` means terrain at the point, as `SurfaceContact` and `SurfaceLanded` already do. A footstep gets the same option (see 5, AUD-32a).
- **Set names** stay `surface.<audio>.<kind>`. New kinds: `tyre` (loop, tyre roll), `skid` (loop, tyre slip) and `grind` (loop, skate truck or board on a rail). Fallbacks when a surface has no file for a kind: `grind` → `slide`; `skid` → silent; `tyre` → silent. A car must not play a skate-wheel roll, and a missing tyre set is a content gap, not a sound to fake.
- **Voice budget:** one tyre loop and one skid loop **per vehicle**, not per wheel. They take the load-weighted surface of the grounded wheels (the two strongest, through `SurfaceLoopMix`), at the mean wheel speed and the maximum slip. Four wheels times layers would drain the voice pool.
- **Zones stay in AUD's world view.** `AudioSystem` collects `SurfaceZone`s through a cached query (AUD-31 style) and checks them only for contacts that are audible (within `maxDistance` of the listener).

## 5. Implementation slices

| Slice | Owner | What | Depends on |
|---|---|---|---|
| **AUD-32a** | GPL | `GroundStateComponent.groundSurface: String?`: `GroundProbeSystem` fills it from the tag sphere-cast it already does (`SurfaceQueries.surfaceOfMesh` for a mesh, null for terrain, as `BoardSurfaceEvents.surfaceOf`). A few lines, plus a unit test. | none |
| **AUD-32b** | AUD | **Parkour footsteps (the "Done when" slice).** A pure `FootstepCadence`, per character with a `GroundStateComponent` and a body: a marker footstep takes the surface from `groundSurface`; without markers within `markerTimeout`, a step plays every `strideLength` metres travelled while standing (stride scales with speed, so sprinting steps come faster). The volume scales with speed. A landing (`wasGrounded` false → standing) plays `LAND` at the vertical impact speed. Settings live in `SurfaceAudioConfig`. Unit tests on the cadence and on the surface choice. | AUD-32a (without it, footsteps work on terrain only) |
| **AUD-32c** | SMP | Parkour: give the blocks surfaces (metal roofs, wooden crates, concrete ledges, a gravel patch), add `docs/testing/AUD-32.md` steps, and refresh the shot if the look changes. | AUD-32b |
| **AUD-32d** | AUD | `SurfaceZone` (component, inspector strings in `editor/audio`, serialization), with `REPLACE` / `LAYER` / falloff / priority resolution in `AudioSystem`, for footsteps, landings and loops. Two placeholder overlay surfaces: `puddle` (base `water`, splash sets) and `glass_shards` (crunch sets) as built-in `.sksurface` + WAVs. | AUD-32b. Needs AST for the new component's serializer registration if that is not generic (`NEEDS AST`), and ECS for `ComponentType` (`NEEDS ECS`). |
| **AUD-32e** | PHY | `WheelState.contactPoint: Vector3f` and `contactSurface: String?` (mesh material surface; terrain via `contactSurfaces` as the friction lookup already does; null when airborne), on Raycast, Bullet and Jolt native. | none |
| **AUD-32f** | AUD | Vehicle tyre audio: new kinds `tyre` and `skid`, one loop each per `VehicleComponent` as in section 4, with pitch by wheel speed and gain by slip. Placeholder `tyre` and `skid` sets for asphalt, concrete, dirt, gravel, grass, sand, snow and water. Unit tests on the aggregation. | AUD-32e |
| **AUD-32g** | SMP | Racing: asphalt track, dirt or grass verges, a gravel trap, and testing steps (this fits GPL-102's "sounds testbed"). | AUD-32f |
| **AUD-32h** | GPL + AUD | Skate grinds. GPL: while in `GRIND`, `SkateSurfaceAudioSystem` sends a `SurfaceContact` with the grind speed and the rail's surface. AUD: a `GRIND` kind (fallback `slide`), with placeholder sets for coping and metal. | none |

Order: AUD-32a → 32b → 32c finishes the task's "Done when". The rest are follow-up tasks for the lead to file: 32d, then 32e → 32f → 32g, with 32h independent.

Out of scope: vehicle engine sound (RPM, gears), which belongs in its own AUD task next to GPL-102; skate pop and taps; and physics reading `SurfaceZone`.

## 5.1 AUD-32d as built (AUD-34)

- `SurfaceZone` lives in `engine/audio` (with `SurfaceZoneMode`, `SurfaceZoneShape`); registration is one line each in
  `ComponentType`, `Component.type`, `Serializer` and the editor's `ComponentCategory`. The generic inspector draws it,
  and the CLI/MCP edit it with `component.add` / `component.set`.
- `puddle` and `glass_shards` are **zone-only** surfaces (`OverlaySurfaces`, AUD), not new `SurfaceTypes` built-ins:
  physics, the surface pickers and the debug view never see them, so REN's lists, strings and saved terrain codes stay
  unchanged. Lookups go `SurfaceTypes.find(id)` (project `.sksurface` first) then `OverlaySurfaces`, then concrete; a
  producer may also name them (a `SurfaceLanded` with `surface = "puddle"`).
- Resolution per contact: at most one `REPLACE` and one `LAYER` zone (highest priority, then largest weight). A box's
  falloff is measured from its sides only, so a flat puddle does not fade with height. Loops: the replace surface takes
  `weight` of every target (cross-fade), the layer adds `level * weight`. One-shots are not cross-faded: the replace
  surface is heard from weight 0.5, and the layer plays a second one-shot at `volume * weight` (it counts against
  `maxOneShotsPerFrame`). Zones are only checked for contacts within `maxDistance` of the listener.

## 5.2 AUD-32f as built (AUD-35)

- Kinds `TYRE` and `SKID` (`SurfaceSoundKind`), sets `surface.<audio>.tyre|skid`. Placeholders (one loop each) for
  asphalt, concrete, dirt, gravel, grass, sand, snow and water (`TyreSounds.PLACEHOLDERS`, made by
  `tools/scripts/tyre_surface_sounds.py`); every other surface is silent for both kinds unless the game names clips in
  `SurfaceAudioConfig.clips`. Water's only surface files are its tyre spray and skid.
- `TyreAudio.aggregate` (pure) sums a vehicle's `WheelState`s: the grounded wheels' surfaces weighted by load (a wheel
  reporting no load counts 1 N), the two strongest through `SurfaceLoopMix`, the mean wheel surface speed
  (|spin| × radius), the largest **slip speed**, and the load-weighted contact centre as the sound's position. The
  slip speed is the tyre's speed over the ground, from the chassis speed, the spin and the slip angle:
  `WheelState.longitudinalSlip` is a ratio that blows up at a standstill, so it is not used.
- `AudioSystem` keeps one tyre and one skid loop per enabled `VehicleComponent` (cached query). Tyre: gain by mean
  speed (`fullTyreSpeed`), pitch `minTyrePitch..maxTyrePitch`. Skid (AUD-41): the loudest of slip angle
  (`minSkidAngle` 8 to `fullSkidAngle` 20 degrees), wheel lock (`minLockSlip`) and wheelspin (`minSpinSlip` 9 m/s). Heard to `vehicleMaxDistance` (60 m). `SurfaceZone`s apply as for the board.
- Demo: the Racing template's `Ground` is asphalt and its -X straight carries seven 8 m patches (concrete, dirt, gravel,
  grass, sand, snow, water) 5 mm above it, with the track's grip (sound only), ahead of SMP's AUD-32g layout.

## 5.3 AUD-32g as built (SMP-53)

- The strip is replaced. The track is all asphalt; the walls moved out to make room for a run-off: a dirt verge
  (`Verge_East`), grass verges, and a gravel trap behind the corner after each long straight. Concrete, sand, snow and
  water, which the run-off does not need, are patches in the grass verge of the -X straight.
- Sound only. A wheel on a mesh takes the ground body's friction and no rolling resistance; per-surface grip and drag
  exist for terrain contacts only (`RaycastVehicleSolver.groundSurface`). GPL-102 owns the driving feel.

## 6. Assumptions
- Footsteps stay one sound per step: no left/right variation, and the position is the character root.
- A stride-based fallback is acceptable for Parkour. Adding `footstep` markers to the built-in Mixamo clips is better, but it is ANI/AST content work, and the fallback is needed anyway for user clips without markers.
- Placeholder sounds are generated or simple recorded placeholders in the same style as the existing `assets/Sounds/Surfaces`. Real content comes later (asset store).

## Questions for the human
1. **Surface variation model:** (recommended) material zones: the mesh material, terrain layers, and a new `SurfaceZone` volume that replaces or layers a surface. The alternative is a painted sound-map texture (needs a paint tool, a new asset type, and physics changes for meshes).
2. **Puddles and glass:** (recommended) *layer* on top of the ground's sound (asphalt step + splash). The alternative is to *replace* the ground's sound (a wet step instead of an asphalt step).
3. **Parkour footsteps without animation markers:** (recommended) a stride-based fallback in audio now, with markers added to the built-in clips later as a separate ANI task. The alternative is to wait for markers on the clips.
