# UX review: Inspector (Properties)

- **Window:** Properties (`window.properties`), docked right at the default layout (~330 px wide).
- **Date:** 2026-12-18. **Reviewer:** skate-ux-reviewer (EDT-223, first batch).
- **Project:** Feature Showcase sample, a copy of `skate-scratch-smp12/FeatureShowcase` in `build/ux/FeatureShowcase`
  (worktree `agents/ux-reviewer` at master `16200f18e`).
- **Runs:** `tools/herdr/build.sh run editor --project build/ux/FeatureShowcase --script docs/audit/ux/scripts/inspector.jsonl --seconds 58 --shot 12 ... --shot 50`
  - `20261218-150041-ux-reviewer-2590` (Sun with its light open; `failed at 6/19`, `[Vehicle] Car` is below the fold),
  - `20261218-150427-ux-reviewer-f1c5` (`failed at 8/19`: Properties' maximize button is not reported),
  - `20261218-150736-ux-reviewer-0406` (Transform open, "abc" typed; `failed at 15/17`: no component menu),
  - `20261218-150957-ux-reviewer-8aba` (the committed script, `done 17/17`).
- **Shots read:** hierarchy job a708 `shot-12s` (nothing selected) and `shot-16s` (Sun, collapsed); 2590 `shot-16s`
  (Sun, DirectionalLightComponent open, plus a 2x crop); 0406 `shot-20s` (`[Lights] Sphere`, collapsed), `shot-24s`
  and `shot-28s` (Transform open after typing "abc" into X), `shot-32s` (after the right-click on the Transform
  header); 8aba `shot-16s` (RenderComponent and Material open), `shot-24s` (Camera), `shot-28s` (`[Shadows] Spot`).
- **Not reached:** the Add Component popup and the component search (raw `ImGui` widgets), the component context
  menu (see "Not a finding"), multi-selection, script components, the guided cards of EDT-216/EDT-217.
- **Checklist:** `nielsen-usability-heuristics` (H1-H10) and `docs/design/EDT-195.md` §3 (P1-P5). Skipped as already
  ranked or filed: F11 truncated labels (EDT-221: instances below), F14 guided setup (EDT-216, EDT-217), live tuning
  (EDT-215).

## Findings

| # | Heuristic | Finding | Seen (shot / step) | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| U1 | H2, H4, H8 | Each component shows its class name three times: the header (`DirectionalLightComponent`, `RenderComponent`, `CameraFocusComponent`, `AudioListener`), then an editable "Name" field holding the same word, then "Type: DirectionalLightComponent". The Add Component menu already shows translated names (EDT-109), so the same component has two names. | 2590 shot-16s; 8aba shot-16s, shot-24s, shot-28s | Every selection; developer words where the user expects "Directional Light", "Mesh Renderer". | Header = the translated display name the Add Component menu uses, class name in the header's tooltip; drop the Type line; show the Name field only under an Advanced fold (or only when it differs from the default). | major |
| U2 | H8, H5 | Every component body opens with chrome before its first property: Enabled + trash, Name, Type, separator (~100 px). Transform has them too: a Transform can be unticked and has a remove button. | 0406 shot-28s; 8aba shot-24s, shot-28s | Every selection; on the Camera (5 components) the chrome alone is a screen of scrolling once they are open. | Enabled checkbox and remove (or a `⋮` menu) on the header line; none on Transform. | minor |
| U3 | H4, H8 | Vector fields break onto three lines: X on the label's line, Y and Z on the lines below, starting under the label column at half width. Translation, Rotation and Scale take 9 rows; Light Direction 3. | 0406 shot-28s; 8aba shot-24s, shot-28s; 2590 shot-16s | Every selection (Transform is on every object); the three axes cannot be read as one value. | X, Y and Z on one row in the value column at the default width; wrap only below a minimum width, and then under the value column. | major |
| U4 | H6, H4 | Components are listed alphabetically, so Transform, the most edited, is always last (Camera: AudioListener, CameraComponent, CameraFocusComponent, FreeFlyCameraComponent, Transform; the Sun: DirectionalLightComponent, Transform). | a708 shot-16s; 0406 shot-20s; 8aba shot-24s | Every selection; the eye looks for position at the top. | Transform first, then the other components in the object's order or by category. | minor |
| U5 | H5 | The Sun's "Auto-Calculat..." (auto shadow bounds) is ticked, yet Ortho Left/Right/Bottom/Top/Near/Far stay editable; the shadow pass ignores them while auto is on (`ShadowPass.kt:114`). The cycle-driven colour/intensity/direction above them are correctly greyed. | 2590 shot-16s | Each sun edit; the user tunes six numbers that do nothing. | Grey the ortho fields while auto is on (the same `beginDisabled` as the cycle fields), and put the shadow internals (ortho, biases, stabilize) under an Advanced fold (P2). | minor |
| U6 | H2 | RenderComponent › Model shows a full absolute Windows path on two lines (`C:\workspace\kotlin\skate-worktrees\ux-reviewer\assets\Models\sphere.obj`), here a path outside the project. | 8aba shot-16s | Every mesh selection; the user reads a disk path instead of an asset name. | The asset's name with the Asset Browser's Engine/Project badge, the path in a tooltip. | minor |
| U7 | H4 | Three colour widgets in one window: the light's "R:255 G:242 B:204 ■", the material's Base Color "255 255 255 255 ■" (no channel letters, alpha as a 4th field) and Emissive "0.000 0.000 0.000 ■" (floats). | 2590 shot-16s; 8aba shot-16s | Each light or material edit. | One colour row everywhere: swatch + channel-lettered 0-255 values (alpha labelled A); HDR colours as colour + intensity. | polish |
| U8 | H9 | Typing "abc" into Translation X leaves -22.000 with no message, colour or shake. | 0406 shot-24s, shot-28s (step 11) | Rare; the user wonders whether the field took the value. | Flash the field red with a tooltip "Not a number" (or accept simple expressions). | polish |
| U9 | H2 | The Material block shows "Material Asset (none)" next to Save As..., Load... and **Remove Override**: with no asset there is nothing to say what the override is or what removing it does. | 8aba shot-16s | Each material edit; a new user cannot tell an inline material from an asset. | Say it in one line ("Inline material on this object: [Save as asset]"); show Remove Override only when an asset is set and overridden. | polish |

## Not a finding

- H1 System status: the selection's name shows at the top; the Day/Night-driven sun fields are greyed under the line
  "Driven by Day/Night cycle ..." with a **Disable cycle** button (2590 shot-16s): the right pattern for U5.
- H3 User control: a component's open/closed state is remembered across selections (Transform stayed open from the
  Sphere to the Camera and the Spot, 8aba).
- H6 Recognition: nothing selected shows the scene's components with a hint line (its truncation is F11 / EDT-221).
- H7 Flexibility: a component search field and `+` sit above the list (not exercised: raw widgets).
- H10 Help: the window has a `?` button in its header (not opened).
- P4 Keep the look: no finding needs a theme or layout change.
- EDT-221 instances at the default width (truncated labels, not repeated as findings): "Slope Scaled...",
  "Stabilize Pro...", "Auto-Calculat..." (sun), "Base Color F...", "Roughness Fa...", "Base Color T...",
  "Metallic Rou...", "Ambient Occl...", "Emissive Tex..." (material); the value column has room to spare.
- Verify: a right-click on a component header did not open the component menu (Reset, Copy, Paste values, Remove) in
  job 0406 step 13 (`ok`, no popup in shot-32s), while the same right-click opens the row menu in the hierarchy. A
  driver gap or a real bug; try it by hand.
- Verify: the Roughness slider's grab is drawn over its value ("0.5|00", 8aba shot-16s).

## Driver gaps (EDT-205 / EDT-209, reported, not fixed)

- Properties' corner buttons (maximize, `?`) are not reported (job f1c5: only `lbl.name`, `RenderComponent`,
  `Transform` were seen), while Hierarchy and Asset Browser report `btn.window.maximize`.
- The component search field, the `+` (Add Component) button and its popup entries are not reported.

## Candidate EDT tasks

1. **Inspector component headers: display names, header controls, Transform first** (U1, U2, U4). Do: header text =
   the translated component name used by Add Component (class name in the tooltip); Enabled and remove on the header
   line (none on Transform); drop the Name/Type rows from the body (Name under Advanced); Transform listed first.
   Done when: a shot of the Camera's Properties shows "Transform" first and translated headers with no Type line; EN
   and FR.
2. **Vector fields on one row** (U3). Do: `MImGui.drawVec3Control` lays X/Y/Z on one row in the value column at the
   default dock width, wrapping only below a minimum width. Done when: a shot at the default layout shows Translation,
   Rotation and Scale on three rows.
3. **Sun shadow settings: grey when automatic, Advanced fold** (U5). Do: ortho bounds disabled while auto bounds is
   on; ortho, biases and stabilize under an Advanced fold. Done when: a shot of the Sun shows the ortho fields greyed
   with auto on.
4. **Inspector value polish** (U6, U7, U8, U9). Do: model as asset name + badge (path in tooltip); one colour row
   format; invalid number feedback; the Material block explains an inline material and hides Remove Override when
   nothing is overridden. Done when: shots of a mesh object's Render and Material sections.
5. **UI-script driver: Properties reach** (driver gaps). Do: report Properties' corner buttons, the component search
   and `+`, and the Add Component popup entries; check the component context menu from a script. Done when: a script
   adds a component through `+` and opens the component menu.
