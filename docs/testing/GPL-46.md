# GPL-46: board flick (human test)

What changed:

- **Every pop flicks the board.** On an ollie or a trick the nose comes up (about 22°) and the board rises toward
  the feet (about 12 cm), then settles back, in about a third of a second. The feet follow it.
- **Flips and shove-its snap.** The board also rises through the trick (about 15 cm at the middle) and spins fast
  right after the pop, then slows into the catch (before, it turned at an even, slow-looking speed).
- **Both are tuned in the inspector:** Skater → Skate State → Tricks → **Pop Flick** and **Trick Flick**: Strength,
  Duration, Peak, Snap, Lift, Forward, Side, Pitch, Yaw, Roll, Repeat (English and French).
- **The same flick works off the board.** A new **Flick** component plays it on any object placed by code while a
  character is in given states. MainScene's **FirstPersonCamera** uses it as a step while the Skater walks or runs.

**Create a new project** (or delete `Scenes/MainScene.scene` to regenerate it) and open **MainScene**. Keys are in
`docs/controls.md`; the steps use the keyboard and the default **EA Skate** scheme.

## The pop and the flip

1. Press Play. Walk onto the board and press **E** to get on. Push with **Shift** to roll.
2. Press **Space** (ollie): the board tips nose-up and lifts with the feet, then levels out before landing.
3. **K then I+J** (kickflip): the board lifts from the feet and rolls a full turn, fast just after the pop and slower at
   the catch. **K then I+L** (heelflip) rolls the other way; **K, J, I** (shove-it) turns flat under the feet.
4. Press **C** twice (third person, first person, then the spot camera, which films from the side): the pop and the
   flip are easy to see. **C** again goes back to third person.

## Tuning (inspector, EN and FR)

1. Stop Play. Select **Skater** in the hierarchy. In **Skate State**, open **Tricks** (**Figures** in French), then
   **Pop Flick**.
2. Set **Strength** to **2**, Play, and ollie: the nose comes up twice as far and the board rises twice as high. Set
   it to **0**: the pop no longer moves the board. Set it back to **1**.
3. Set **Duration** to **0.8**: the pop is slow and plain to see. Set **Peak** to **0.8**: the board tips and rises
   late in the move. Hover a row for its tooltip.
4. Open **Trick Flick**: set **Snap** to **1**, Play, and kickflip: the spin is even, as it was before GPL-46. Set it
   to **4**: almost the whole turn happens right after the pop. **Lift** **0.4** raises the board higher during the flip.
5. Switch the editor to French (**Settings → Language → Français**): the rows read **Flick du pop**, **Flick des figures**,
   **Force**, **Durée**, **Pic**, **Claquement**, **Hauteur**, ... with French tooltips.
6. Save the scene and reopen it: the values you set are kept.

## Walking (the flick reused off the board)

1. Play. If on the board, press **E** to get off. Press **C** until you see the first-person view.
2. Walk with **W**: the view rises a little and sways with each step; hold **Shift** to run: the same steps. Stand still:
   the view is steady (the last step finishes, then it stops).
3. Stop Play. Select **FirstPersonCamera**: it has a **Flick** component (Character: Skater, States: WALK, RUN).
   Raise **Lift** under **Flick** to **0.15** and Play: the steps are much bigger. Add **AIR** to **States** and
   untick **Repeat**: a jump (Space) gives one jolt of the view. After Stop the camera is back where it was placed.

Headless check of these steps: `MainScenePlayTest.MainScene_BoardFlickIsTunedAndTheFirstPersonCameraStepsWhileWalking`
(the saved MainScene has the tuning and the camera steps while the Skater walks), `BoardFlickTest`, `FlickSystemTest`.
