# SMP-56: Tetris on phones, touch hints and the BEST card

With touch controls on, Tetris names its on-screen buttons instead of keys. The NEXT box and the BEST card stand
further from the well, so BEST no longer covers the well's right wall on a phone.

## Setup

Create a fresh sample (an older project keeps its old scenes and scripts): **File > New Project > Tetris**, or
`skate sample tetris --dir C:\temp\smp56`. Press Play in the editor with `Menu` active, or export and run the game.

## A. Touch hints

1. On the menu with **TOUCH CONTROLS  OFF**, the how-to-play panel at the bottom right lists keys (it hides after 12 s;
   H shows it again).
2. Click **TOUCH CONTROLS**: it reads **ON**. The key panel is replaced by a panel with a cyan top line and five lines:
   LEFT / RIGHT move, ROTATE turn the piece, DOWN one row down, DROP hard drop, PAUSE pause or resume. It stays shown.
3. Click **PLAY**, then the **PAUSE** button at the top right: `PAUSED  (tap PAUSE)`. Click PAUSE again: the
   game goes on.
4. Click **DROP** until the stack reaches the top: GAME OVER and the score show, without `Press R to play again`. After
   3 s the game-over screen says `Tap PLAY AGAIN for a new game`.
5. Click MAIN MENU, turn touch controls **OFF**: the touch panel goes. In a new game, P shows
   `PAUSED  (P to resume)`, and the game over shows `Press R to play again`, as before.
6. In French (pause menu > Language): `PAUSE  (touchez PAUSE)`, `Touchez REJOUER pour une nouvelle
   partie`, and the panel's lines in French.

## B. BEST card

1. In the game, NEXT, its box and BEST form one column on the right with a clear gap to the cyan wall, about as wide as
   the gap to the SCORE card on the left.
2. On a phone (or with **Project Settings > resolution** at 2244 x 1008 and an exported game), tap PLAY: the BEST card
   does not touch the well's right wall.

Known engine issue, reported to the lead: after a scene switch the new scene's camera keeps a 16:9 picture on a screen
of another ratio, so on a phone the well and the blocks look about 25% too wide after PLAY. The card is clear of the
wall with and without that stretch.

## Automated

- `TetrisPhoneLayoutTest` (`com.pafoid.skate.templates`): the wall's projected edge against the BEST and SCORE cards at
  six ratios from 16:9 to 21:9 (2244 x 1008 included), with the right camera ratio and with the 16:9 one; the cards
  against the touch pad; the touch panel on the menu; the touch strings.
- `TetrisMenuTest` (`tools:cli`): which hints show with touch controls off, on, and off again.
