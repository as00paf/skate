# SMP-40 — Falling Blocks: commercial look, start menu, saved best score, touch controls

Falling Blocks now opens on a start menu, keeps its best score between runs (save slot `falling-blocks`), has a polished look
(bevelled blocks, a grid in the well, score cards, line-clear flash and popups, level-up chime, camera nudge on drops)
and an optional on-screen touch pad for phones. It is the template the Android player is tested with.

## Setup

1. Create a fresh sample: **File > New Project > Falling Blocks** (or `skate sample falling-blocks --dir C:\temp\smp40`).
   Its scenes are `Menu` (default), `Game` and `GameOver`; keep all three open.
2. To start from no best score, delete the `falling-blocks.sksave` slot. Editor Play keeps it in the project's run saves. An
   exported game keeps it in its save folder, `%APPDATA%\FallingBlocks\Saves` on Windows or the app's files on Android.

## A. Exported game (desktop): the path a phone takes

1. `skate pack C:\temp\smp40\FallingBlocks`, then run `Builds\game.bin` with the game jar (or the run lane:
   `tools/herdr/build.sh run game --bin <project>/Builds/game.bin --seconds 60`).
2. **Menu**: a large yellow FALLING BLOCKS title with a drop shadow, "A Skate engine sample", a magenta rule, three dark
   buttons (PLAY outlined in yellow: it has the focus), `BEST SCORE  0` in cyan. Coloured bevelled pieces drift down and
   turn slowly on the right. The how-to-play panel is in the bottom-right corner (H hides it).
3. Press **Enter** (or click PLAY): a short chime, then the game.
4. **Game**: dark violet backdrop; a dark well with a faint grid, a thin cyan frame on a magenta floor; bevelled pieces
   in their colours (I cyan, O yellow, T purple, S green, Z red, J blue, L orange). Left: a card with SCORE (yellow),
   LEVEL, LINES. Right: NEXT above a magenta-framed box with the next piece centred in it, then a BEST card.
5. Space hard-drops: the camera nudges. Clear a line: the row flashes white and SINGLE (DOUBLE, TRIPLE, QUAD!) pops
   over the board and fades. Four lines shake the camera harder. Every 10 lines: `LEVEL n` in cyan with a rising chime.
6. P dims the board and shows PAUSED; nothing falls until P again.
7. Stack to the top: a low sound, the board dims, GAME OVER with the score and lines for 3 s, then the **GameOver**
   screen: GAME OVER, SCORE (large), `Lines n   Level n`, `Best n`, and NEW BEST SCORE! pulsing when it is one. PLAY
   AGAIN is focused (Enter) and MAIN MENU is beside it; R also plays again.
8. Choose MAIN MENU: `BEST SCORE` shows the new best. Quit (QUIT button) and start the game again: the menu still
   shows it. Play a lower score: no NEW BEST SCORE!, the best stays.

## B. Touch controls

1. On the menu, click **TOUCH CONTROLS  OFF**: it reads **ON** (and stays ON after a restart of the game).
2. PLAY: six translucent buttons appear: LEFT, RIGHT and DOWN at the bottom left, ROTATE and DROP at the bottom
   right, PAUSE at the top right. Each click (a tap on a phone) does one key press: move, one row down, rotate, hard
   drop, pause and resume. They hide at game over.
3. Turn it OFF on the menu: the game shows no buttons.

## C. Editor Play

1. Open the project, keep `Menu` active and press Play: the menu as in A.2 inside the viewport.
2. Known issue, not from this task: after a script switches scenes during editor Play (PLAY on the menu, and the game
   over switch), the viewport's 3D stays grey. The UI and the game work. Press Play with `Game` or `GameOver` active
   to see their 3D. The exported game (A) is not affected. Reported to the lead.

## D. Android (not run by the agent: needs a device)

1. Export to Android (`skate export <project> --out <folder> --target android`, see docs/android.md, or the editor's
   export) and install the APK.
2. The menu shows; tap PLAY. Tap TOUCH CONTROLS first to play with the on-screen buttons; a gamepad works without them.
3. Check the best score survives closing and reopening the app.

## Automated

- `FallingBlocksTemplateTest` and `FallingBlocksMenuTest` (`tools/herdr/build.sh test --module tools:cli --tests
  "com.pafoid.skate.cli.FallingBlocks*"`): the whole game with keyboard and gamepad, the line-clear popup and flash, the level-up
  sound; the menu (default scene, Play, moving pieces), the best score saved and read back by a new run on every
  scene, the game-over screen and its buttons, the touch pad (off by default, on from the menu, each button).
- `FallingBlockTextureTest`, `TemplateInputActionsTest` (the menu script reads no raw input) and the templates package
  (`--tests "com.pafoid.skate.templates.*"`).
