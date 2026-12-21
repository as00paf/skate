# UX review: Animator

- **Window:** Animator (`window.animator`, bottom dock tab; View › Windows › Animator), plus the Animator component in Properties.
- **Date:** 2026-12-20. **Project:** Feature Showcase (`skate-scratch-smp12/FeatureShowcase`), master `ebe24a3b4`.
- **Runs:** `20261220-140220-ux-reviewer-feb6` (open, maximize), `20261220-140630-ux-reviewer-3815` (combo step failed), `20261220-140750-ux-reviewer-d77c` (component open). Script: `docs/audit/ux/scripts/animator.jsonl`.
- **Shots read** (under `~/.skate-builder/jobs/`): `20261220-140220-ux-reviewer-feb6/shot-12s.png`, `shot-22s.png`, `shot-32s.png`; `20261220-140750-ux-reviewer-d77c/shot-26s.png`.
- **Not reviewed:** the state graph canvas, state and transition inspectors: no controller could be opened (A6). F14 / EDT-217 (guided setup) covers the component's empty-state card; not repeated.

## Findings

| # | Heuristic | Finding | Seen | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| A1 | H1, P3 | With `[Animation] Character` selected (it has an Animator and plays "walking"), the Animator window still says "Choose a controller" and shows only the empty-state text. It does not follow the selection, and does not say that this object's Animator has Controller "None". | feb6 shot-12s (window + Properties) | Every time the window is opened from an object: the user cannot tell whether the object has no controller or the window is broken. | When an object with an Animator is selected, show its controller (or "This Animator has no controller: New / pick one"), with Edit/New acting on that object. | major |
| A2 | H4, H8 | The empty state offers "+ New" in the toolbar and a second "New" button in the body, doing the same thing. | feb6 shot-22s | Each visit; two buttons look like two actions. | One action: keep the body button in the card, drop the toolbar duplicate while empty. | polish |
| A3 | H4 | The toolbar reads "Choose a controller ▼ Controller": the combo's text repeats the label that trails it. The same label-after-control pattern is in Properties (`None ▼ Controller  Edit  Refresh`). | feb6 shot-22s; d77c shot-26s | Each use; "Controller" reads as a button. | Label left, combo right (as the property rows), empty text "None". | polish |
| A4 | H2, P1 | The empty state is one ~230-character line of grey monospace text across the whole (maximized) window: no card, no docs link, no list of the project's existing controllers. | feb6 shot-22s | First use; a newcomer gets a paragraph, not a next step. | The shared empty-state card (EDT-195g): title, two short lines, a primary "New controller" button, the project's controllers as a list. | minor |
| A5 | H6 | Properties › Animator shows "Controller: None  Edit  Refresh" with Edit enabled while there is no controller, and an unexplained "Refresh". | d77c shot-26s | Each time the component is opened. Verify: what Edit does with no controller. | Disable Edit with a tooltip on None; tooltip or drop Refresh. | minor |
| A6 | H7 (driver) | The controller combo and the component's section headers are raw ImGui: step 6 failed (`not found after 120 frames; seen: btn.animator_window.new, btn.window.maximize`). The graph cannot be reached by a script. | 3815 log, step 6/7 | Blocks reviewing the graph, inspectors and transitions. | Route the window's combo and the component's controller combo through `MImGui.comboItem` / `row` so UiProbe reports them. | minor (tooling) |

## Not a finding

- H1: the tab, maximize (status bar "Animator maximized / Restore") and the header help "?" are there and work (steps 4-6 ok).
- H3: maximize/restore and close are present; nothing runs without a click.
- H5, H9: nothing destructive or erroring reached; not reviewed.
- H10: the header "?" exists; the empty text says where to start (A4 is about its form).
- Properties › Animator: "Preview only, not saved" under Play/Reset says the preview does not change the scene (good).
- P4: theme and fonts as everywhere; no finding.

## Candidate EDT tasks

1. **Animator window follows the selected object** (A1, A5). Do: show the selected Animator's controller or a "no controller" card with New / pick; Edit disabled with a tooltip on None. Done when: a shot with an Animator object selected shows its controller or the card, never the generic "Choose a controller" text.
2. **Animator empty state and toolbar** (A2, A3, A4). Do: one New, label-left controller combo, the empty-state card with the project's controllers listed. Done when: a shot of the empty window has one New and the card.
3. **UiProbe coverage for the Animator window and component** (A6). Do: report the controller combos and component section headers. Done when: `animator.jsonl` can pick a controller and the graph appears in a shot (then the graph canvas gets its own review).
