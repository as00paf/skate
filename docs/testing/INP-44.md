# INP-44: EA Skate's controls, gamepad only on the board

## What changed

- On the board only a gamepad plays, with one scheme: EA Skate's. The keyboard rides no more. On foot, in the menus and
  for the camera, keyboard and mouse work as before.
- The pause menu no longer has the **Controls** and **Input** rows.
- The kickflip is now **up-right** and the heelflip **up-left**, as in EA's games (they were the other way round).
- New: **A** pushes with the right foot and **X** with the left; he crouches while the right stick is back; a faster flick
  pops higher; frontside shove-its; **B** drops off a grind; a manual is balanced on the right stick.
- Both feet play the same push until its clip exists (ANI-99), and the crouch only sinks the hips until ANI-100.

## You need

A gamepad (Xbox names below). Create a new project from the **Skate** template and press **Play**.

## Steps, with the gamepad plugged in

1. Read the panel at the bottom right (**H** or a click of the right stick shows it again).
   - Expected: under **On the board**, every line names the gamepad: `A / X`, `Left Stick`, `Right Stick down, then up-right`...
     No keyboard key there. No line is cut off.
2. Press **Y** to get on. Hold **A**, let go, then hold **X**.
   - Expected: he pushes with both.
3. While rolling, pull the **right stick** straight back and hold it.
   - Expected: his hips sink, his feet stay on the board. Let go gently: he stands up again, no trick.
4. Pull back, then flick **up**. Then the same to **up-right**, then **up-left**.
   - Expected: ollie, kickflip, heelflip; the name shows at the bottom.
5. Pull back, then roll the stick along its rim to the **right**, then in another try to the **left**.
   - Expected: Shove-it, then Frontside Shove-it; the board turns the other way.
6. Hold the stick to the **left**, roll it along the bottom to the **right** in one move.
   - Expected: 360 Shove-it.
7. Do some flicks slowly and some fast.
   - Expected: the fast ones go higher (a slow one is 75 % of the height). A normal flick feels like the full pop.
8. While rolling, hold the right stick **half back**. Move it a little to keep him level.
   - Expected: a manual. Toward the centre brings the nose down, further back brings it up. Let go: it ends.
9. Ride onto a rail or ledge, then press **B** in the grind.
   - Expected: he hops off to the side; with the left stick held left or right, to that side.
10. On the board, move the mouse, then ride on with the gamepad.
    - Expected: the camera turns, riding never stops, and no message about a gamepad shows.
11. Press **Start**.
    - Expected: the menu has no **Controls** and no **Input** row.
12. Stop. Select **Skater**, set **Preferred Stance** in **Skate State** to **Goofy**, press **Play** and ride. Pull back,
    then flick **up-left**.
    - Expected: a kickflip. Left and right are swapped on the right stick only.

## Steps, with no gamepad

13. Unplug the gamepad, press **Play**, walk to the board and press **E**.
    - Expected: a message at the top: *Plug in a gamepad to skate. E to step off*. **W**, **Space** and **J** do nothing.
14. Plug the gamepad in while on the board.
    - Expected: the message goes and riding works at once.
15. Stop. In **Key Bindings**, category **Skate**, look at **Ollie** and press **+**.
    - Expected: the row names the stick move, and the menu offers only a gamepad input.
16. Set the game to French (**Esc**, **Langue**) and repeat step 13.
    - Expected: *Branchez une manette pour skater. E pour descendre*.

## Tell us

Two choices are easy to turn around: the right stick mirrors for a goofy rider, and **A** is the right foot, **X** the left.
