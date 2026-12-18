# UX review: Placement

- **Window:** Placement (`window.placement`, EDT-214: Array, Drop to Surface, Align Along Path), opened from View >
  Windows > Scene; it docks as a tab next to Properties in the right column.
- **Date:** 2026-12-18. **Reviewer:** skate-ux-reviewer (EDT-223, second batch).
- **Project:** Feature Showcase sample, a fresh copy of `skate-scratch-smp12/FeatureShowcase` in `build/ux/FS-b2`.
- **Script:** `docs/audit/ux/scripts/placement.jsonl`. The script starts ~6 s after the window opens.
- **Run:** `20261218-153613-ux-reviewer-685c` (`failed at 26/27`: its last step, maximize Placement, found no
  `btn.window.maximize`, see "Driver gaps"; that step is removed from the committed script, every step before it
  passed).
- **Shots read** (1920x1140, in `~/.skate-builder/jobs/20261218-153613-ux-reviewer-685c/`): `shot-13s` (opened, nothing
  selected, plus a 2x zoom of the header), `shot-17s` (one object selected), `shot-21s` (Copies 3, Offset Y 3, Make
  Array tooltip), `shot-27s` (after Make Array: 4 selected, copies in the Hierarchy), `shot-31s` (after Drop, its
  tooltip), `shot-35s` (Set Path tooltip), `shot-39s` (disabled Align tooltip), `shot-45s` (Copies 5000), `shot-51s`
  (after Edit > Undo). Console run `20261218-154212-ux-reviewer-0a77` `shot-19s` (the Console right after Make Array).
- **Not reached by the script:** a multi-selection in path order (Ctrl+click is not a script step), so Set Path and
  Align Along Path with a real path; Drop with nothing under the object; the viewport menu's Placement entry.
- **Checklist:** `nielsen-usability-heuristics` (H1-H10) and `docs/design/EDT-195.md` §3 (P1-P5). Skipped as filed:
  the vector rows (X on the label row, Y and Z below at another indent) are the same control as the Inspector's,
  EDT-231; window corner buttons, EDT-238.

## Findings

| # | Heuristic | Finding | Seen (shot / step) | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| P1 | P1, H8 | The empty-state text is cut: it reads "Select the objects to place in the / or the viewport." The word "Hierarchy" (`placement.selection.none`) is hidden under the header's two buttons. | shot-13s (2x zoom) | The first time the window opens, which is when the user needs the hint. | Wrap the text to the space left of the header buttons, or put it on its own line below the header. | minor |
| P2 | H1 | Make Array and Drop to Surface show nothing in the window when they run: the result ("Array: made 3 copies", "Drop to surface: nothing under X, left in place") goes only to the Console, which is behind the Asset Browser in the default layout, and its default Engine tab did not show the line. Two of the three copies landed outside the view. | shot-27s (only one copy in view), console run 0a77 shot-19s | Each use; a Drop that misses would leave the object in place with only a Console line (`placement.log.drop_missed`; a miss was not run). | A result line under the button in the window (normal text for success, warning colour for "nothing under X"), from the same string keys. | minor |
| P3 | H5, H9 | Copies accepts 5000 and keeps showing it, although its tooltip says "1 to 1000" and Make Array silently makes at most 1000. | shot-45s (5000 in the field, the tooltip under it) | Rare, but the field says something the action will not do. | Clamp the field to 1-1000 when the value is entered (its `FieldRange`), so it shows what will happen. | minor |
| P4 | H6 | Placement opens as a tab over Properties, so while placing the user cannot see the selected object's Transform and goes back and forth between the two tabs. | shot-13s (Properties tab hidden behind Placement) | Each placement session: checking a position or a copy's name means switching tabs. | Open it below Properties in the right column (a split, not a tab), or next to the Hierarchy; the lead decides, since it is a default-layout change. | minor |
| P5 | H5 | There is no preview: an offset, rotation or scale step is checked only after Make Array, then undone and tried again. | shot-21s (fields set, nothing in the view), shot-27s (result) | Each array whose step is not right the first time. | Draw the copies as outlines while the mouse is over Make Array or a field changes (nothing created until the click). | polish |
| P6 | H4 | The step fields are named inconsistently: "Offset" next to "Rotation step" and "Scale step". | shot-13s | Small; "Offset" reads as an offset from the original for every copy, while it is per step (its tooltip says so). | "Offset step" (or "Move step"), EN and FR. | polish |
| P7 | H8 | The tooltips are one line up to ~1060 px wide and cover the viewport (Make Array, Drop, Set Path, Align). | shot-21s, shot-31s, shot-35s, shot-39s | Each hover. | Wrap tooltips (scene-view.md S11, one editor-wide change). | polish |

## Not a finding

- H1: the selection count follows the selection ("Selected: 1 object", "Selected: 4 objects" after the array, shot-17s,
  shot-27s); the scene tab gets its `•` after Make Array; the new copies are selected and named `(1)`..`(3)`.
- H2: every field and button has a plain-words tooltip with units (metres, degrees) and "Can be undone".
- H3: Edit > Undo after Drop puts the copies back where they were (shot-51s).
- H5: with nothing selected every action button is disabled (shot-13s); Align stays disabled until the path has 2
  points, and the text above it says how to make one (shot-39s).
- H7: the viewport's right-click menu also has Drop to Surface and Placement (code, `ViewportContextMenu`; not run).
- H10: the window has the `?` header button.
- Verify: the captured path is not drawn in the viewport, so "Path: 4 points" cannot be checked by eye; could not
  capture one by script (Ctrl+click multi-select).

## Driver gaps (EDT-205 / EDT-239, reported, not fixed)

- `window.placement/btn.window.maximize` is not reported while Placement is a tab next to Properties, although its
  header draws the button (shot-13s); the Hierarchy and the Console report theirs.
- Multi-selection in order (Ctrl+click in the Hierarchy) has no script step, so the path flow cannot be scripted.

## Candidate EDT tasks

1. **Placement feedback and limits** (P1, P2, P3, P6). Do: empty-state text not under the header buttons; a result
   line in the window after each action (warning colour for a missed drop); Copies clamped 1-1000 on entry; "Offset
   step". Done when: shots show the full empty-state text, "Made 3 copies" under Make Array, and Copies back at 1000
   after typing 5000; EN and FR.
2. **Placement does not hide Properties** (P4). Do: dock it below Properties in the right column (or the place the
   lead picks) on first open and in the default layout. Done when: a shot with Placement open shows the selected
   object's Transform at the same time.
3. **Array preview** (P5). Do: outlines of the copies while Make Array is hovered or a step field changes; nothing
   is created until the click. Done when: a shot shows the outlines before the click and none after a cancel.
4. **UI-script driver: Placement reach** (driver gaps, fold into EDT-239). Do: report corner buttons of tabbed
   windows; a ctrl+click step that adds to the selection. Done when: a script selects three objects in order, sets a
   path and aligns them.
