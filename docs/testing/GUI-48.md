# GUI-48: Pause Menu Display row (Fullscreen / Windowed)

A fullscreen exported game had no way back to a window except quitting. The pause menu now has a **Display** row
(`Display: Fullscreen` / `Display: Windowed`, French `Affichage : Plein écran` / `Affichage : Fenêtré`). A click
switches the window and saves the choice in `game.settings.json` `options."engine.fullscreen"` (`"true"`/`"false"`),
the same value the launcher's F11 and Alt+Enter keys save (INP-38). The next launch starts the same way. The row only
exists in the exported game (the launcher registers it); editor Play has no Display row.

A project hides it with `skate op project.setPauseMenuEntryShown <project> --entry Display --shown false` (or
`"engine.fullscreen"` in `hiddenOptions`).

**Before you test:** the row appears only once the launcher registers the option (`NEEDS TLG` in the GUI-48 report),
and the editor checkbox needs `NEEDS EDT`. Until both land, only the headless test below covers it.

## Headless (run by the agent)

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ui.FullscreenOptionTest"`: a click on the row switches
a fake window and saves `"false"`, then switches it back. A saved value changed by the keys while the menu is open
relabels the row, and the next click toggles from that value. The `Display` entry and the `hiddenOptions` id both hide
the row. Both labels exist in English and French.

## Steps (exported game, after the TLG and EDT hunks land)

1. `skate create Fs --no-ai-files`, then `skate op entity.createUi Fs --scene MainScene --kind PAUSE_MENU`.
   New projects are fullscreen (ECS-63). Export: `skate export Fs`, then run `Fs/builds/` game.
2. The game opens fullscreen. Press Esc: the menu shows `Display: Fullscreen` under the Language and Frame rate rows.
3. Click it: the game goes to a window and the row reads `Display: Windowed`. Click again: fullscreen again.
4. Set Windowed, quit with Quit, start the game again: it opens in a window. `game.settings.json` next to `game.bin`
   holds `"engine.fullscreen": "false"`.
5. With the menu open, press F11: the window switches and the row's text follows. Close the menu, press F11 again,
   then reopen it: the row shows the current mode.
6. `skate op project.setPauseMenuEntryShown Fs --entry Display --shown false`, export again: no Display row, and the
   panel is one row shorter. F11 and Alt+Enter still work.
7. Editor: open `Fs`, Play, Esc: no Display row (editor Play never goes fullscreen). Project Settings > Game > Pause
   menu options has a **Display** checkbox (after the EDT hunk) that does the same as step 6.

Not run by the agent: steps 1-7 (they need the launcher wiring from TLG, which is not on this branch).
