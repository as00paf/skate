# UX review: Scene view (Game Viewport, toolbar, gizmos, Play mode frame)

- **Window:** the Game Viewport (`window.game_viewport`) with its toolbar, the transform gizmos, the EDT-212 Play-mode
  frame and banners, and full screen.
- **Date:** 2026-12-18. **Reviewer:** skate-ux-reviewer (EDT-223, second batch).
- **Project:** Feature Showcase sample, a fresh copy of `skate-scratch-smp12/FeatureShowcase` in `build/ux/FS-b2`
  (worktree `agents/ux-reviewer` after merging master at the start of the batch).
- **Script:** `docs/audit/ux/scripts/scene-view.jsonl`. The script starts ~6 s after the window opens.
- **Runs:** `tools/herdr/build.sh run editor --project build/ux/FS-b2 --script docs/audit/ux/scripts/scene-view.jsonl ...`
  - `20261218-152708-ux-reviewer-c651` (first version, `failed at 35/36`: the second full-screen click found nothing,
    see "Driver gaps"),
  - `20261218-153036-ux-reviewer-4cf0` (second version, `done 36/36`, other shot times),
  - `20261218-153351-ux-reviewer-a169` (the committed script, `done 41/41`).
- **Shots read** (1920x1140, in `~/.skate-builder/jobs/<id>/`): c651 `shot-10s` (default view), `shot-18s` (rotate
  gizmo), `shot-26s` (scale, Local, Snap on; physics-debug tooltip; zoomed toolbar), `shot-34s` (translate gizmo,
  4x zoom; Game UI "selected canvas" tooltip), `shot-42s` (Playing, Pause tooltip), `shot-50s` (Paused, Resume
  tooltip), `shot-60s`/`shot-90s` (full screen); 4cf0 `shot-13s` (object focused, no tool), `shot-29s` (Snap tooltip),
  `shot-37s` (Game UI hidden), `shot-56s` (after Stop, Help tooltip), `shot-66s` (full screen after Esc); a169
  `shot-11s` (Select tooltip), `shot-46s` (Stop tooltip in Play), `shot-59s` (Edit menu after Stop), `shot-71s`.
- **Not reached by the script:** the viewport's right-click menu (no item to right-click on: it opens on the image),
  dragging a gizmo handle (the driver drags items, not 3D handles), Measure, Record input, the aspect combo, keyboard
  tool switching (EDT-225).
- **Checklist:** `nielsen-usability-heuristics` (H1-H10) and `docs/design/EDT-195.md` §3 (P1-P5). Skipped as already
  ranked or filed: F1 framing (EDT-210, done), F2 game HUD over the view (EDT-211, the Game UI button, checked below),
  F5 Play mode obvious (EDT-212, checked below), F6 gamepad overlay size (EDT-213), F11 icon-only toolbar (EDT-221),
  Ctrl+Z/keys from scripts (EDT-225), window corner buttons (EDT-238).

## Findings

| # | Heuristic | Finding | Seen (shot / step) | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| S1 | H1, P1 | When the editor opens, no tool is active: a selected object shows only its orange outline, with no gizmo, and no toolbar button is lit, not even Select. The user has to find Translate (its tooltip gives the shortcut 2) before they can move anything. | 4cf0 shot-13s (Caster selected and focused, toolbar with no lit button) | Every session, on the first move: "I selected it, why can't I move it?" | Start on Translate (or the tool used last, saved in the editor's user data); light the Select button when Select is the tool; do not toggle a tool off when its lit button is clicked again (verify: `GizmoSystem` toggles to NONE). | major |
| S2 | H1, H4 | The gizmo is drawn at the object's size and hidden by the object itself: the translate arrows' shafts are inside the box and only the tips show, the Y arrow is a 5 px green dot seen from above, and half of each rotate ring is behind the box. There are no plane handles and no centre handle. | c651 shot-18s (rotate rings cut by the box), shot-34s with a 4x zoom (translate), shot-26s (scale) | Every move, rotate or scale in the viewport; handles are hard to see and to grab, and the user falls back to typing values in the Properties window. | Draw the gizmo over the scene (no depth test, or the hidden part dimmed) at a fixed screen size (about 100 px), with XY/XZ/YZ plane handles and a centre handle for free move and uniform scale. | major |
| S3 | H3, H5 | Stop clears the undo history: its tooltip says "Stop: end Play and restore every open scene as it was before Play. Clears the undo history." (Reset's tooltip string says the same; not hovered in a run.) Every edit made before the playtest can no longer be undone after it. | a169 shot-46s (Stop tooltip in Play) | Every edit-Play-Stop loop, the main loop of building a game (F4); a wrong edit found after a playtest cannot be undone. | Keep the edit-mode undo stack across Play: put Play's state aside and restore it on Stop and Reset, so the history is still valid. If one kind of command cannot survive, drop only those and say so in the tooltip. | major |
| S4 | H4 | The tool shortcuts are 1 / 2 / 3 / 4 (Select, Translate, Rotate, Scale), while Unity, Unreal and Godot users expect Q / W / E / R. | a169 shot-11s ("Select Tool, Shortcut: 1"), c651 shot-18s ("Rotate Tool, Shortcut: 3") | Every session for anyone coming from another engine; their hands press W and nothing happens (or the camera moves). | Default to Q/W/E/R when the right mouse button is not held (WASD flying needs it held), keeping the keys rebindable; lead to confirm with the human (a default change). | minor |
| S5 | H1, H10 | Snap shows only on/off. Its tooltip, "Toggle gizmo snapping", gives neither the steps (they are in Editor Settings > Scene View: Move, Rotate and Scale step) nor a shortcut, so the user cannot tell what an object will snap to. | 4cf0 shot-29s (Snap tooltip), c651 shot-26s (Snap on) | Each time snapping is used. | Tooltip "Snap: moves 0.5 m, rotates 15°, scales 0.1 (Editor Settings > Scene View)", with the current values; a right-click on Snap opens the three steps. | minor |
| S6 | H4 | The Reset button (put the scenes back and keep playing; its tooltip string says it also clears the undo history) uses the same counter-clockwise arrow as Edit > Undo. | a169 shot-46s (toolbar) and shot-59s (Edit menu: Undo icon) | Every Play; a user who wants to undo clicks Reset and loses the undo history (S3). | An existing restart glyph that is not the Undo arrow (from the current icon set, P4). | minor |
| S7 | H3 | In full screen the only way out is a 20 px green icon in the top-right corner, with no label. The F12 shortcut shows only in its tooltip, and Esc did nothing in the run. | 4cf0 shot-60s and shot-66s (after the Esc step), a169 shot-71s | Each use of full screen: the user has to find the corner icon. | A labelled "Exit full screen (F12)" button that shows when the mouse moves to the top edge; Esc also leaves (verify by hand that Esc does not, since script keys do not reach editor shortcuts, EDT-225). | minor |
| S8 | H1 | Hovering a lit toggle (Snap, the active tool) paints it the normal hover grey, so its on state disappears while the pointer is on it. | 4cf0 shot-29s (Snap on, hovered, looks off) vs c651 shot-26s (Snap on, green) | Each click on a toggle: the user cannot see whether the click changed it until the pointer moves away. | Push a lighter green for `ButtonHovered` and `ButtonActive` when the button is on. | polish |
| S9 | H4 | Shortcuts appear in some toolbar tooltips and not others: Play, Resume and Stop show "Shortcut: F5", the tools show 1-4, but Pause, Snap, World/Local, the debug toggles and Game UI show none. | c651 shot-42s (Pause), shot-50s (Resume), shot-26s (physics debug), 4cf0 shot-29s (Snap) | Small; the user never learns the keys for toggles they use every session. | Every toolbar tooltip ends with its shortcut when it has one (the `tippedWith` shortcut argument), like the tools already do. | polish |
| S10 | H1 (EDT-212) | Playing and Paused use the same orange frame and banner colour; only the banner's first word changes ("Playing:" / "Paused:"). | c651 shot-42s vs shot-50s | Each pause: a paused game looks like a frozen one. | A second banner tint for Paused (the theme's warning tone), and "Paused" written at the top of the viewport frame. | polish |
| S11 | H8 | Long tooltips are one line: the Game UI tooltip is ~800 px wide and crosses into the Properties window; the Placement tooltips reach ~1060 px. | c651 shot-34s; placement.md P7 | Each hover on a described button; the line is hard to read and covers the next window. | Wrap every tooltip at about 45 em (`pushTextWrapPos` in the shared tooltip helper), editor-wide. | polish |

## Not a finding

- H1 (EDT-212): in Play, a gold frame goes round the viewport and "Playing: changes are lost on Stop" banners show
  in the Hierarchy and Properties; Pause turns orange and Stop red (c651 shot-42s). After Stop the frame and banners
  go and the editor camera is back where it was (4cf0 shot-56s).
- H1 (EDT-211): the Game UI button cycles All → Selected canvas → Hidden, and each state's tooltip says what the next
  click does (c651 shot-34s, 4cf0 shot-37s).
- H2: Stop and Pause tooltips say what they do in plain words; Help says "what this window is and how to use it"
  with F1.
- H3: Hierarchy > Focus in viewport frames the object (4cf0 shot-13s); Undo of a placement works (placement.md).
- H6: World/Local and Snap are text buttons whose label is their state.
- H7: tool shortcuts exist and the tooltips show them (see S4 and S9 for which keys).
- H9: no error state reached.
- P4: nothing proposed needs a theme, font or layout change.
- Verify: the gamepad overlay stays drawn while Game UI is Hidden (4cf0 shot-37s); it is an editor overlay, so this
  may be intended (EDT-213 makes it smaller).
- Verify: the Edit menu right after Stop shows Undo and Redo looking enabled (a169 shot-59s) although the history
  was cleared; whether they do anything was not tested (keys and menu undo in a script, EDT-225).

## Driver gaps (EDT-205 / EDT-239, reported, not fixed)

- The full-screen exit button over the full-screen view is not reported to `UiProbe` (c651 step 35: "seen at the top
  level: nothing"), so a script that enters full screen cannot leave it.
- There is no step to right-click a point of the viewport image (the viewport context menu: Frame All, Drop to
  Surface, Placement...) or to drag a gizmo handle.

## Candidate EDT tasks

1. **The viewport opens with a tool, and its state shows** (S1, S8). Do: start on Translate (or the last tool, in the
   editor's user data); light Select when it is the tool; a click on the lit tool keeps it; lit toggles keep a
   lighter green while hovered. Done when: a run-lane shot right after selecting an object shows the translate gizmo
   and the lit Translate button, and a hovered Snap still reads as on.
2. **Gizmos drawn on top, at a fixed screen size, with plane and centre handles** (S2). Do: no depth test (or the
   hidden part dimmed), about 100 px whatever the object's size, XY/XZ/YZ planes and a centre handle (free move,
   uniform scale). Done when: shots of the Feature Showcase Caster box with each tool show all handles in front of
   the box; tests for handle picking.
3. **Undo history survives Play, Stop and Reset** (S3). Do: keep the edit-mode command stack across Play and restore
   it on Stop and Reset; remove "Clears the undo history" from both tooltips (EN, FR). Done when: a test edits,
   plays, stops and undoes the edit; the tooltips no longer warn.
4. **Viewport toolbar tooltips and keys** (S4, S5, S6, S9, S10). Do: Q/W/E/R defaults (lead to confirm with the
   human); every toolbar tooltip ends with its shortcut; the Snap tooltip shows the three steps and where to change
   them, and a right-click on Snap opens them; Reset gets its own icon; a Paused tint. Done when: shots of the Snap,
   Pause and Reset tooltips and of the Paused frame; EN and FR.
5. **A visible way out of full screen** (S7). Do: a labelled "Exit full screen (F12)" button shown when the mouse
   nears the top edge; Esc leaves; report the button to `UiProbe`. Done when: a script enters and leaves full screen
   by clicking, and a shot shows the label.
6. **Tooltips wrap at about 45 em** (S11, placement.md P7). Do: wrap in the shared tooltip helper. Done when: shots of
   the Game UI and Make Array tooltips show at most ~45 em per line.
7. **UI-script driver: viewport reach** (driver gaps). Do: report the full-screen exit button; add a step that
   right-clicks (or clicks) a point of the viewport image in its own coordinates. Done when: a script opens the
   viewport menu and clicks Frame All, and leaves full screen.
