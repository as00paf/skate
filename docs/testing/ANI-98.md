# ANI-98: the clip leads the kickflip

Pictures of what the engine shows, in real physics: [kickflip](ANI-98/kickflip.jpg) (full and tapped, regular and goofy) and
[slopes](ANI-98/slopes.jpg) (15 and 30 degrees).

## Set up

Do steps 1 to 4 of [ANI-91](ANI-91.md) in a **new** project (the clips and the controller changed). You are on the board,
in Play.

## Check

1. **Full kickflip.** Roll with **W**, then on the gamepad pull the right stick back, hold it a moment and flick it up-left.
   (Keyboard: hold **Space**, let go and press **J** in the same instant.) The board turns under him, he catches it, and
   his legs reach for the ground just as the wheels touch. Then the knees bend. Nothing snaps at the touch.
2. **Tapped kickflip.** The same with the shortest possible pull. The jump is lower and the flip quicker; the landing is as
   smooth as before. A hop that ends before the catch is still a bail.
3. **Slope.** Ride down a slope and do it again. The board tilts with the ground and both shoes stay flat on it, while he
   rides and after he lands.
4. **Goofy.** Stop Play, select **Skater**, set **Skate State › Stance** to **GOOFY**, press Play and get on. He rides with
   the right foot in front, pushes with the left, and the kickflip is the mirror image of the regular one.
5. **Nothing else broke.** Getting on with the board thrown down, and the push, look as they did.
6. **The shipped skater is goofy too.** In a new Skate game without the sample clips, set the stance to **GOOFY**: he rides,
   pushes and does tricks with the right foot in front.

## Not there yet

He pops without crouching first: `skate_kickflip_crouch` is ready (marks `crouch` and `snap`, up in 0.12 s) but the
"stick held back" state that plays it comes with INP-44. Until then the shoe dips up to 1 cm into the deck in the first two
frames of the pop, because he goes there straight from riding.

To measure the clips again: `uv run --no-project --with numpy python tools/scripts/skate_clips_overlap.py
docs/testing/ANI-91/Assets/Animations/skate_kickflip*.skanim`.
