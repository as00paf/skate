# ANI-98: the clip leads the kickflip

Pictures of what the engine shows, in real physics: [kickflip](ANI-98/kickflip.jpg) (full and tapped, regular and goofy) and
[slopes](ANI-98/slopes.jpg) (15 and 30 degrees). The skater of every new game, without the sample clips:
[crouch and ollie](ANI-98/shipped.jpg).

## Set up

You need a gamepad. Do steps 1 to 4 of [ANI-91](ANI-91.md) in a **new** project (the clips and the controller changed). You are on the board,
in Play.

## Check

1. **Crouch.** Roll with **A**, then pull the right stick back and hold it. He goes down, deeper the further back it is, and
   stays down. Let go gently: he stands up at once, without a trick.
2. **Full kickflip.** Pull the right stick back, hold it a moment and flick it fast up-right. He pops at the flick, out of
   the crouch, with no pause. The board turns under him, he catches it, and
   his legs reach for the ground just as the wheels touch. Then the knees bend. Nothing snaps at the touch.
3. **Low kickflip.** The same with a slow flick. The jump is lower and the flip quicker; the landing is as
   smooth as before. A hop that ends before the catch is still a bail.
4. **Slope.** Ride down a slope and do it again. The board tilts with the ground and both shoes stay flat on it, while he
   rides and after he lands.
5. **Goofy.** Stop Play, select **Skater**, set **Skate State › Preferred Stance** to **GOOFY**, press Play and get on. He rides with
   the right foot in front, pushes with the left, and the kickflip (stick back, then **up-left**) is the mirror image of the
   regular one.
6. **Nothing else broke.** Getting on with the board thrown down, and the push, look as they did.
7. **A new Skate game without the sample clips.** He crouches with the stick there too, and with the stance on **GOOFY** he
   rides, pushes and does tricks with the right foot in front.

## Not there yet

- Without the sample clips he turns side-on to crouch and back to the nose for the old ollie: the new ride and ollie come
  with ANI-99 and ANI-100.
- A project made before this has its own copy of the controller, without the crouch and the goofy mirror: take
  `skater.controller.json` from a new project.

To measure the clips again: `uv run --no-project --with numpy python tools/scripts/skate_clips_overlap.py
docs/testing/ANI-91/Assets/Animations/skate_kickflip*.skanim`.
