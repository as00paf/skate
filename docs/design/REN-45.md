# REN-45: Post-processing panel — design

Status: **approved, rev 2** (human decisions 2026-11-28, §9). Rev 2 reworks the data model, the resolve step and the
panel for per-field overrides (Q2) and makes the render graph stage toggles edit the saved profile (Q3).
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

All engine types live in `engine/render/post/` (pure, no GL).

### 3.1 `PostProcessParam` (enum): one entry per editable value

| Param | Effect | Kind | Range | Default |
|---|---|---|---|---|
| `SSAO_ENABLED` | SSAO | toggle | | off |
| `SSAO_RADIUS` | SSAO | value | 0..8 | 1.5 |
| `SSAO_INTENSITY` | SSAO | value | 0..1 | 0.8 |
| `BLOOM_ENABLED` | Bloom | toggle | | on |
| `BLOOM_INTENSITY` | Bloom | value | 0..5 | 0.05 |
| `BLOOM_THRESHOLD` | Bloom | value | 0..10 | 1.0 |
| `TONEMAPPING_ENABLED` | Tonemapping | toggle | | off |
| `TONEMAPPING_EXPOSURE` | Tonemapping | value | 0.01..16 | 1.0 |
| `GAMMA_ENABLED` | Gamma | toggle | | off |
| `GAMMA_VALUE` | Gamma | value | 1..3 | 2.2 |
| `FXAA_ENABLED` | FXAA | toggle | | on |
| `FXAA_STRENGTH` | FXAA | value | 0..1 | 0.9 |

Each entry knows its `PostEffect`, its kind, its range and its label key (`lbl.post_process.param.<name>`). The panel,
the inspector, the clamps and the override set all iterate this one list, so a new parameter is one enum entry plus
one profile field.

### 3.2 `PostProcessProfile` (serializable, immutable)

A flat `@Serializable data class` with one field per param (`ssaoEnabled`, `ssaoRadius`, ..., `fxaaStrength`).
Defaults equal today's `PostProcessSettings` defaults, so nothing changes visually. Typed access by param
(`getBoolean(p)`, `getFloat(p)`, `with(p, value)`), `clamped()` (ranges above) and `writeTo(PostProcessSettings)`.
Immutable, so undo keeps before/after values. `ssrSteps` is not in the profile: it is a quality knob only.

### 3.3 Project defaults: `PostProcessConfig`

`PostProcessConfig` holds the runtime inputs: `projectDefaults: PostProcessProfile` and `quality:
PostProcessQuality`. `PostProcessConfig.shared` is the instance the editor and the game use (same role as
`ShadowSettings`), and the pass takes a config in its constructor so tests use their own. Listeners
(`addDefaultsListener`) let the editor copy the defaults back into the project when they change.

The saved copy is `Project.postProcess: PostProcessProfile = PostProcessProfile()` (EDT owns `Project.kt`): the
editor sets `PostProcessConfig.shared.projectDefaults` on project load and writes changes back through the listener
(marking the project dirty). The game sets it from the packed project in `GameMain`.

### 3.4 Per-scene override: `PostProcessComponent` (`SceneComponent`), per field (Q2)

```kotlin
@Serializable class PostProcessComponent(
    var overrides: Set<PostProcessParam> = emptySet(),   // which params this scene overrides
    var values: PostProcessProfile = PostProcessProfile(), // the scene's value for each overridden param
) : SceneComponent()
```

Only params in `overrides` are read from `values`; the rest come from the project. Ticking a param's override box
seeds its scene value from the current project value (so ticking alone changes nothing on screen). Unticking keeps
the stored value, so ticking again brings it back. A disabled component (`enabled = false`) overrides nothing.

## 4. Resolve: project → scene → quality

`PostProcessResolver.resolve(defaults, component, quality, out: PostProcessSettings)` runs at the start of
`PostProcessPass.execute`. It writes into the pass's existing settings object, with no allocation:

1. **Project defaults**: every param from `config.projectDefaults`.
2. **Scene overrides**: each param in `component.overrides` (enabled component only) from `component.values`.
   Steps 1+2 give the **authored** profile (`PostProcessResolver.authored(...)`).
3. **Quality cap** (Q1): the preset only switches expensive effects off and sets SSR steps. It never changes a value.

   | Quality | SSAO | Bloom | FXAA | Tonemapping / gamma | `ssrSteps` |
   |---|---|---|---|---|---|
   | LOW | off | off | off | as authored | 0 |
   | MEDIUM | off | as authored | as authored | as authored | 16 |
   | HIGH / ULTRA | as authored | as authored | as authored | as authored | 32 |

   The cap only switches effects off, never on. ULTRA's old bloom/SSAO bumps are gone.

`PostProcessQualityPreset.apply(quality, settings)` stays as a deprecated shim that only sets
`PostProcessConfig.shared.quality`, so `GameMain` keeps working until its owner moves to the config. The water pass
reads `config.ssrSteps`, so the SSR quality applies from the first frame.

### 4.1 Render graph stage toggles edit the saved profile (Q3)

The post-processing pass's stages (EDT-54) show and set the **authored** `*_ENABLED` value of the scene the pass last
rendered:

- `isStageEnabled` = the authored enable flag (steps 1+2), so the box shows what is saved even when the quality cap
  hides the effect.
- `setStageEnabled` writes where the value comes from: the scene's `PostProcessComponent.values` when that scene
  overrides the param, otherwise `config.projectDefaults`. Same rule as the panel (§5.1).

`SetRenderPassEnabledCommand` already has an `undo`. Because these toggles now change saved data, it has to become
an undoable `Command` for stage toggles, and come off the `UndoCoverageGuardTest` execute-only list (EDT). The Render
Graph help article's step 4 says the stage toggles are session-only and needs updating (EDT).

## 5. Editing and undo

### 5.1 Post-Processing window (Q4)

A dockable window (`window.post_process`, EDT-51 standard: icon, `beginWindow`, header with `?`, help articles in
English and French). REN writes it, skate-editor reviews it and registers it in `WindowRegistry` (EDT).

```
 Post-Processing                                 [Project defaults] [This scene]
 Quality: High  —  effects the quality turns off are marked
 ▼ SSAO
     [ ] Enabled                       (Disabled by quality: Medium)
     [ ] Radius     [====|-----] 1.50
 ▼ Bloom
     [x] [x] Enabled                    ← scene scope: first box = override, then the value
     [x] [==|------] Intensity 0.30
     [ ] [====|----] Threshold 1.00     ← not overridden: greyed, shows the project value
 ...                                     [Reset to defaults]  [Remove scene override]
```

- **Project defaults** scope edits `PostProcessConfig.shared.projectDefaults`.
- **This scene** scope edits the current scene's `PostProcessComponent`. Without one, the tab shows an **Add scene
  override** button (an undoable command adds the component). Each row has an override box; rows without an override
  are greyed and show the project value.
- Values update the viewport live while a slider moves. One undo step is recorded when the gesture ends
  (`PostProcessEditGesture`, pure and tested), not one per frame.
- Every label, tooltip and button uses `editor/render` keys (EN + FR); stable IDs; `strings.tipped(...)`.

### 5.2 Inspector

`PostProcessComponent` has a dedicated inspector (`editor/imgui/components/PostProcessComponent.kt`) drawing the same
rows as the window's scene scope. It writes the component directly and the shared `InspectorEditTracker` turns each
gesture into an undoable `EditComponentFieldsCommand`. It needs the dispatcher entry in
`editor/imgui/components/Component.kt` (EDT).

### 5.3 Commands, events, handler

- `SetPostProcessDefaultsCommand(config, before, after)`: sets the project defaults; undo restores them.
- `SetScenePostProcessCommand(scene, before: PostProcessOverrides?, after: PostProcessOverrides?)`: sets the scene's
  override state. `null` means no component, so it also adds the component (Add scene override) and removes it
  (Remove scene override), with undo.
- The window publishes `PostProcessAction.SetDefaults` / `SetScene` events. `PostProcessActionHandler` runs them
  through `UndoRedoManager.executeCommand` (UI mutation pipeline). The handler is created in `EditorActionHandler`
  (EDT).
- `command.SetPostProcessDefaultsCommand` / `command.SetScenePostProcessCommand` keys for Command History.

## 6. Runtime wiring

- **Editor**: project load → `PostProcessConfig.shared.projectDefaults = project.postProcess`; a defaults listener
  writes changes back to `project.postProcess` and marks the project dirty. `GraphicsSettings.applyToEngine` sets
  `PostProcessConfig.shared.quality = postProcessQuality`, which fixes the editor gap in §1 (EDT).
- **Play**: same config; the scene component is saved with the scene, so it survives the Play snapshot/restore.
- **Exported game**: `GameMain` sets `projectDefaults` from the packed project. The quality cap already works through
  the deprecated shim.
- **Vulkan**: unchanged; the VK post pass reads the same resolved `PostProcessSettings`.
- **Serialization**: `PostProcessComponent` must be registered as a `Component` subclass in `Serializer` (AST);
  until then a scene with the component cannot be saved. Optional: a `ComponentType` entry so it also shows in Add
  Component (ECS); the window's Add scene override button covers adding it without one.

## 7. Tests (unit, no GL)

- `PostProcessParamTest` / `PostProcessProfileTest`: defaults equal the old settings defaults; get/with per param;
  `clamped()`; JSON round trip; JSON without some fields loads with defaults.
- `PostProcessResolverTest`: defaults only; per-field override replaces only that field; disabled component is
  ignored; the cap table; the cap never turns effects on; tonemapping/gamma never capped; `ssrSteps` per quality.
- `PostProcessComponentTest`: JSON round trip; `setOverride` seeds from the project; `write` target rule (§4.1).
- `PostProcessConfigTest`: listeners fire on change only.
- `PostProcessPassTest` / `RenderGraphInfoTest`: stage toggles write the project or the scene; `isStageEnabled` shows
  the authored value; graph version changes after a config edit.
- `SetPostProcessDefaultsCommandTest` / `SetScenePostProcessCommandTest`: execute/undo/redo, add/remove component.
- `PostProcessEditGestureTest`: one commit per gesture, none for a no-op gesture.
- `PostProcessActionHandlerTest`: events run as undoable commands.

## 8. Task breakdown

| # | Slice | Owner |
|---|---|---|
| 1 | `PostProcessParam`, `PostProcessProfile`, clamps, tests | REN |
| 2 | `PostProcessConfig`, `PostProcessQualityCap`, `PostProcessResolver`; pass resolves each frame; stage toggles edit the saved profile; tests | REN |
| 3 | `PostProcessComponent` + tests | REN |
| 3b | Register `PostProcessComponent` in `Serializer` | AST |
| 4 | `Project.postProcess`, load/listener wiring, `GraphicsSettings.applyToEngine` quality, `GameMain` defaults | EDT (`GameMain`: its owner) |
| 5 | Commands, events, handler, string keys, tests | REN |
| 5b | Create the handler in `EditorActionHandler`; `SetRenderPassEnabledCommand` undoable + guard list; Render Graph help step 4 | EDT |
| 6 | Post-Processing window + inspector + help articles | REN (EDT reviews) |
| 6b | Register the window in `WindowRegistry`; inspector dispatcher entry + `CUSTOM_INSPECTORS` in `editor/imgui/components/Component.kt` | EDT |

**Done by REN in EDT files, for skate-editor review** (rows 5b/6b): the guard tests make a new window impossible to land
alone (a window needs a help article, an article needs a registered window, a registered window needs a View > Windows
category, a category needs a dock zone and a tool-window button). So the REN commit adds one entry each to
`WindowRegistry`, `WindowCategory` (SCENE), `DefaultDockLayout` (RIGHT, next to Properties), `ToolWindowShortcuts`
(no default key), the expected RIGHT_TOP lists in `ToolWindowBarsTest`, the handler in `EditorActionHandler`, and the
inspector dispatcher + `CUSTOM_INSPECTORS` in `editor/imgui/components/Component.kt`. Still open for EDT: row 4, the
undoable `SetRenderPassEnabledCommand` and the Render Graph help step 4. For AST: row 3b.

## 9. Decisions (human, 2026-11-28)

1. **Quality preset role: (a).** The preset only switches expensive effects off and sets SSR steps; it never
   changes authored values.
2. **Override granularity: (b), per field.** One override box per value, like Unity volumes.
3. **Render graph stage toggles: (b).** They edit the saved profile (project or scene scope) through undoable
   commands.
4. **Panel location: (a).** A dockable Post-Processing window, plus the scene component in the Inspector.
