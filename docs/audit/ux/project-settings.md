# UX review: Project Settings

- **Window:** Project Settings (`window.project_settings`), opened from the hamburger menu › Settings › Project Settings.
- **Date:** 2026-12-18. **Reviewer:** skate-ux-reviewer checklist (`.github/agents/skate-ux-reviewer.agent.md`), run by
  skate-tooling as the TLG-142 dry run.
- **Project:** Feature Showcase sample (`skate-scratch-smp12/FeatureShowcase`), editor at `agents/tooling` (master + TLG-146).
- **Run:** `tools/herdr/build.sh run editor --project <FeatureShowcase> --script docs/audit/ux/scripts/project-settings.jsonl
  --seconds 60 --shot 10 --shot 15 --shot 20 --shot 25 --shot 30 ...`, job `20261218-105930-tooling-5bf2`, script
  `done 14/14`.
- **Shots read:** `shot-10s.png` (Project Metadata), `shot-15s.png` (Game), `shot-20s.png` (Physics),
  `shot-25s.png` (Graphics), `shot-30s.png` (after Cancel). Input was shown between the 25 s and 30 s shots and is not
  in any shot: not reviewed. Collision Layers, Random, Network, Steam and Android were not opened.
- **Checklist:** `nielsen-usability-heuristics` (H1-H10) and `docs/design/EDT-195.md` §3 (P1-P5). F11 (truncated text)
  in EDT-195 §2 is related; the findings below are the instances in this window, not a repeat of F11's examples.

## Findings

| # | Heuristic | Finding | Seen (shot / step) | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| U1 | H4, H8 | The ellipsis `…` (U+2026) renders as `?`: the status bar reads "Compiling scripts?" and "Compiling Code/?" (`lbl.status_bar.code.compiling=Compiling Code/…`), and the truncated Project Path starts with `?Showcase\...`. To the user it reads as a question or a broken character, not "more". | shot-10s, status bar and Metadata › Project Path | Every session (status bar on each script compile); reads as unfinished. | Add U+2026 to the editor font's glyph ranges (or fall back to `...` where the font lacks it), and use it for truncated paths. | minor |
| U2 | H8 | Graphics: the description line is cut at the window edge ("The editor always renders with OpenGL, wha"); it does not wrap. | shot-25s, Graphics | Every visit to Graphics; the one sentence that explains the backend choice is unreadable. | Wrap the description (`textWrapped`) to the content width. | minor |
| U3 | H4 | Graphics: the Graphics backend row is the only row with the combo on the left and the label on the right; every other row in every category is label left, value right. | shot-25s, Graphics | Each visit; the eye looks for the label in the wrong column. | Render it as a normal property row (label left, combo right). | polish |
| U4 | H4, H10 | Help is inconsistent: Graphics rows end with a `?` button, Game and Physics rows have none (their help is a hover tooltip on the label, if any), so the user cannot tell where help exists. | shot-15s, shot-20s, shot-25s | Each visit; help on the other pages goes unfound. | One help affordance for every row that has a `.desc` string, the same in all categories. | polish |
| U5 | H6, H4 | The category search box above the list is an empty field with no icon and no "Search..." hint, unlike every other search field in the editor (Scene Hierarchy, Properties, Asset Browser show an icon and a hint). | shot-10s to shot-25s, top of the category list | First use; the box looks like a spacer or a text field for something else. | The same search widget (icon + hint) as the other panels. | minor |
| U6 | H2 | Physics: the label says "Physics FPS" while its value says "60 steps per second". "FPS" is a render term; the value uses the right one. | shot-20s, Physics | Each visit; suggests the setting changes the frame rate. | Label "Physics rate" (or "Simulation steps per second"), EN and FR keys. | polish |
| U7 | H8 | Game › Pause menu options: "Controls: Flick-it (EA..." is cut at the column edge; the label is truncated while the right half of the row is empty. | shot-15s, Game | Each visit; the user cannot read which control scheme the option shows. | Let the label use the row's full width (the checkbox does not need its own column), or wrap it. | polish |
| U8 | H2, P1 | Project Metadata is a read-only page: Name, Version and Description are grey text, with no way to change them here and no hint where to. The page is first and selected by default, so Project Settings opens on the one page where nothing can be set. | shot-10s, Metadata (rows are `propertyRowReadOnly`) | Every opening of the window; the user wonders how to rename or version the project. | Open on Game (the most used settings), and either make Name / Version / Description editable here (as Commands) or say where they are edited. | minor |

## Not a finding

- H1 System status: switching category updates the right pane at once (each click took 4 frames); the selected category is highlighted.
- H3 User control: Cancel / Apply / OK are present on every page and Cancel closed the window without saving (step 12-13).
- H5 Error prevention: no destructive action on the pages seen. Verify: whether Cancel after Apply restores the pre-Apply values.
- H7 Flexibility: category search exists (see U5 for its look). Verify: a keyboard shortcut to open Project Settings.
- H9 Error recovery: no error state was reached in this run; not reviewed.
- P4 Keep the look: the window uses the editor's theme, fonts and footer buttons; no finding.
- Verify: "Recent Projects: No recent projects" on the Metadata page may come from the run lane's fresh settings, not
  a real empty list; and whether a recent-projects list belongs in *project* settings at all (H2).

## Candidate EDT tasks

1. **Editor font draws the ellipsis (U+2026)** (U1). Do: add U+2026 to the editor font's glyph ranges, or replace it
   where the font has no glyph; truncated paths use it. Done when: a run-lane shot of the status bar during a script
   compile and of Project Settings › Project Metadata › Project Path shows `…`, not `?`.
2. **Project Settings layout consistency** (U2, U3, U4, U5, U7). Do: wrap the Graphics description, the Graphics
   backend as a normal property row, one help affordance on every row with a `.desc`, the standard search widget above
   the categories, full-width labels in Pause menu options. Done when: shots of Game, Physics and Graphics show no
   truncated text, all rows label-left, the same help marker on each described row.
3. **Project Settings opens on Game; Metadata is editable or says where** (U8, U6). Do: default category Game; Name,
   Version, Description editable through Commands (or a hint to where they are set); "Physics FPS" renamed (EN, FR).
   Done when: opening the window shows Game; editing the name is undoable; the Physics row reads "Physics rate".

## Re-check 2026-12-20 (third batch)

- **Run:** `20261220-141113-ux-reviewer-18d2`, master `ebe24a3b4`, script `done 14/14`. **Shots read** (under `~/.skate-builder/jobs/20261220-141113-ux-reviewer-18d2/`): `shot-8s.png` (Game), `shot-12s.png` (Game), `shot-16s.png` (Physics), `shot-20s.png` (Graphics), `shot-24s.png` (Input, first time seen).

| Earlier | State now |
|---|---|
| U1 ellipsis as `?` | Fixed in the shots seen: "Compiling scripts…" and "Search settings…" draw the ellipsis. |
| U2 Graphics description cut | Fixed: it wraps over two lines (shot-20s). |
| U3 Graphics backend row | Fixed: label left, combo right. |
| U4 inconsistent help | Mostly fixed: every row has "(?)". New: see U9. |
| U5 search box | Fixed: icon and "Search settings…" hint. |
| U6 "Physics FPS" | Fixed: "Physics rate  60 steps per second". |
| U7 truncated pause-menu label | Fixed: rows are full width, nothing cut. |
| U8 opens on Metadata | Fixed: opens on Game (shot-8s). |

### New findings

| # | Heuristic | Finding | Seen | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| U9 | H4 | Graphics rows carry two help marks: "(?)" after the label and a "?" button at the right end (Overall Quality to LOD Bias). | shot-20s | Each visit; two affordances for one tip. | Keep one. | polish |
| U10 | H4 | Input page: the labels trail the controls ("Radial ▼ Mode", "0.150 Inner dead zone", "Response curve", "Sensitivity"), the reverse of every other page. | shot-24s | Each visit; the eye looks left for labels that are on the right. | Label left, value right, as the property rows. | polish |
| U11 | H6 | Input: the page is clipped by the dialog (the right stick block is cut at the footer), while Game and Physics leave most of the same dialog empty. | shot-24s vs shot-16s | Each visit to Input; scrolling inside a small dialog. | Larger default (or remembered) size, or one stick per tab. | polish |

Not re-checked: Collision Layers, Random, Network, Steam, Online, Android, Metadata.
