# ANI-99: the new push, ride, carve and foot brake

In every new game with a skater. Pictures of the Skate template in play:
[strips](ANI-99/strips.jpg) (regular, mongo, goofy), [carve](ANI-99/carve.jpg) and a short [film](ANI-99/template.mp4).

## Set up

You need a gamepad (Xbox names below). Make a **new** project with the **Skate** template (an older one keeps its own
controller, see [skating.md](../skating.md)), press **Play** and press **Y** to get on the board.

## Check

1. **Stance.** He stands side-on, knees bent, looking over his front shoulder, and shifts his weight a little.
2. **Push from standing.** Hold **X**. The back foot turns off the tail, plants beside the front wheels, pushes, swings behind
   him and comes back over the tail. The shoe stays on its spot of the ground while it pushes.
3. **Push while rolling.** Tap **X** at different speeds. The strokes get quicker with the speed and the foot never slides.
4. **Let go in the middle of a push.** He finishes the stroke and stands up on the board; nothing snaps.
5. **Mongo.** Hold **A**. The front foot pushes instead, on the other side of the board.
6. **Carve.** Roll fast and steer with the left stick. To the right he leans over his toes, to the left he sits back over his heels.
   The faster, the deeper. A quick change of side is smooth.
7. **Foot brake.** Roll and hold **B**. The back foot steps down beside the board and drags until he stops, then
   goes back on the tail. A short tap does the same in short.
8. **Trick out of a push.** Hold **X** and pull the right stick back: he crouches at once.
9. **Goofy.** Stop, select **Skater**, set **Skate State › Preferred Stance** to **GOOFY**, press Play and get on. All is mirrored:
   **A** is now the normal push, **X** the mongo one, and he leans over his toes to the left.

## Not there yet

- The grinds and the manual are the old ones. The ollie and the flips: [ANI-100](ANI-100.md).
- The board speeds up as soon as the push is held, before the foot is on the ground.

To measure the clips again: `uv run --no-project --with numpy python tools/scripts/skate_clips_overlap.py
assets/Animations/Skate/skate_{ride,carve_toe,carve_heel,push,push_start,push_mongo,push_mongo_start,brake_in,brake,brake_out,crouch}.skanim`.
