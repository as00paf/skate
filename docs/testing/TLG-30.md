# TLG-30 test steps: Falling Blocks sample overhaul

## Automated
1. `tools/herdr/build.sh test --module tools:cli`
   Expected: PASSED, including `FallingBlocksTemplateTest.FallingBlocks_AFullGameIsPlayableWithTheKeyboard` (a keyboard-only player
   clears 20 lines, tops out, sees the game-over panel, the `GameOver` scene is requested after 3 s, R restarts).

## Manual (editor)
1. File > New Project, template **Falling Blocks**. Open scene `Game` (and keep `GameOver` open as well), press Play, click the
   game view so it has the keyboard.
   Expected: a violet-to-blue backdrop, a cyan frame with a magenta floor, a dark well; Score, Lines, Level and Best
   at the left with the controls under them; NEXT and the next piece at the right. A bright piece falls, with a dim
   copy of it at the bottom of the well (where it will land).
2. Tap Left and Right: one step per tap, with a short tick. Hold Left: after a short pause the piece slides to the wall.
3. Up or X rotates, Z rotates back (a chirp). Push a long piece against a wall and rotate: it turns (stepping away
   from the wall) instead of refusing.
4. Hold Down: the piece falls fast and the score goes up by 1 per row. Let it touch the floor: it can still slide for
   half a second before it locks (a low blip). Space drops and locks it at once (2 points per row).
5. Fill a full row: it disappears with a rising tone; Lines and Score go up. Four rows at once (a long piece in a
   4-deep gap) plays a longer tone. Every 10 lines Level goes up and pieces fall faster.
6. Press P: the board darkens and PAUSED shows; nothing falls. P again resumes.
7. Stack pieces to the top. Expected: a low sound, the board darkens, GAME OVER with the final score and lines and
   "Press R to play again" for 3 seconds, then the `GameOver` screen (magenta title on violet). Press R: back to `Game`,
   a new game starts at score 0.
8. Press R in the middle of a game: the board clears and a new game starts.

## Manual (export)
1. Export the Falling Blocks project (File > Export) and run the exported game. Expected: steps 1 to 8 behave the same.
