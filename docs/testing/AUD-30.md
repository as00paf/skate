# AUD-30 manual test: master volume kept between runs

Branch: `agents/gameui`. The pause menu's Volume slider is now saved in `game.settings.json` (field `masterVolume`),
like the language, and applied again at the next start, both in editor Play and in an exported game.

## A. Automated check

1. `tools/herdr/build.sh test --module engine-runtime`
   Expected: exit 0, no `FAILED` line (`PauseMenuVolumeTest`: 3 tests).

## B. Editor Play

2. Open a project whose scene plays a sound (for example the Feature Showcase), press Play.
3. Press Esc to open the pause menu and drag the Volume slider to about a quarter. Expected: the game gets quieter.
4. Open `game.settings.json` in the project folder. Expected: `"masterVolume": 0.25` (or close to it).
5. Stop Play, close the editor, start it again, open the same project and press Play.
   Expected: the sound plays at the lower volume, and in the pause menu (Esc) the slider sits at the same quarter.

## C. Exported game

6. Export the project (File › Export), run the game, open the pause menu and move the slider to about half.
7. Quit and start the game again. Expected: the game starts at the half volume, and the slider shows it.
   The setting is in `game.settings.json` next to `game.bin`; deleting the file brings back full volume.

Note: the editor's own `game.settings.json` volume is not copied into an export: the exported game starts at full
volume until its player moves the slider.
