# INP-44: EA Skate controls, gamepad only on the board

**Status: approved and built.** The controls as they are: [../controls.md](../controls.md). One scheme for riding. Walking, menus and camera keep keyboard and mouse.

**In short:** our Flick-it is close. Four things differ from EA's: the kickflip is flicked to the wrong side, the shove-its use
too large a circle, there is one push button instead of two, and he does not crouch while the stick is back. EA made the same
gamepad-only choice: "On both platforms only controller inputs can be used for gameplay" [N1].

## Sources

- **[S3]** Skate 3 manual, Xbox 360, pages 1 to 5, read from the scan: <https://www.videogamemanual.com/xbox360/Skate%203.pdf>
- **[S2]** Skate 2 manual, page 1: <http://epix.xbox.com/shaxam/0201/36/81/368176d7-1a3f-47a3-b1b7-df7175a088cc.pdf>
- **[N1]** new skate., EA's accessibility page, text and picture of the Classic preset: <https://www.ea.com/games/skate/skate/accessibility>
- **[N2]** new skate., EA's "Get Control!": <https://www.ea.com/games/skate/skate/news/get-control>
- **[G]** not official: Game Rant's list for the Classic preset: <https://gamerant.com/skate-all-tricks-complete-list-skatepedia/>
- **[O]** not official, and seen only as search results: Operation Sports, Deltia's Gaming.
- **(?)** not confirmed by any of these.

## Move by move

RS and LS are the right and left stick. Directions are for a regular rider.

| Move | EA | Ours today | Proposal |
|---|---|---|---|
| Crouch | RS fully back crouches [O]. LT / RT crouch too [S2], "pump" in [S3] | Nothing to see | **New:** RS back past 0.6, for as long as it is held. LT / RT: see Grabs |
| Ollie | RS back, then up [S3] | Same | **Keep** |
| Pop height | Stick speed sets height and flip speed [N1] | Always full | **Change:** a slow flick gives 75 %, a fast one 100 %. Flip speed stays |
| Kickflip | RS back, then up-**right** [S3] | Up-left | **Change:** up-right |
| Heelflip | Up-left [O]; not in [S3] | Up-right | **Change:** up-left |
| Pop shove-it | Quarter circle, back to right [S3] | Half circle, back to top | **Change:** quarter circle |
| Frontside shove-it | Quarter circle, back to left [S3] | Same trick on both sides | **New:** the board turns the other way |
| 360 shove-it | Half circle, left through back to right [S3] | Full circle | **Change:** half circle |
| Nollie, 360 flip | RS up then back; left, back, then up-right [S3] | None | **Later:** new tricks, no clip planned |
| Push | A and X [S3]. A right foot, X left foot [S2]. New skate. Classic: X back foot, A front foot [G], order as in [N1] | A | **Change:** A left foot, X right foot (question 2). Regular: X normal, A mongo. Goofy: the reverse. Hold to repeat, as today; EA (?) |
| Steer | LS [S3, N1] | Same | **Keep** |
| Brake | B [S3, G] | Same | **Keep** |
| Manual, nose manual | RS [S3], part way [O] | RS half back / half forward | **Keep** |
| Manual balance | RS [S3] | LS | **Change:** RS, inside the half-way band. LS only steers |
| Body spin | LS [S3] | LS at the pop | **Keep** |
| Grind | Land on it; RS picks the kind [S3], exact directions (?) | LS back / forward on landing | **Change:** RS half back: 5-0, half forward: nosegrind. Across: boardslide |
| Leave a grind | Flick [S3]; B [N1] | Flick | **Keep**, and **new:** B drops off |
| Grabs | LT left hand, RT right hand, both: double [S3, N2]. Let go before landing [S3] | None | **New, own task** (question 3) |
| Get on / off | Y [S3, G] | Y | **Keep** |
| Call the board | LT [S3]; new skate. (?) | Y, away from it | **Keep:** LT runs on foot in all our games |
| Camera on the board | RS looks only off the board [S3] | RS off while riding | **Keep.** The mouse still turns it |
| Bail | By itself, or both sticks pressed + LT + RT [S3] | By itself | **Keep.** The four-button bail: later, after ANI-103 |
| Powerslide, revert | LS [S3] | None | **Later** |
| Pause | Start [S3] | Start | **Keep.** `docs/controls.md` still says B; I correct it |

On foot nothing changes. A jumps, as in the new skate. [G]; Skate 3 has jump on X and sprint on A.

**Telling flicks apart:** a flip crosses the middle of the circle, a shove-it stays on its edge. Tests replay recorded stick
paths for each trick, slow and fast, regular and goofy, and check that none reads as another.

## Clips, and what the game does until they exist

| Move | Task | Until then |
|---|---|---|
| Crouch, ollie, flips | ANI-98, ANI-100 | The hips sink with the stick and the feet stay on the deck (foot IK). The flick pops at once |
| Two push feet | ANI-98, ANI-99 | Both buttons play today's push, which is the mongo one. Speed is equal until GPL-160 |
| Shove-its both ways, spins | ANI-101 | The code turns the board, as now |
| Manuals, grinds | ANI-102 | Today's poses, wheels not lifted |
| Bail | ANI-103 | Today's 1.2 s pose |
| Get on, get off | ANI-104 | GPL-152's simple motion |
| Grabs | **none** | Not in the game |

## Without the riding keys

**Player without a gamepad.** He can still step on (E). A message stays up until he plugs one in or steps off: "Plug in a
gamepad to skate. {key} to step off." / "Branchez une manette pour skater. {key} pour descendre." Unplugging one while
riding shows it too. It lives in the HUD script of the Skate template and of the Showcase.

**Three traps in the code:**

- W and Space would fall through to walking, and a walk forward still pushes the board. The local player's walk keys must do
  nothing on the board; computer-driven and scripted riders keep theirs.
- The game reads one device at a time, and moving the mouse switches it. While riding, the gamepad is always read.
- A riding key saved earlier in Key Bindings, or a saved "Feet", "Buttons" or "Input: Keyboard", is ignored.

| Who uses the riding keys | How it goes on |
|---|---|
| Skate template: how-to-play panel | Riding lines always show the gamepad, under "On the board (gamepad)", from getting on to a landed kickflip. EN, FR |
| Pause menu | **Controls** and **Input** both go; the device follows the last one used |
| Key Bindings | Riding shows gamepad only; stick moves are listed, not editable |
| MainScene scenarios: push, steer, brake, recall, yard, swim, kicker-ride | Unchanged: they drive actions (`skate.push`), not keys. `skate.push` stays the right foot (X), `skate.pushLeft` is new (A) |
| MainScene `ollie` scenario | Drives the stick (`skate.trickY`). A new `kickflip` scenario runs with a scripted pad, from getting on to landing |
| Input scripts in `docs/testing` (ANI-81, EDT-280, GPL-113 ×2, GPL-115, GUI-59, SMP-63) | Still run: `skate.ollie`, `skate.flip` and `skate.manual` stay as actions for scripts, with no button |
| Feature Showcase, Surfaces skater | Same controls and message. Its scenarios use no riding key |
| Tests with keys: `SkateInputContextTest`, `ControlSchemesTest`, `SkateTricksTest` | Moved to a scripted pad. `PauseMenuParityTest`, `SavedControlSchemeStartupTest`, `ActionPlaceholdersTest`, `SkatingDocTest` follow the menu |
| `MainSceneSkatePushAndTrickTest` | Drives actions already; the kickflip moves to the stick |
| `docs/controls.md`, `skating.md`, `samples.md`, `animation/skater-controller.md`, editor help EN / FR | Rewritten for one scheme |
| About 20 old sheets in `docs/testing` (GPL-81, GPL-47, INP-10...) | Left as history. The new sheet is `INP-44.md` |

Feet and Buttons stay in the code, switched off, with their tests. The bindings go to skate-input for review.

## Questions for the human

1. **Goofy: mirror the stick?** Recommended: yes, a goofy rider flicks a kickflip up-left, so the flick always goes to the same
   side of his board. I found no source for what EA does.
2. **Which button is which foot?** Answered by the human, 2026-12-31 (INP-45): as in the new skate., A left foot and X right
   foot, so X is the normal push and A the mongo one for a regular rider. Skate 2 has them the other way round.
3. **Grabs: wait for clips?** Recommended: yes, a new task for clips and rules together, LT / RT kept free for it. The other
   way: the rules now, with no hand on the board.
