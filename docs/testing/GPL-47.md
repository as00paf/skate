# GPL-47: skateboarding controls per scheme and device (human test)

The full mapping is in `docs/controls.md` (one table for the keyboard and one for the gamepad, per scheme). What
changed:

- The on-screen hint (under the trick name) now names only the device you are using: keyboard keys, or gamepad
  buttons and sticks, never "Shift/LT" mixes. On foot it shows how to walk, run, jump and get on the board.
- On the keyboard, **W A S D walk** and **Shift runs** (before, any key ran, so Shift did nothing).
- Session and Skater XL hints no longer say "right stick down: pop out": popping is back foot down, then front foot up.

**Create a new project** (scenes are format 3 since GPL-40h) and open **MainScene**. A gamepad is needed for the
gamepad half; an Xbox-layout pad (XInput) gives the button names used here.

## Keyboard (pause menu: Input: Keyboard)

1. Press Play. The hint reads "W A S D walk · Shift run · Space jump · E get on the board". Walk with W (the
   Skater walks), hold Shift (it runs), Space (it jumps).
2. Stand on the board and press **E**: you ride, and the hint shows the EA Skate keyboard controls.
3. Shift pushes, W pushes too; A / D steer; S brakes; Ctrl manuals; Space ollies.
4. Tricks: **K then I** ollie, **K then I+J** kickflip, **K then I+L** heelflip, **K, J, I** shove-it,
   **K, J, I, L, K** 360 shove-it (keys one after the other, quickly). Each lands with its name on the HUD.
5. **E** gets off.
6. Pause (Esc), click **Controls** to switch to **Session**, then **Skater XL**, then **THPS**. In each, the hint
   changes, and the keyboard table of `docs/controls.md` works: Session / Skater XL pop with **K then W** (W+A, W+D
   for the flips), Skater XL turns with **U / O**, THPS ollies with Space and flips with **J** + a direction key.

## Gamepad (pause menu: Input: Gamepad, or Auto and touch the pad)

1. The hint reads "Left stick walk (all the way: run) · LT run · A jump · Y get on the board". Push the stick part
   way: the Skater walks; all the way or with LT: it runs. A jumps.
2. **Y** on the board: you ride; the hint shows the gamepad controls of the scheme.
3. EA Skate: LT or left stick up pushes, left stick steers (back brakes), LB manual, A ollies; right stick back then
   flick up / up-left / up-right: ollie, kickflip, heelflip; half circle: shove-it; full circle: 360 shove-it.
4. Switch schemes in the pause menu and check the gamepad table: Session (right stick down, then left stick flick),
   Skater XL (A pushes, LT / RT turn), THPS (A ollie, X + direction flips).
5. **Y** gets off.

## One device at a time (INP-20)

1. With **Input: Keyboard**, press LT or A on the pad while riding: nothing happens. With **Input: Gamepad**, Shift
   and Space do nothing.
2. With **Input: Auto**, use the pad, then the keyboard: the pause menu label follows (`Input: Auto (gamepad)` /
   `(keyboard)`) and so does the hint. Known issue, reported to INP: the very first press on the newly used device
   is ignored (press it again).
