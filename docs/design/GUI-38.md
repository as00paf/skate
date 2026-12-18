# GUI-38: Screen aspect ratio handled properly (game UI, viewport, editor)

Status: **approved** by the lead with the human's answers (2026-12-17); see *Decisions*. Done when its slices are
done and the feature is in the Feature Showcase (rule 9). GUI-38 stays open until the filed slices are done.

## Audit (master, 2026-12-17)

| Area | Today | Problem |
|---|---|---|
| UI canvas scale (`UiCanvasScaler`, `UiLayoutSystem`) | `SCALE_WITH_SCREEN` from a 1920x1080 reference, log blend of width/height by `match` (0.5) | No "fit the reference" mode: at 9:16 (portrait phone) and 32:9 a 0.5 blend lets a reference-sized panel overflow one axis. Authors must hand-tune `match` per ratio. |
| UI on ultrawide | Root rect = the whole framebuffer | A HUD anchored to the corners drifts to the far edges of a 32:9 screen; there is no way to keep it inside a centred 16:9..21:9 area. |
| Safe area (notches, rounded corners, system bars) | Android captures it (`AndroidPlatformHost.safeArea`, `PlayerActivity`) | Never reaches the engine: UI anchored to a corner sits under the cutout. |
| `CONSTANT_PHYSICAL` | `UiLayoutSystem(dpiScale = { 1f })` default; `Engine.kt:536` passes no DPI | The mode behaves like `CONSTANT_PIXEL` on HiDPI. |
| Perspective camera (`CameraManager.calculateProjection`) | Fixed **vertical** FOV ("Hor+") | Good for wide screens; on a portrait phone the horizontal FOV collapses (45 deg vertical at 9:16 is ~26 deg horizontal): tunnel vision, gameplay framing breaks. |
| Orthographic camera | Extent = framebuffer **pixels** x `zoom` | Resolution-dependent: a 4K window shows 4x the world of a 1080p one, and the editor viewport shows a different amount than the exported game. |
| Letterboxing | None (only `SplashRenderer` letterboxes its image) | A game that needs a fixed ratio (pixel-art, puzzle boards, a cinematic 21:9) cannot ask for one. `GameView.presentRect` is the hook but always covers the whole window. |
| Editor viewport (`ViewportRenderer`) | Framebuffer = panel size (free aspect) | No way to preview the game at 16:9, 21:9, 4:3, phone ratios or with a simulated notch; Play only ever shows the panel's own ratio. |

What already works and stays: anchors/pivots (`UiLayout`, pure and tested), the framebuffer-sized render in both
hosts (`GameView`), the camera aspect update on resize (`Renderer.resize`), `MapTransform`'s own letterboxing.

## Design

Default behaviour stays **adaptive** (render at the window's ratio, UI adapts). Letterboxing is opt-in per project.

### 1. UI canvas (GUI, `engine/ui/**`, pure and unit-tested)

- `UiScreenSize` gains `safe: UiInsets` (screen pixels, default zero).
- `UICanvasComponent` new fields (serialized, defaults keep today's layout for existing scenes):
  - `screenMatch: UiScreenMatch = BLEND` with `BLEND` (today: log blend by `match`), `EXPAND` (scale = min of the
    width and height ratios: the reference rect always fits, extra space goes to one axis) and `SHRINK` (max: the
    reference rect always covers, never empty bands).
  - `useSafeArea: Boolean = true`: the root rect is inset by the safe area (converted to canvas units). A full-screen
    background image opts out by sitting on a canvas with `useSafeArea = false` (or anchored outside the root, see
    below).
  - `maxAspect: Float = 0f` (0 = off) and `minAspect: Float = 0f`: the root rect is clamped to that ratio and
    centred, so a HUD stays inside a 21:9 area on 32:9, or inside 4:3 on a tall phone.
- `UiCanvasScaler.rootRect(screen, safe, scale, minAspect, maxAspect)`: one pure function for the root rect; the
  layout pass already takes a root rect, so children resolve unchanged. Pointer mapping already goes through the
  resolved rects, so hit-testing follows (unit-tested).
- `UiLayoutSystem` takes the safe area and the real DPI scale from its `screen` source (fixes `CONSTANT_PHYSICAL`).

### 2. Camera (ECS owns `ecs/components/CameraComponent.kt` and `ecs/systems/CameraManager.kt`)

- `CameraComponent.fovAxis: FovAxis = VERTICAL` with `VERTICAL` (today, Hor+), `HORIZONTAL` (fixed horizontal FOV)
  and `FIT` (keeps at least the FOV the camera has at `referenceAspect`, 16:9 by default, on **both** axes: Hor+ on
  wide screens, Vert+ on portrait ones). Pure helper `CameraFov.verticalFov(fov, axis, aspect, referenceAspect)`,
  unit-tested; `ShadowPass`/`Cascades` already read the camera's aspect and resulting projection.
- Orthographic: `orthoSize` (half the visible height in metres, default derived so today's 1080p framing is
  unchanged) replaces the pixel-based extent; `zoom` keeps scaling it. Same `fovAxis` logic for ortho (`FIT` keeps
  the reference width visible on portrait).

### 3. Optional letterbox (project setting)

- Project setting `display.aspectMode`: `ADAPTIVE` (default) or `FIXED` with `display.fixedAspect` (e.g. 16:9) and
  a bar colour. With `FIXED` the game renders into the largest centred rect of that ratio (`GameView.presentRect`
  computes it, pure), bars are cleared to the colour, and the UI screen size, the camera aspect and the mouse
  mapping (`mouseListener.setTargetSize` + offset) use that rect.
- Exported via `game.settings.json` like the other window settings; CLI/MCP op `project.setDisplayAspect`
  (rule 15).

### 4. Editor viewport (EDT)

- Aspect dropdown in the viewport toolbar: Free (today), 16:9, 16:10, 21:9, 32:9, 4:3, 9:16, 9:19.5 (phone), plus
  "Simulate safe area" (a 44 px notch inset on the long edge for the phone presets). With a preset the framebuffer
  is the largest rect of that ratio in the panel, drawn centred with bars; `UiViewportPick`, `UiRectGizmo` and the
  Play input mapping use the image rect (they already read `imageScreenPos/Size`). Persisted in the editor layout,
  not the project. The project's `FIXED` aspect is the dropdown's default when set.
- CLI/MCP: `viewport.setAspectPreview` so headless captures can render the ratios (rule 15).

### 5. Feature Showcase (SMP, rule 9)

A "Screen ratios" station: a HUD with four corner-anchored widgets on a `useSafeArea` canvas with `maxAspect = 21/9`,
a centred panel on an `EXPAND` canvas, and a `FIT` camera framing a marked board; the station's sign tells the
tester to cycle the editor's aspect presets (or resize the game window) and check that the corners stay on screen,
clear of the notch, and the board stays framed.

## Slices (each ≤50 files, ≤2 domains)

| Slice | Owner | Content | Tests |
|---|---|---|---|
| GUI-38a | GUI | §1: `UiScreenMatch`, safe area, min/max aspect root rect, DPI wiring through `UiScreenSize`; inspector fields come from the component; `Engine.kt` passes DPI + insets from `Engine.uiDisplay` (approved in GUI under rule 1) | `UiCanvasScalerTest`, `UiLayoutRootRectTest`, `UiSafeAreaHitTest` |
| GUI-38b = **ECS-60** | ECS (+REN review) | §2: `fovAxis`, `referenceAspect`, `orthoSize`, `CameraFov` helper; editor frustum gizmo reads the same helper | `CameraFovTest` (Hor+/Vert+/FIT at 9:16, 16:9, 32:9; ortho at two resolutions gives the same world extent) |
| GUI-38c = **TLG-141** | TLG + REN | §3: project setting, `GameView.presentRect` letterbox rect, bar clear, mouse offset, export, CLI op | `GameViewTest` letterbox rects, settings round trip, op test |
| GUI-38d = **AND-35** | AND | Android host writes `safeArea` into `Engine.uiDisplay.safeArea` (`UiInsets`, pixels) | host unit test |
| GUI-38e = **EDT-208** | EDT (+CLI) | §4: viewport aspect dropdown, safe-area simulation, pick/gizmo mapping, CLI/MCP op | layout math test for the image rect, op test |
| GUI-38f = **SMP-25** | SMP | §5: showcase station, `docs/testing/GUI-38.md` | headless showcase load test asserting the station's corners stay inside the root rect at 9:19.5 and 32:9 |

GUI-38a lands first (the others only consume its `UiInsets`/root rect); b, c, d can run in parallel after it; e
after c (it reuses the letterbox rect helper); f last.

## Decisions (human, via the lead, 2026-12-17)

1. Canvases the editor creates (Create menu, Add Component, the auto-added canvas) use **`EXPAND`**; the component
   default stays `BLEND`, so existing scenes keep their layout.
2. **Adaptive by default, with an optional per-project `FIXED` letterbox** (TLG-141).
3. New cameras use **`FIT` at 16:9** (ECS-60).
4. **`maxAspect` off** by default for new canvases.
5. The `Engine.kt` wiring (DPI scale + safe-area insets into `UiLayoutSystem`) is done in GUI-38a under rule 1.

### Implementation notes (GUI-38a)

- The scale is computed against the root **area** (screen minus safe area, then aspect-bounded), not the whole
  screen, so `EXPAND` keeps a reference-sized panel clear of the notch too. With no insets and no bounds the area is
  the whole screen, so existing canvases resolve exactly as before.
- Hosts write `Engine.uiDisplay` (`safeArea`, `dpiScale`; volatile, any thread). Desktop leaves the safe area at
  zero; the editor viewport (EDT-208) and the game window (TLG-141) set `dpiScale`, Android (AND-35) sets both.
- `UICanvasComponent.rootRect` (canvas units) is what the editor's `UiEditing.parentRect` returns for a canvas's
  direct children, so the rect gizmo edits against the same area the layout uses.

## Questions for the human (answered above)

1. **Default `screenMatch` for canvases the editor creates from now on** (existing scenes keep `BLEND`):
   **`EXPAND` (recommended**: a reference-sized panel always fits, on any ratio, with no tuning) or keep `BLEND 0.5`.
2. **Letterboxing:** **adaptive by default with an optional per-project `FIXED` ratio (recommended)**, or
   adaptive only (no letterbox support at all).
3. **Default `fovAxis` for new cameras:** **`FIT` at 16:9 (recommended**: unchanged on 16:9 and wider, no tunnel
   vision on phones), or keep `VERTICAL` everywhere and let games opt in.
4. **Default `maxAspect` for new canvases:** **off (recommended**, authors opt in per HUD), or 21:9 so HUDs never
   spread across a 32:9 screen.

## Out of scope

Split-screen viewports (a separate feature), per-monitor DPI changes mid-run on desktop beyond what
`UiLayoutSystem`'s signature already re-resolves, and rotating between portrait and landscape at runtime (the
Android player is `sensorLandscape`; a portrait game is a separate AND task).
