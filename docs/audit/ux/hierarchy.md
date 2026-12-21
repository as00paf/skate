# UX review: Scene Hierarchy

- **Window:** Scene Hierarchy (`window.hierarchy`), docked left at the default layout.
- **Date:** 2026-12-18. **Reviewer:** skate-ux-reviewer (EDT-223, first batch).
- **Project:** Feature Showcase sample, a copy of `skate-scratch-smp12/FeatureShowcase` in `build/ux/FeatureShowcase`
  (worktree `agents/ux-reviewer` at master `16200f18e`).
- **Runs:** `tools/herdr/build.sh run editor --project build/ux/FeatureShowcase --script docs/audit/ux/scripts/hierarchy.jsonl --seconds 56 --shot ...`
  - `20261218-145216-ux-reviewer-a708` (first version, `done 20/20`; its delete step left the confirmation open),
  - `20261218-145701-ux-reviewer-26cb` (delete confirmed; `failed at 21/24`: Ctrl+Z did not restore Sun, EDT-225),
  - `20261218-151708-ux-reviewer-7166` (the committed script, `done 23/23`).
- **Shots read** (all 1920x1140): a708 `shot-12s` (default view, nothing selected), `shot-16s` (Sun selected),
  `shot-20s` (row menu on Sun), `shot-24s` (after Collapse All), `shot-28s` (Camera hidden), `shot-32s` (Camera
  locked, plus a 4x zoom of the eye/lock column), `shot-36s`/`shot-40s` (delete confirmation); 26cb `shot-36s` (Sun
  deleted); 7166 `shot-50s` (hierarchy maximized).
- **Not reached by the script** (not reported to `UiProbe`, see "Driver gaps"): the search field, the `+`, reveal and
  link buttons, rows below the fold, renaming (F2 / double-click), drag-and-drop reparenting, multi-select.
- **Checklist:** `nielsen-usability-heuristics` (H1-H10) and `docs/design/EDT-195.md` §3 (P1-P5). Skipped as already
  ranked or filed: F1 framing (EDT-210), F5 play-mode tint (EDT-212), F11 truncation (EDT-221), F12 automation
  (EDT-209), Ctrl+Z from scripts (EDT-225).

## Findings

| # | Heuristic | Finding | Seen (shot / step) | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| U1 | H6, H8 | A row shows only a name: nothing says whether `Sun`, `Floor`, `[Lights] PointRed` or `[Shadows] Caster` is a light, a mesh, a camera, a UI canvas or an empty. The user selects each row and reads the Properties window to find out. | a708 shot-12s, 7166 shot-50s | Every scene, every hunt for an object; the showcase has about 260 rows (the scrollbar thumb is ~1/7.5 of the track). | A small type icon before the name, from the object's main component (light, camera, mesh, canvas, audio, empty, prefab instance), reusing the Add Component category icons. | minor |
| U2 | H1, H4 | A hidden or locked object looks like every other row: only its 16 px button changes, the name is not dimmed. The two buttons use opposite emphasis: hiding dims the eye, locking brightens the padlock. | a708 shot-28s, shot-32s (zoom) | Each hidden/locked object; the row menu's tooltip says hiding applies "in the viewport and game", so a helper hidden to declutter ships hidden and is easy to miss in a long list. | Dim the name of a hidden row (and its children), tint the name of a locked row; one emphasis rule for both buttons (the non-default state is the bright one). | minor |
| U3 | H2, H10 | The eye's tooltip is "Toggle visibility", the padlock's "Toggle lock": neither says what hiding does (the game too, and the scene becomes dirty: the tab shows `•` after the click) nor the shortcut (V, L), while the row menu's items do. | a708 shot-24s, shot-28s (tooltip; dirty dot on the scene tab), shot-32s | First uses of the row buttons; the user cannot tell an editor-only hide from a saved one. | Use the menu items' texts on the buttons: "Hide in the viewport and the game (V)", "Lock: cannot be picked or moved in the viewport (L)", by state (Show / Unlock). | minor |
| U4 | H2, H1 | The row menu says "Lock/Unlock" and "Visible/Hidden": both states in one label, only the small icon changes with the object's state. | a708 shot-20s | Each use of the menu; the user reads the label to know what a click does. | "Lock" or "Unlock", "Hide" or "Show", by state (EN and FR keys). | polish |
| U5 | H8 | The row menu offers "Flatten Terrain Under" on `Sun`, a directional light: it appears for every non-terrain object once the scene has a terrain (`SceneHierarchyWindow.kt:484`). It also has the only icon-less entry, "UI". | a708 shot-20s | Every right-click in a scene with a terrain: 15 entries where 13 apply. | Show Flatten Terrain Under only for objects with a mesh or collider footprint; give "UI" its icon like the other entries. | polish |
| U6 | H4, H7 | Deleting one object asks "Delete objects" (plural title) in a modal whose own text says "You can undo this with Ctrl+Z". Every delete costs a confirmation even though it is undoable. | a708 shot-36s, 26cb shot-36s | Every delete. | Title "Delete object" for one; consider asking only when children or several objects go, and otherwise deleting at once with an "Undo" hint in the status bar. | polish |
| U7 | H8 | Maximized, the eye and padlock move to the far right edge, ~1700 px from the names, and the extra width shows nothing new. The window's corner buttons (maximize, ?) are squeezed together at the top right. | 7166 shot-50s | Each maximize; the eye cannot follow a row from its name to its buttons. | Keep the buttons next to the name column (fixed name column width, or right-align at a capped width); give the corner buttons the same spacing as when docked. | polish |
| U8 | P1, H8 (sample) | The Feature Showcase scene, the sample a new user opens first, is one flat list: its areas are faked with name prefixes (`[Lights] Sphere`, `[Shadows] Caster`) instead of children of `[Lights] Area`, so Collapse All changes nothing and the list is ~260 rows. It teaches the opposite of what the hierarchy is for. | a708 shot-20s vs shot-24s (identical list), 7166 shot-50s | Every time the sample is opened. | (SMP) Parent each demo object under its area object, so the list folds to ~30 rows; keep the names (check the `--track` names used by the showcase run scripts). | minor |

## Not a finding

- H1 System status: selecting a row highlights it at once and Properties follows (a708 shot-16s); toggling the eye or
  lock marks the scene dirty (`•` on the tab); the maximized window says so in the status bar with a Restore button.
- H3 User control: the row menu, the delete modal (Cancel, ×) and the maximize/restore all have an exit. Undo by key:
  verify by hand (scripts cannot send Ctrl+Z, EDT-225).
- H5 Error prevention: Delete asks first and says it can be undone (see U6 for the cost).
- H7 Flexibility: every row-menu entry shows its shortcut (F2, Ctrl+D, F, L, V, Ctrl+C/X, Del).
- H9 Error recovery: no error state reached.
- H10 Help: the window has a `?` button in its header (not opened).
- P4 Keep the look: no finding needs a theme or layout change.
- Verify: `+` creates an Empty only (`CreateEmpty`, tooltip "Add new GameObject"); the full Create menu (lights,
  primitives, UI) opens on a right-click in empty space, and a long list leaves no empty space at the default size
  (shot-12s: rows reach the bottom). If so, `+` should open the Create menu.
- Verify: the tooltip "Add new GameObject" says "GameObject" where the rest of the window says "object" (H2).
- Verify: "Create Empty Child" is a submenu (arrow, shot-20s) although its name already says what it creates.
- Verify (driver): in run a708, step 14 was a left click on `Sun` (no right-click), yet step 15 found and clicked the
  row menu's Delete. Either a left click opened the menu or the probe matched a stale item.

## Driver gaps (EDT-205 / EDT-209, reported, not fixed)

- Rows outside the visible part of the list are not reported, and scripts cannot scroll: `window.hierarchy/[Vehicle] Car`
  was "not found" (job `20261218-150041-ux-reviewer-2590`) although it is in the scene.
- The search field, `+`, reveal and link buttons are not reported (raw `ImGui` calls, or `tippedWith` which reports
  nothing).
- A click on an item covered by an open modal reports `ok` and does nothing (a708 step 19, maximize under the delete
  modal).

## Candidate EDT tasks

1. **Hierarchy rows show type and state** (U1, U2, U3). Do: a type icon before each row's name from its main
   component; dim hidden rows' names, tint locked ones; eye/lock tooltips say what they do, by state, with the
   shortcut. Done when: a run-lane shot of the Feature Showcase hierarchy shows a light, a camera and a mesh with
   different icons, and a hidden row dimmed; EN and FR strings.
2. **Hierarchy row menu and delete polish** (U4, U5, U6, U7). Do: state-specific Lock/Unlock and Hide/Show labels;
   Flatten Terrain Under only for objects with a footprint; icon on "UI"; singular delete title; eye/lock column next
   to the names when maximized. Done when: shots of the row menu on a light (no Flatten) and of the maximized
   hierarchy.
3. **(SMP) Feature Showcase demo objects under their area** (U8). Do: parent each demo object under its
   `[Area] Area` object. Done when: Collapse All folds the showcase hierarchy to about 30 rows and the showcase run
   still tracks its objects.
4. **UI-script driver: hierarchy reach** (driver gaps). Do: report the hierarchy search field and header buttons;
   scroll a row into view before a step on it; fail a click whose item is under a modal. Done when: a script searches
   the hierarchy, selects a row below the fold, and a click under a modal fails the step.
