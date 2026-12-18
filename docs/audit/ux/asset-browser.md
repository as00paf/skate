# UX review: Asset Browser

- **Window:** Asset Browser (`window.asset_browser`), docked under the viewport at the default layout, sharing its
  dock with Profiler, Console, Command History, Render Graph and Script Editor.
- **Date:** 2026-12-18. **Reviewer:** skate-ux-reviewer (EDT-223, first batch).
- **Project:** Feature Showcase sample, a copy of `skate-scratch-smp12/FeatureShowcase` in `build/ux/FeatureShowcase`
  (worktree `agents/ux-reviewer` at master `16200f18e`).
- **Runs:** `tools/herdr/build.sh run editor --project build/ux/FeatureShowcase --script docs/audit/ux/scripts/asset-browser.jsonl --seconds 40 --shot ...`
  - `20261218-151220-ux-reviewer-b68e` (maximized; `failed at 4/5`: maximized, the button is `btn.window.restore`),
  - `20261218-151435-ux-reviewer-1667` (the committed script, `done 5/5`).
- **Shots read:** b68e `shot-20s` (maximized, Models tab, plus a 4x crop of the corner buttons); 1667 `shot-36s`
  (docked again, cropped to the dock); the docked browser is also in every hierarchy and inspector shot (a708
  `shot-12s`).
- **Not reached:** the other tabs, the search field, the refresh button, tiles (click, drag into the scene, the tile
  menus) and the engine-updates banner: none of them is reported to `UiProbe` (see "Driver gaps"). This review covers
  the Models tab only.
- **Checklist:** `nielsen-usability-heuristics` (H1-H10) and `docs/design/EDT-195.md` §3 (P1-P5). Skipped as already
  ranked or filed: F10 / EDT-220 (engine copies mixed with project assets, "Engine" under each tile, no model
  thumbnails: every tile is the same grey cube), F11 / EDT-221 (truncation).

## Findings

| # | Heuristic | Finding | Seen (shot / step) | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| U1 | H8 | The tile grid uses about 70 % of the width: docked, 9 tiles fill ~790 px of ~1150 px and leave the right third empty; maximized, 15 tiles fill ~1320 px of ~1830 px. The column count divides the width by an item width larger than the drawn tile (`AssetBrowserTab.kt:42`). | 1667 shot-36s (docked), b68e shot-20s (maximized) | Every visit; at the default dock height only one full row shows, so the lost third means more scrolling for every asset. | Compute the columns from the drawn tile width plus spacing, so the grid fills the width (or stretch the spacing). | minor |
| U2 | H6, H8 | File names wrap at any character, with the extension: `chunk_-1_0_` / `plaza.glb`, `quarter_pip` / `e.obj`, `ShowcaseBlo` / `ck.obj`, `ShowcaseImp` / `ortedBank.` / `obj`. Tiles get 1 to 3 name lines, so the "Engine" badges and the rows do not line up. | b68e shot-20s, 1667 shot-36s | Every visit; names are read in pieces, and similar names (`chunk_0_-1_road`, `chunk_0_0_road`) are hard to tell apart. | At most two lines, wrapped at `_`, `-`, `.` and case changes, ellipsis in the middle, the full name in the tooltip; drop the extension (the tab already says Models) or grey it. | minor |
| U3 | H8, H6 | 30 of the 62 tiles in Models are files generated for the showcase city (`chunk_<x>_<y>_<layer>.glb`, and 4 `chunk_*.collision.glb` physics meshes nobody places by hand). They sit alphabetically between `bush.obj` and `cube.obj` and push the user's models two screens down. | b68e shot-20s | Every visit to Models in a project with a city. | Fold a generated city's files under one tile for the city (open it to see the chunks), and hide `.collision` meshes from Models (or show them only on demand). | minor |
| U4 | H4 | Maximized, the window's corner buttons (restore, `?`, close) are drawn small and touching in the title bar, while docked they are full-size buttons on the search row. The restore icon is the same flat bar as the maximize icon. | b68e shot-20s (crop), 1667 shot-36s | Each maximize; small targets, and the user cannot tell maximize from restore by the icon. | The same button size and spacing in both states, and a distinct restore glyph (the status bar's "Restore" already uses one). | polish |

## Not a finding

- H1 System status: the selected tab is highlighted; maximizing says "Asset Browser maximized" with a Restore button
  in the status bar (b68e shot-20s).
- H2 Real-world language: tabs are named by asset kind with an icon each (Models, Animations, Textures, Materials,
  Sounds, Scripts, Shaders, Fonts, Data, Prefabs, Items).
- H3 User control: restore returns the window to its dock (1667, step 4).
- H6 Recognition: the search field has the standard icon and "Search..." hint, unlike Project Settings (EDT-228).
- H7 Flexibility: a refresh button sits next to the search (not exercised). Verify: no tile size, list view or sort
  control is visible on Models.
- H9, H10: no error state reached; the `?` button was not opened.
- P4 Keep the look: no finding needs a theme or layout change.
- Verify: the default dock height shows one full row of tiles under the tab bar, search row and dock tabs (a708
  shot-12s); with U1 fixed, check whether one row is enough.

## Driver gaps (EDT-205 / EDT-209, reported, not fixed)

- The tabs (`ImGui.beginTabItem`), the search field, the refresh button (`tippedWith` reports nothing) and the tiles
  are not reported to `UiProbe`, so a script cannot switch tabs, search, open a tile's menu or drag an asset into the
  scene: the Asset Browser's main flows cannot be reviewed from a script yet.

## Candidate EDT tasks

1. **Asset Browser tiles: fill the width, readable names, fold city chunks** (U1, U2, U3). Do: column count from the
   drawn tile width; names wrapped at word-like breaks on at most two lines with a middle ellipsis and the full name
   in the tooltip, extension dropped or greyed; a generated city's chunk files folded under one city tile and
   `.collision` meshes hidden from Models. Done when: a docked shot of Models in the Feature Showcase shows the grid
   reaching the right edge, no name cut inside a word, and one city tile instead of 30 chunks. (Coordinate with
   EDT-220, which changes the same tiles.)
2. **Window corner buttons when maximized** (U4). Do: same size and spacing as docked; a restore glyph distinct from
   maximize. Done when: shots of a docked and a maximized window show the same buttons. (Applies to every window: the
   hierarchy shows the same, see `hierarchy.md` U7.)
3. **UI-script driver: Asset Browser reach** (driver gaps). Do: report the tabs (by folder key), the search field, the
   refresh button and the tiles (by file name) with their menus. Done when: a script switches to Prefabs, searches,
   and opens a tile's menu.
