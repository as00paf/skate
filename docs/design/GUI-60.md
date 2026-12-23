# GUI-60: Text in the 3D world

Status: approved by the lead (2026-12-22), all four questions as recommended (*Decisions*). Slices 1 to 3 are built (*As built*). First user: the Showcase floor labels (`SMP-showcase-layout.md`, *Signage*, slice 7).

The engine already bakes a signed-distance-field (SDF) atlas per font (`SdfFont`), and 2D glyphs go through
`UiDrawList` to `UiPass`. This note adds one component, one small render pass and one shader on the same font data.

## Component

`WorldTextComponent` (`engine/render/text`, category Rendering, registered in `ComponentRegistry`; needs a `Transform`, no canvas):

| Field | Default | Meaning |
|---|---|---|
| `key`, `args` | `""`, empty | String-table key and arguments, exactly as `UITextComponent` (`UiTextArgs`, `@key` arguments) |
| `text` | `""` | Plain text, used only when `key` is empty: player names, numbers, text set by a script |
| `size` | `0.5` | Line height in metres, multiplied by the Transform's scale |
| `facing` | `TRANSFORM` | `TRANSFORM`: upright in the object's XY plane, read from +Z. `FLOOR`: the same, laid on its back, so the object's yaw turns the label. `CAMERA`: stands up and turns about world Y toward the camera |
| `color` | white | sRGB and alpha |
| `outline` | `0` | Opacity 0..1 of a black edge, for text over mixed colours |
| `alignX`, `alignY` | `0.5`, `0.5` | Where the object's origin sits in the text block, as in the UI |
| `fontPath` | null | Font asset; null is the default UI font |

`\n` starts a new line; there is no word wrap. The back face is not drawn (it would read mirrored).

## Reuse of fonts, layout and strings

- **Fonts**: the default font and the per-path cache are private to `Engine.uiRenderSystems` today. They move to one `UiFonts`
  class used by the UI and by world text, so each font is baked or loaded once. `SdfFont` exposes its glyph data.
- **Atlas texture**: world text uploads the same `SdfFontData` as its own R8 texture with mipmaps, only when a scene draws
  world text in that font (about 1.2 MB for the default Latin font). Adding mipmaps to the UI's RGBA8 texture instead
  would change every minified UI glyph and its parity images.
- **Layout**: a pure `WorldTextLayout` (lines, alignment, glyph quads in line heights, bounds) on the existing glyph metrics.
- **Strings**: `Engine.gameStrings`, looked up again only when the key, the arguments or the tables change (`StringManager.revision`),
  and laid out again only when the resolved text, font or alignment changes, so a language switch shows on the next frame. Missing keys show `!!key!!`, as in the UI.

`WorldTextSystem` (render phase, also in edit mode) resolves the text and records labels in a `WorldTextList`;
`WorldTextPass` culls, turns `CAMERA` labels and draws.

## Render graph

New `WorldTextPass`: reads and writes `SCENE_COLOR` and `SCENE_DEPTH`, between `clouds` and `water`.

- **Depth**: tested and written, with glyph padding discarded. Opaque objects hide text. Water and transparent meshes draw
  later, so they correctly tint text behind them and are hidden by text in front of them. It also appears in refraction.
- **Order**: labels go far to near among themselves. They are not merged into the transparent mesh queue, which holds model
  draws. Limit: half-transparent text hides the glass or water behind it.
- **Floor**: a polygon offset toward the camera (the state shadows already use) stops flicker on a coplanar floor. It is not
  a decal: text does not bend over uneven terrain.
- **Light**: unlit, so it reads at night; it neither casts nor receives shadows. Fog applies through `fog.glsl`, and it is
  tonemapped with the scene, so the final white follows the scene's post-processing.
- **Shader**: `world_text.glsl`, with the UI shader's `fwidth` edge, the outline, `srgbToLinear` and fog.
- **Backends**: existing RHI features only. GLES already handles R8, mipmaps, polygon offset and optional anisotropy.
  Vulkan maps the same state and `GlslToVulkan` translates the shader; it needs parity proof, not a new feature.

## Readability

Keep the distance field and add **mipmaps and anisotropic filtering**: the field keeps near text sharp, the mipmaps stop
distant shimmer, and anisotropy (4x, capped by the device) keeps floor text from blurring along the view. The chain stops
at four levels, because the 8-texel glyph padding no longer separates neighbours beyond that. Without the anisotropy
extension, a phone shows softer floor text at a distance.

Projected line height at 1080p, 45° FOV, eye 3 m above the floor (computed; a 720p phone gets two thirds):

| Distance along the floor | 5 m | 10 m | 15 m | 20 m | 40 m |
|---|---|---|---|---|---|
| Floor label, 0.8 m | 92 px | 29 px | 13 px | 8 px | 2 px |
| Standing sign, 0.5 m | 112 px | 62 px | 43 px | 32 px | 16 px |

About 12 px is the reading limit, so floor labels work inside an area and signs work between areas. Labels fade out
between 8 and 4 px of unforeshortened height and are then skipped.

## Cost: 30 labels on a phone

30 labels of 15 characters are 450 glyphs: 1,800 vertices of 44 bytes, about 80 KB streamed per frame. All visible labels of
one font share a vertex buffer and **one draw call**; the fragment cost is one texture read. Off-screen labels are culled
by bounds, and the pass is skipped when no label is visible. Nothing is allocated per frame after warm-up. Budget to
confirm on a device in slice 2: 0.2 ms CPU and 0.3 ms GPU.

## Editor, CLI/MCP and export

- **Inspector**: the fields above with EN and FR labels and tooltips, the font picker, and a preview of the resolved text that
  flags a missing key. **Create > 3D Text** makes an object with the component, in one undo step.
- **Picking**: the label's whole rectangle is the click target (thin strokes are hard to hit), drawn into the ID target
  through `PickingPass.extraPicking`, as water is. Selection shows the rectangle; Frame uses its bounds.
- **CLI/MCP**: no new operation. `component.add` and the component field operations take every registered component and run
  the editor's own commands. Slice 4 proves it through both front ends.
- **Export**: `fontPath` is an `@AssetRef`, packed and baked like a UI font; string tables and shaders already ship.

## Slices

| # | Slice | Task | Depends on |
|---|---|---|---|
| 1 | Component, registry entry, `UiFonts`, `WorldTextLayout`, `WorldTextSystem`, `WorldTextList` | GUI-60 | - |
| 2 | `WorldTextPass`, shader, R8 atlas with mipmaps, picking draw; OpenGL and GL ES | REN-143 | 1 |
| 3 | Inspector preview, Create menu, selection rectangle, Frame bounds | EDT-283 | 1, 2 |
| 4 | CLI and MCP tests: add, edit, save and reload a label; `docs/cli.md` example | CLI-60 | 1 |
| 5 | Vulkan parity view (floor, sign, glass, fog) and fixes | VK-24 | 2 |
| 6 | Showcase demo and floor labels, EN and FR | SMP-60 | 2 (floor labels also need layout slices 3-6) |

Slices 3, 4 and 5 can run in parallel after 2. The script facade (`ScriptWorldText`) is SCR-68.

## Tests and demo

- **Unit**: layout (alignment, lines, unknown glyph, bounds), key over plain text, language switch, facing matrices, culling and
  fade, sort order, no allocation when unchanged, serialization, pass order, vertex layout against the shader.
- **GPU**: text behind and in front of a cube and glass; no flicker on a coplanar floor at 5-20 m; picking returns the object;
  GL and Vulkan parity.
- **By eye**: one run-lane screenshot per demo view, and a phone run for the cost budget.
- **Showcase**: a "World text" demo in the Rendering zone with a floor label, a fixed sign, a camera-facing sign, a sign behind
  glass and an outlined label. The language button switches them all. Steps in `docs/testing/GUI-60.md`.
- **Floor labels need new short keys** (`showcase.sign.<key>`, such as "Weapons"). The layout note reuses
  `showcase.area.<key>`, but those are legend sentences of up to about 150 characters and do not fit on a 6 m pad.

## Decisions

1. Plain text is allowed beside the string key; the key wins.
2. The text is unlit.
3. `CAMERA` text turns about the vertical axis only.
4. The outline is in the first version.

## As built: slice 1

All types are in `engine/render/text`, not `engine/ui`: the editor draws every component of `engine/ui` with the UI inspector,
and world text is a scene component. The generic inspector already shows its fields, with EN and FR labels.

What slice 2 reads, each frame, after the render-phase systems ran:

- **`renderer2D.worldText`** (`WorldTextList`): `labels`, unsorted and not culled by a camera, and `glyphCount` to size the
  buffers. Hidden, disabled, empty and fully transparent texts are already left out. Do not clear it.
- **`WorldTextLabel`**: `entity`, `font`, `block`, `color` (sRGB), `outline`, `facesCamera`, and
  `modelMatrix(cameraPosition, dest)`, which also turns `CAMERA` text. Use it for the picking draw too.
- **`WorldTextBlock`**: `minX`, `minY`, `maxX`, `maxY` in line heights, for culling, the picking rectangle and Frame. One line
  height is the length of the model matrix's Y axis in metres, which the fade needs.
- **`SdfFontData`** (`label.font`): `width`, `height` and `distances` (one byte per texel, 128 on the outline) are the R8 upload;
  `spread` is the padding in texels. The same font is always the same instance, so key the textures and draws by identity.
- **`WorldTextVertices`**: `write(label, model, fade, out, offset)` fills world-space vertices; `LAYOUT` is position (vec3, 0),
  uv (vec2, 1), color (vec4, 2), outline (float, 3) and encoded entity id (float, 4), 44 bytes. The quads use
  `QuadStream.quadIndices` and wind counter-clockwise on the reading side.

An unchanged frame allocates nothing per label. `UiFonts` replaces the UI's private font cache; an atlas is uploaded as
a UI texture only when the UI draws with that font.

## As built: slice 2

- **`WorldTextPass`** draws `renderer2D.worldText` between clouds and water. `WorldTextView` culls, fades, turns and sorts;
  `WorldTextAtlases` holds one R8 texture per font (four mip levels, anisotropy 4 or the device's limit). `QuadStream`
  is the growing quad buffer, now shared with the UI renderer.
- **Order**: far to near over all fonts, in scene order at equal distance. Only consecutive texts of one font share a draw, so
  scenes that mix fonts in depth take more than one: batching never changes the picture.
- **Colour**: `srgb.glsl`, then `tone.glsl`, then `fog.glsl`, as an unlit mesh. White is therefore 231 of 255 with the ACES
  curve at exposure 1.
- **Edges**: pixels under a tenth covered are discarded, so padding writes no depth. The outline reaches 0.2 of the distance range past
  the glyph (3.2 texels at the default spread of 8), and the polygon offset is -1 slope, -16 units.
- **Picking**: `drawPicking` uses the same view, so a text too small to read cannot be clicked. Locked and `NonPickable`
  objects are skipped as elsewhere (`PickingPass.isPickable`), and only the reading side is a target.
- **Measured** on the desktop (30 labels of 15 characters, 1280 x 720): one draw, about 0.06 ms CPU and 0.05 ms GPU, on
  OpenGL and GL ES. The phone is not measured yet.

## As built: slice 3

- **Create 3D Object > 3D Text** (`create.3d.text`) runs `entity.create` with a Transform and the component, so it is one undo step.
  It starts with plain text in the editor's language, not a key.
- **`WorldTextBounds`** (`editor/gizmos`) reads the label's block: corners for the selection rectangle, and a sphere for Frame All and Focus.
  The sphere of a `CAMERA` text covers its whole turn. Focus looks at the reading side, and leans over floor text.
- **Not framed on open**: a text has no bounds until its first frame, so the view chosen when a scene opens ignores texts.
- **`@MultilineText`** marks a string field that gets a multi-line box in the inspector. `UiTextArgs.keyOf` gives the key of an `@key` argument.
