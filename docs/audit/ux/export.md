# UX review: Export Project

- **Window:** Export Project wizard (File > Export Project), a modal.
- **Date:** 2026-12-20. **Project:** Feature Showcase copy in `build/ux/FS-b4`.
- **Run:** `20261220-145857-ux-reviewer-be63` (`done 3/3`). Script: `docs/audit/ux/scripts/export.jsonl`.
- **Shots read:** `~/.skate-builder/jobs/20261220-145857-ux-reviewer-be63/shot-16s.png`.
- **Not reviewed:** running an export (progress, result, error), Android/Linux options; the modal's lower part (scroll) is outside the shot.

## Findings

| # | Heuristic | Finding | Seen | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| E1 | H6, P2 | The first screen is 5 targets, launcher, pack option, a game-jar path, dedicated server, icon, splash, splash duration, graphics/physics backend, target FPS and Build mode: about 20 settings before the user reaches the export button, which is below the fold (the dialog is ~630 px tall and scrolls). | shot-16s | Every export; the common case (Windows, defaults) needs one click. | Show Target and the Export button first; fold Launcher, Game jar, Server, Icon, Splash, backends and FPS under "Advanced". Make the dialog taller or pin the buttons at the bottom. | major |
| E2 | H2 | "Game jar (optional, used when none is found next to the editor)" and "Pack data inside the game file" are developer terms; a "Game jar:" path line is cut off at the dialog edge. | shot-16s | A beginner cannot tell whether to touch them. | Move to Advanced; plain labels ("Single-file build"). | minor |
| E3 | H4 | The label column alternates: "Graphics backend" sits to the right of its combo while "Physics backend" and "Target FPS" have labels on the left. | shot-16s | Looks like a different control group. | Labels on the left for all rows. | polish |
| E4 | H10 | A long tooltip covers the dialog (Dedicated server, 5 lines), hiding the rows under it while the pointer rests. | shot-16s | Moderate when scanning. | Shorten to one sentence; details in Help. | polish |
| E5 | H1 | The Game section's explanatory text ("These are the project's sett...") is covered by the tooltip, so no read; "Verify" it says where the settings live (Project Settings). | shot-16s | - | Verify in the next review. | polish |

## Not a finding

- H3: Cancel via the close button; nothing runs on selection.
- H5: the Release/Debug mode is a radio, not a free text.
- H9: error path not reached (see not reviewed).
- Progress steps exist as strings (`loading.export.step.*`).

## Candidate EDT tasks

1. **Export wizard: simple first.** Do: Target + Export button on the first screen, the other settings under "Advanced", buttons pinned at the bottom. Done when: a default Windows export needs two clicks and the button is visible without scrolling.
2. **Export wizard polish.** Do: labels left in all rows, shorter server tooltip, plain wording for jar and pack options. Done when: shot shows one label style.
