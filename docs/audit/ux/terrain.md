# UX review: Terrain

- **Window:** there is no Terrain window: terrain is the `Terrain` component in Properties (`window.properties`), with the sculpt tools inside it. Reviewed on `[Terrain] Hills`.
- **Date:** 2026-12-20. **Project:** Feature Showcase, master `ebe24a3b4`.
- **Runs:** `20261220-140509-ux-reviewer-caa5` (collapsed), `20261220-140853-ux-reviewer-80ef` (open), `20261220-140957-ux-reviewer-322b` (Tools step failed). Script: `docs/audit/ux/scripts/terrain.jsonl`.
- **Shots read** (under `~/.skate-builder/jobs/`): `20261220-140853-ux-reviewer-80ef/shot-22s.png`, `20261220-140509-ux-reviewer-caa5/shot-20s.png`.
- **Not reviewed:** the Recipe, Material Layers, Biomes, Climate, Terrain Asset, Tools and Stamps sections (collapsed; raw ImGui so the script cannot open them, T6) and sculpting in the viewport. Terrain help text is EDT-222 (F13): not repeated.

## Findings

| # | Heuristic | Finding | Seen | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| T1 | H6, P2 | The first screen of the component is 11 raw settings (Size, Sample Spacing, Height Scale, Chunk Quads, Source, Streaming, Seed Name, Seed Offset, Reroll Button, Cast Shadows, Collider), then a warning, then Preset; the sculpt Tools, Recipe and Stamps are collapsed headers at the bottom, the furthest thing from the eye. | 80ef shot-22s | Every terrain session: the common actions (pick a preset, sculpt) are last. | Order: Preset / Apply / Reroll Seed, then Tools, then Recipe / Layers / Biomes / Climate / Stamps; Size, Sample Spacing, Height Scale, Chunk Quads, Source, Streaming and the seed fields under "Advanced". | major |
| T2 | H2 | Terms the user must guess: "Chunk Quads", "Sample Spacing" (truncated to "Sample Spacin..."), "Height Scale (m)" next to "Size (m)", "Source: PROCEDURAL", "Streaming: ON", "Seed Name" vs "Seed Offset". EDT-222 tooltips may explain them; the labels alone do not. | 80ef shot-22s | Each time the component is opened. | Plain labels ("Tile size", "Detail", "Maximum height") with the term in the tooltip; widen the label column. | minor |
| T3 | H2, H4 | Three reroll-like controls: a "Reroll Button" row with an empty text field and "Pick object ▼", a "Reroll Seed" button, and "Seed Offset". What "Reroll Button" refers to is not stated. | 80ef shot-22s | Each visit; a reader cannot tell which does what. | Group them in a "Reroll" sub-section; rename the row "Reroll with a UI button (optional)". | minor |
| T4 | H5 | Preset "Island ▼  Apply  Reroll Seed": Apply replaces the terrain shape; the shot does not show whether it warns or says it is undoable. Verify: that they are Commands (`ApplyTerrainPresetCommand`, `RerollTerrainCommand` exist) and what the user sees after. | 80ef shot-22s | When a hand-sculpted terrain gets a preset applied. | Tooltip "replaces the current shape; Ctrl+Z undoes"; confirm only if the shape was sculpted. | polish |
| T5 | H4 | The Far Plane warning is orange text between "Collider" and "Preset", wrapped over three lines in a narrow column, with "Set 4 km" below it. It gives a fix (good) but is easy to miss mid-form. | 80ef shot-22s | When the terrain is bigger than the far plane. | Callout at the top of the component. | polish |
| T6 | H7 (driver) | The sub-section headers (Tools, Recipe, ...) are raw ImGui: step 5 `click window.properties/Tools` failed (`not found`; seen: `TerrainComponent/sizeMetres ... applyPreset, reroll`). | 322b log | The Tools section and the sculpting flow could not be reviewed. | Report the headers to UiProbe (collapsing-header helper). | minor (tooling) |

## Not a finding

- H1: fields are numeric rows with units (m); the far plane warning names the number it wants.
- H3: Apply / Reroll are buttons; nothing runs on selection.
- H9: no error state reached.
- H10: property-row tooltips exist (EDT-222 adds the terrain recipe's).
- Component headers mix display names ("Terrain", "Mesh Renderer") and class names ("SkeletonComponent", "PostProcessComponent"): check EDT-195 §2 before reporting.
- P4: no finding.

## Candidate EDT tasks

1. **Terrain component: preset and tools first, raw fields under Advanced** (T1, T5). Do: reorder the component, group Size / Sample Spacing / Height Scale / Chunk Quads / Source / Streaming / seeds under "Advanced", move the far plane warning to the top. Done when: a shot of the component at the default Properties size shows Preset and Tools without scrolling.
2. **Terrain labels and reroll grouping** (T2, T3, T4). Do: plain labels with the term in the tooltip, a "Reroll" sub-section, undo note on Apply. Done when: no truncated label in the shot; one Reroll group.
3. **UiProbe reports collapsing headers** (T6). Do: report collapsing-header items so scripts open component sub-sections. Done when: `terrain.jsonl` opens Tools and the next review covers the sculpt tools.
