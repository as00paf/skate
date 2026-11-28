# REN-45: Post-processing panel — design

Status: **draft, rev 1, awaiting approval.**
Source: EDT-106 audit (`docs/design/EDT-106.md`, §"PostProcessSettings": "no way to tune post-processing").
Human decision already taken (2026-11-18): **project defaults with a per-scene override.** This note covers how
that works, how it combines with the quality preset, and how the panel edits it with undo.

## 1. Where things stand today

- `PostProcessSettings` (`engine/render/renderer/passes/`) is a mutable object owned by `PostProcessPass`. It holds
  every effect's enable flag and parameters (bloom intensity/threshold, ACES exposure, gamma, FXAA strength, SSAO
  radius/intensity) plus `ssrSteps` (read by the water pass, not a post effect).
- **Nothing is saved.** Values live only in memory and reset on every launch.
- `PostProcessQualityPreset.apply` **overwrites** enable flags *and* look parameters (e.g. ULTRA sets bloom 0.1,
  SSAO radius 2.0). Any hand-tuned value would be lost as soon as the preset is applied.
- The game applies the preset at startup (`GameMain.applyGameGraphicsSettings`). The editor does **not**:
  `GraphicsSettings.applyToEngine` sets shadows, MSAA and textures but never the post-processing preset, so the
  viewport ignores the project quality for post-processing. (Pre-existing gap; fixed by task 4 below.)
- The render graph window (EDT-54) toggles effects as pass stages through `SetRenderPassEnabledCommand`, which
  mutates `PostProcessSettings` directly.

## 2. Goals and non-goals

**Goals**
1. Every post effect's enable flag and parameters can be edited in the editor, with undo/redo.
2. Values are saved: **project defaults** in the project file, an optional **per-scene override** in the scene.
3. The quality preset keeps controlling *cost* (which expensive effects may run, SSR steps), not the *look*.
4. Same result in the editor viewport, Play, and the exported game, on OpenGL and Vulkan.
5. Pure resolve logic, unit-tested without GL.

**Non-goals (now)**
- Volume-style local overrides (blend zones in space). The resolver is written so a later volume layer can be
  added between the scene and the quality cap.
- New effects (colour grading, vignette, DOF, motion blur): separate tasks; adding one means adding a field group
  (§3.1) and a section to the panel.
- Reordering the pipeline. `PostEffect.DEFAULT_PIPELINE` stays fixed.
- Post-processing in exports that render without the scene FBO (`useFbo == false`): already skipped, unchanged.

## 3. Data model

### 3.1 `PostProcessProfile` (new, engine, serializable, immutable)

`engine/render/post/PostProcessProfile.kt`, a `@Serializable data class` with one nested group per effect:

```kotlin
@Serializable data class PostProcessProfile(
    val ssao: SsaoParams = SsaoParams(),            // enabled=false, radius=1.5, intensity=0.8
    val bloom: BloomParams = BloomParams(),         // enabled=true, intensity=0.05, threshold=1.0
    val tonemapping: TonemapParams = TonemapParams(), // enabled=false, exposure=1.0
    val gamma: GammaParams = GammaParams(),         // enabled=false, value=2.2
    val fxaa: FxaaParams = FxaaParams(),            // enabled=true, strength=0.9
)
```

- Defaults equal today's `PostProcessSettings` defaults, so a project with no saved profile looks the same as now.
- Each group has a `clamped()` that applies the existing ranges (bloom 0..5, SSAO/FXAA 0..1, plus new ranges for
  threshold 0..10, exposure 0.01..16, gamma 1..3, radius 0.1..8). The panel sliders use the same constants.
- Immutable, so an undo command just keeps the before and after values (§5).
- `ssrSteps` is **not** in the profile. It is a cost knob of the quality preset only.

### 3.2 Project defaults

`Project.postProcess: PostProcessProfile = PostProcessProfile()`. kotlinx defaults keep old project files loading
unchanged. The engine never imports `Project`, so the editor and `GameMain` push it into an engine-side holder
`PostProcessDefaults.profile` (same pattern as `ShadowSettings` / `MsaaSettings`).

### 3.3 Per-scene override: `PostProcessComponent` (new `SceneComponent`)

A new scene component rather than more fields on `EnvironmentComponent`: post-processing is a camera/image
concern, not an environment one, and `EnvironmentComponent` already has 30 fields. The component is optional; a
scene without it uses the project defaults.

```kotlin
@Serializable data class PostProcessComponent(
    var overrideSsao: Boolean = false,        var ssao: SsaoParams = SsaoParams(),
    var overrideBloom: Boolean = false,       var bloom: BloomParams = BloomParams(),
    var overrideTonemapping: Boolean = false, var tonemapping: TonemapParams = TonemapParams(),
    var overrideGamma: Boolean = false,       var gamma: GammaParams = GammaParams(),
    var overrideFxaa: Boolean = false,        var fxaa: FxaaParams = FxaaParams(),
) : SceneComponent()
```

**Override granularity is per effect** (recommended, Q2): ticking "Override" on Bloom makes the scene's whole bloom
group replace the project's bloom group. When the box is ticked, the scene's group is seeded from the current
project values, so ticking it changes nothing visually until a value is edited. Disabling the component
(`enabled = false`) turns off every override.

## 4. Resolve: project → scene → quality → view mask

One pure function, `PostProcessResolver.resolve(defaults, scene, quality, viewMask, out: PostProcessSettings)`,
writes into the pass's existing `PostProcessSettings` (no per-frame allocation):

1. **Project defaults**: start from `PostProcessDefaults.profile`.
2. **Scene override**: for each effect whose `overrideX` is true on an enabled `PostProcessComponent`, take the
   scene's group.
3. **Quality cap** (recommended, Q1): the quality preset only *gates* expensive effects and sets `ssrSteps`. It
   never changes a parameter value.

   | Quality | SSAO | Bloom | FXAA | Tonemapping / gamma | `ssrSteps` |
   |---|---|---|---|---|---|
   | LOW | off | off | off | as authored | 0 |
   | MEDIUM | off | as authored | as authored | as authored | 16 |
   | HIGH / ULTRA | as authored | as authored | as authored | as authored | 32 |

   "as authored" = the resolved enable flag from steps 1-2. The cap can only switch effects **off**, never on.
   Tonemapping and gamma are never gated: they are cheap, and turning them off changes the colours, not just the
   quality. ULTRA's current bloom/SSAO bumps are dropped (they changed the look per machine). If more headroom is
   wanted later, ULTRA can raise *cost* knobs (e.g. SSAO sample count) once the shader exposes one.
4. **View mask** (editor only, recommended, Q3): the render graph window's stage toggles become a transient debug
   mask (`PostProcessPass.viewMask`, not saved, not undoable through the scene). They can only hide an effect
   that resolved on. This keeps EDT-54's "switch a stage off to compare" without letting it fight the saved values.

The resolver runs once per frame in `PostProcessPass.execute` (a handful of field copies) or, if profiling shows
it matters, only when a version counter on the inputs changes. `PostProcessQualityPreset.apply` is replaced by
`PostProcessQualityCap` (step 3). `PostProcessPass.updateSettings`/`toggleEffect` are removed. Their callers
(`GameMain`, tests) move to the holders. `RenderResourcesFactory`'s `ssrSteps` lambda keeps reading the
resolved settings.

The panel shows the result of step 3 next to each effect: "Disabled by quality (Low)" when the cap turned off an
authored effect, so the user knows why a ticked effect does not show.

## 5. Editing and undo

### 5.1 Panel

A dockable **Post-Processing** window (recommended, Q4), opened from Window → Rendering. UI written by REN,
reviewed by skate-editor, registered by EDT (`NEEDS EDT`).

```
 Post-Processing                                    [Project defaults | This scene]
 Quality: High (Project Settings)
 ▼ SSAO        [x] Enabled                [ ] Override (scene scope only)
     Radius     [====|-----] 1.50
     Intensity  [======|---] 0.80
 ▼ Bloom       [x] Enabled                [x] Override
     Intensity  ...      Threshold ...
 ▶ Tonemapping   ▶ Gamma   ▶ FXAA   (FXAA: "Disabled by quality (Low)")
                                         [Reset section]  [Reset all]
```

- **Project defaults** scope edits `Project.postProcess` and marks the project dirty.
- **This scene** scope edits the current scene's `PostProcessComponent`. If there is none, the first edit adds it
  (one undo step: add + first change). Non-overridden sections are shown read-only with the project values.
- Group headers, labels and tooltips use `editor/render` keys (`lbl.post_process.*`, EN + FR), stable IDs via
  `stringManager.label(...)`, and `strings.tipped(...)` for buttons (EDT-05/06/38 guards).

### 5.2 Commands (all through the service layer → `UndoRedoManager.executeCommand`)

- `SetProjectPostProcessCommand(project, before: PostProcessProfile, after: PostProcessProfile)`: execute sets
  `after` and pushes it to `PostProcessDefaults`; undo restores `before`. One command per finished slider drag
  (edit-begin snapshot → edit-end commit, same as the inspector edit tracker), not one per frame.
- Scene scope: `SetScenePostProcessCommand(scene, before: PostProcessComponent snapshot, after)`, same drag
  merging. The component's fields are also editable in the Inspector through the existing reflected
  `ComponentFieldAction` path, which is already undoable.
- "Reset section" / "Reset all" are the same commands with the default group/profile as `after`.
- `command.SetProjectPostProcessCommand` / `command.SetScenePostProcessCommand` keys for Command History
  (`CommandNamesTest`).

## 6. Runtime wiring

- **Editor**: on project load and on every `SetProjectPostProcessCommand`, `PostProcessDefaults.profile =
  project.postProcess`. `GraphicsSettings.applyToEngine` also sets `PostProcessQualityCap.quality`, which fixes the
  editor gap in §1.
- **Play** uses the same holders. The scene component is serialized with the scene, so it survives the Play
  snapshot/restore.
- **Exported game**: `GameMain` sets `PostProcessDefaults.profile` from the packed project and the quality cap from
  `game.settings.json` → project quality, as it does today for the preset.
- **Vulkan**: no change. The VK post pass reads the same resolved `PostProcessSettings`. The existing parity GPU
  tests keep running on the defaults.
- Serialization: register `PostProcessComponent` as a `SceneComponent` subclass in `Serializer` (AST-owned file,
  `NEEDS AST`) and in the editor component list (`editor/imgui/components/Component.kt`, EDT).

## 7. Tests (unit, no GL)

- `PostProcessResolverTest`: defaults only; per-effect override replaces only its group; disabled component is
  ignored; quality cap only turns effects off (LOW/MEDIUM/HIGH table); tonemapping/gamma never gated; view mask
  only hides; `ssrSteps` per quality; writes into `out` without allocating a new settings object.
- `PostProcessProfileTest`: defaults equal the old `PostProcessSettings` defaults; `clamped()` ranges; JSON round
  trip; an old project JSON without `postProcess` loads with defaults.
- `PostProcessComponentTest`: serialization round trip; ticking an override seeds from the project values.
- `SetProjectPostProcessCommandTest` / `SetScenePostProcessCommandTest`: execute/undo/redo, holder updated,
  add-component-on-first-edit undoes as one step, reset commands.
- Update `PostProcessQualityPresetTest` → `PostProcessQualityCapTest`, and `PostProcessPassTest` for the
  removed mutators and the view mask.

## 8. Task breakdown (all REN unless noted)

1. `PostProcessProfile` + param groups + clamps + tests.
2. `PostProcessResolver` + `PostProcessQualityCap` + `PostProcessDefaults`; `PostProcessPass` resolves each frame;
   view mask replaces stage mutation; tests.
3. `PostProcessComponent` + serialization registration (`NEEDS AST`: `Serializer` subclass; `NEEDS EDT`: component
   list) + tests.
4. `Project.postProcess` + editor/game wiring (`GraphicsSettings.applyToEngine`, `GameMain`) + tests.
   `Project.kt`/`GameMain.kt` are outside REN paths: done by EDT/GPL or with the lead's OK.
5. Commands + service methods + string keys (EN/FR) + tests.
6. Post-Processing window (REN writes, EDT reviews and registers in the Window menu).

## Questions for the human

1. **Quality preset role.** (a) *Recommended:* the preset only switches expensive effects off and sets SSR steps.
   Authored values (intensity, radius) are never changed, so the look matches on every machine. (b) Keep today's
   behaviour where ULTRA also raises bloom/SSAO strength, on top of the authored values.
2. **Override granularity.** (a) *Recommended:* per effect (an "Override" box per section; the scene's whole group
   replaces the project's). (b) Per field (one box per value, like Unity volumes): finer, but twice the UI.
   (c) Whole profile (one box for everything).
3. **Render graph stage toggles (EDT-54).** (a) *Recommended:* they become an editor-only "hide this effect" view
   toggle, not saved. (b) They edit the saved profile (project or scene scope) through undoable commands.
4. **Panel location.** (a) *Recommended:* a dedicated dockable Post-Processing window, plus the scene component in
   the Inspector. (b) A section in Project Settings for the defaults, and scene overrides only through the Inspector.
