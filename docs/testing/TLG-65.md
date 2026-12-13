# TLG-65: every Marble Run text, in Play and in the exported game

The missing text reported on 2026-12-10 was the project string table, which the editor and the export did not
load (fixed by GUI-33). This task checks every Marble Run text after that fix: the HUD, the banners the script shows
(level complete, game over, win), the time and gems detail, the replay hint, the controls line and the pause menu.
Tests: `MarbleRunHudTextTest` resolves every text from the template's strings and fits it in its rect at 1080p and
720p, and exports a Marble Run project and resolves every HUD, script and pause-menu key from the packed game.

## Steps

1. Editor: **File > New Project**, template **Marble Run**, any name. Wait for the project to open.
2. Press **Play**. Top left: `Level 1: Basics` (yellow), `Lives  3`, `Gems  0 / <total>` (cyan) and
   `Time  0:00.0`, counting up. Bottom centre: `W A S D or arrows roll,  Space jump,  R restart`. No text shows
   `!!` around a key or a raw `%s`.
3. Roll onto a gem: the gems count goes up. Roll onto the yellow goal pad at the end of the level: the centre banner
   reads `Level 1 complete!` for a moment, then the HUD reads `Level 2: Hazards`.
4. Press **R** to restart, then roll off the edge three times. After the third fall the centre reads `GAME OVER`
   with `Press R to play again` under it, and the lives line reads `Lives  0`. Press **R**: the banner goes away and
   the HUD reads `Level 1: Basics`, `Lives  3` again.
5. Press **Esc**: the pause menu shows `Paused` and the `Resume`, `Restart`, `Language: English` and `Quit` buttons, the
   `Volume` label and `Frame rate: Game default`. Every button shows text. Close it with **Esc**.
6. Optional (it takes all three levels): finish level 3. The centre reads `YOU WIN!`, then
   `Time <m:ss.s>   Gems <n> / <total>` and `Press R to play again`.
7. Stop Play. **File > Export** the project and run the exported game from its `Builds` folder. Repeat steps 2 to 5
   there: the same text shows.
