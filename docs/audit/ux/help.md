# UX review: Help

- **Window:** Help (`window.help`), opened from Help > Getting Started / Keyboard Shortcuts; docks as a tab in the bottom group.
- **Date:** 2026-12-20. **Project:** Feature Showcase copy in `build/ux/FS-b4`.
- **Run:** `20261220-145515-ux-reviewer-d222` (`done 5/5`). Script: `docs/audit/ux/scripts/help.jsonl`.
- **Shots read** (`~/.skate-builder/jobs/20261220-145515-ux-reviewer-d222/`): `shot-10s.png` (before opening), `shot-16s.png`, `shot-22s.png` (Keyboard shortcuts).
- **Not reviewed:** Export (Export Project wizard) and the search box typing (raw ImGui text input, no script op); topic links and "Open window" buttons.

## Findings

| # | Heuristic | Finding | Seen | Cost | Proposed change | Severity |
|---|---|---|---|---|---|---|
| H1 | H6, P3 | Help opens as a tab in the bottom dock, whose height shows about 4 lines of the article and about 9 topic rows. The user reads a page through a keyhole, scrolling a list and an article. Both menu items open the same small tab; the Getting Started click was not distinguishable from the Shortcuts one (both shots show Keyboard shortcuts). | shot-16s, shot-22s | Every time Help is opened; Getting Started is a first-session page. | Open Help floating/large (or maximized on first open) at about 60% of the editor; keep the dock tab only if the user docked it. | major |
| H2 | H4, H6 | Each menu entry must select its own topic; after Getting Started then Keyboard Shortcuts the title is right, but there is no highlight of which menu item produced which page when opened the first time. Verify: that Getting Started selects "Getting started with Skate" on its own (the first click's shot is missing because the tab was replaced within 5 s). | shot-16s | Minor. | Add a shot between steps in the next review. | polish |
| H3 | H7 | Topic list is a flat alphabetical list of ~30+ topics (Achievements, Animation Editor, Animator, Asset Browser, ...) with "Getting started" and "Keyboard shortcuts" mixed in; the beginner topics are not first. | shot-22s | Each lookup by someone who does not know the window name. | Pin "Getting started" and "Keyboard shortcuts" on top, group the rest (Windows, Components, Workflows). | minor |
| H4 | H10, H1 | The top row has Back, Forward, Index, plus the window's own "folder" and "?" buttons at the right (same pair on every window); in Help, the "?" help button opens help from the help window. | shot-22s | Confusion for a moment. | Hide the "?" in the Help window. | polish |
| H5 | H7 (driver) | The topic list, search box and links are raw ImGui, so a script cannot select a topic or type a search. | log | Topic flows cannot be reviewed. | Report to UiProbe: selectable and input helpers. | minor (tooling) |

## Not a finding

- H1: the article title names the topic; Back/Forward/Index have tooltips (EDT-205 string keys).
- H2: articles are in plain language ("Shortcuts save time, but you never have to use them").
- H3: no destructive action.
- H4: look matches the other windows.
- H5/H9: nothing to fail.
- H8: layout is minimal.

## Candidate EDT tasks

1. **Help opens large.** Do: open Help as a floating window of ~60% editor size (or maximized the first time) when opened from the Help menu. Done when: the article shows 20+ lines on first open at 1920x1140.
2. **Help topic order.** Do: pin Getting started and Keyboard shortcuts first and group the rest; hide the window's own "?" button. Done when: shot shows the pinned entries on top.
3. **UiProbe topic list helper** (tooling). Do: report the Help topic list and search to UiProbe. Done when: a script selects a topic.
