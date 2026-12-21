# UX review: Console

- **Window:** Console (`window.console`, Alt+4), docked at the bottom with the Asset Browser, Profiler, Command History,
  Render Graph and Script Editor.
- **Date:** 2026-12-18. **Reviewer:** skate-ux-reviewer (EDT-223, second batch).
- **Project:** Feature Showcase sample, a fresh copy of `skate-scratch-smp12/FeatureShowcase` in `build/ux/FS-b2`.
- **Script:** `docs/audit/ux/scripts/console.jsonl`. The script starts ~6 s after the window opens.
- **Runs:** `20261218-153958-ux-reviewer-bc0f` (first version, `failed at 7/17`: a maximized window reports
  `btn.window.restore`, not `btn.window.maximize`; the script now uses it), `20261218-154212-ux-reviewer-0a77` (the
  committed script, `done 17/17`).
- **Shots read** (1920x1140, in `~/.skate-builder/jobs/<id>/`): bc0f `shot-13s` (Console docked, after View > Windows
  off/on), `shot-19s` (maximized, "Error: 2", with a 3x zoom of the filter row); 0a77 `shot-13s`, `shot-19s` (right
  after Make Array), `shot-29s` (in Play), `shot-40s` (maximized after Stop).
- **Not reached by the script:** the tabs, level filters, search, Clear, Auto-Scroll, the rows and their menu (raw
  `ImGui` calls, not reported to `UiProbe`, see "Driver gaps"); so the Editor and Code tabs were never shown.
- **Checklist:** `nielsen-usability-heuristics` (H1-H10) and `docs/design/EDT-195.md` §3 (P1-P5). Skipped as filed:
  the maximized window's squeezed corner buttons (EDT-238), the ellipsis drawn as `?` in the status bar (EDT-227).

## Findings

| # | Heuristic | Finding | Seen (shot / step) | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| C1 | H1, H9 | The level counts are for all logs while the list shows one source tab: the row reads "Error: 2" while the default Engine tab shows no error at all, so the user cannot find the two errors without trying the other tabs. The error count is the same grey as Info, and nothing outside the Console (its tab, the status bar) shows that errors arrived. | bc0f shot-19s (zoom: "All, Info: 29, Warn: 0, Error: 2, Action: 1" above "Engine, Editor, Code (0)", Engine list without errors); bc0f shot-13s (Error 0 a few seconds earlier) | Every error, in every session: an error that should stop the user is missed, or found only after hunting. | Counts that follow the open tab, and per-tab error counts on the tabs ("Editor (2)", as Code already does); the error and warning counts coloured (theme's error and warning colours) when above 0; a red count on the Console's tab and in the status bar when an error arrives while the Console is hidden. | major |
| C2 | H8, H2 | The game's own output is mixed with engine internals in the Engine tab: a script's line starts with its full path (`[C:\workspace\...\build\ux\FS-b2\Assets\Scripts\ShowcaseSeed.kts] Random seed ...`), next to one "SoundBuffer: Loaded 'C:\...\wood\crack_01.wav' - 1 channels, 22050Hz, 16 bits" line per sound and a shader list wider than the screen. | 0a77 shot-29s (in Play), shot-40s (maximized) | Every Play: the user's own print lines are hard to find. | A "Game" tab (or source filter) for script and game logs; script lines prefixed with the file name only (`ShowcaseSeed.kts`); asset-load lines at debug level, hidden by default (NEEDS AUD for the SoundBuffer line). | minor |
| C3 | H1 | Play and Stop leave no mark in the log: nothing when Play starts, and Stop shows only "Replaced scene: FeatureShowcase" (engine wording). Rows have no time. | 0a77 shot-40s | Each playtest: the user cannot tell which lines came from the last run. | A separator row "Play started 15:31:51" / "Play stopped", and the time on each row (or in its tooltip). | polish |
| C4 | H8 | Long lines do not wrap: the "Shader sources changed" row runs off the right edge behind a horizontal scroll bar, even maximized. | bc0f shot-13s, shot-19s | Each long message (stack traces, paths). | Wrap rows to the window width, or show the full text in the row's tooltip. | polish |

## Not a finding

- H1: the counts update live (Info 26 → 29 → 51 across the runs); ACTION rows are blue; the active level filter is
  the blue button.
- H3: Clear is labelled and has a tooltip; Auto-Scroll can be turned off; maximize shows "Console maximized,
  Restore" in the status bar (bc0f shot-19s).
- H4: the search field looks like the other windows' search fields.
- H6: the Code tab shows its error count in its label, "Code (0)".
- H7: Alt+4 opens the Console (`ToolWindowShortcuts`; not pressed, EDT-225); Ctrl+C copies the selected rows (code).
- P4: no proposal changes the theme or layout.
- Verify: the default layout opened with the Asset Browser tab in front, though `DefaultDockLayout.ACTIVE_TABS` lists
  the Console; the project copy may carry a saved layout (`.editor/`).
- Verify: which tab held the two errors of run bc0f, and what they said (the job log has no ERROR line).

## Driver gaps (EDT-205 / EDT-239, reported, not fixed)

- The Console's tabs, level filters, search field, Clear, Auto-Scroll and rows are not reported to `UiProbe`, so a
  script cannot show the Editor or Code tab or filter to errors.
- A docked tab behind another can be brought up only by unticking and ticking it in View > Windows; there is no step
  to select a dock tab.

## Candidate EDT tasks

1. **Console errors are visible where they are** (C1). Do: level counts follow the open tab; per-tab error counts on
   the tab labels; error/warning counts in the theme's colours when above 0; an error count on the Console's dock
   tab and in the status bar while the Console is hidden. Done when: a run-lane shot with an editor error shows
   "Editor (1)" and a red count on the hidden Console tab; tests for the per-tab counts.
2. **Game output apart from engine noise** (C2). Do: a Game tab for script and game logs, script prefixes as file
   names, asset-load lines at debug level (with skate-audio for SoundBuffer). Done when: a Feature Showcase Play shot
   shows the "Random seed" line in Game and no SoundBuffer lines by default.
3. **Console run markers and readable rows** (C3, C4). Do: Play started/stopped separator rows; time per row; wrapped
   rows (or the full text as tooltip); "Replaced scene" worded for the user ("Scene restored after Play"). Done when:
   a shot after Play and Stop shows both markers and no row cut at the right edge; EN and FR.
4. **UI-script driver: Console and dock tabs** (driver gaps, fold into EDT-239). Do: report the Console tabs, filters,
   search, Clear, Auto-Scroll and rows; a step that selects a dock tab. Done when: a script brings the Console to
   front, filters to Error and opens the Editor tab.
