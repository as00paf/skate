# GPL-81: skate control schemes (human test)

The full mapping is in `docs/controls.md`.

What changed:
- There are three schemes now: **Flick-it** (EA Skate), **Feet** (Session, Skater XL) and **Buttons** (THPS). They
  replace the four old ones.
- The keyboard plays the same in every scheme.
- The left stick no longer pushes, except in Buttons.
- The ollie button pops on release, and holding it longer pops higher.
- Flip buttons only flip in the air.
- In Flick-it, the manual is the half-pulled right stick.
- B is the brake.

**Create a new project** and open **MainScene**. A gamepad is needed for the gamepad half. An Xbox-layout pad (XInput)
gives the button names used here. Press Play.

Gamepad **B** still opens the pause menu as well as braking, until GUI-34 moves the pause to Start. To check the brake,
ride, press B and close the menu (Esc or B again): you will have slowed down. Use **Esc** to open the pause menu in the
steps below.

## Keyboard (pause menu: Input: Keyboard)

1. Walk onto the board and press **E**. The hint reads "W push · A/D steer · S brake · Space ollie (hold: higher) · …".
2. Hold **W**: you push and roll. Shift does nothing on the board. **A** / **D** steer. **S** brakes.
3. **Space**: pressing alone does nothing, and the ollie pops when you release it. Tap it for a small ollie. Hold it for
   about half a second before releasing for a higher one.
4. Tricks in the air:
   - Space (release), then **J + A**: kickflip.
   - **J + D**: heelflip.
   - **J + S**: shove-it.
   - **J + W**: 360 shove-it.

   Each lands with its name on the HUD. **J** on the ground does nothing.
5. While rolling, hold **Ctrl**: manual (W / S balance; W held as it starts: nose manual).
6. Hold **A** or **D** as you release Space: the skater spins.
7. Press Esc, then click **Controls** to go through **Feet** and **Buttons**. In each, steps 1–6 work the same on the
   keyboard, and the hint stays the same.
8. **E** gets off.

## Gamepad, Flick-it (pause menu: Input: Gamepad, Controls: Flick-it)

1. **Y** on the board. The hint reads "A push · left stick steer · B brake · right stick back, then flick …".
2. Hold **A**: you push. Pushing the left stick forward does **not** push. The left stick steers. **B** brakes (and
   opens the pause menu until GUI-34).
3. Right stick **back, then flick up**: ollie. Back, then up-left: kickflip. Back, then up-right: heelflip. Back, then
   a half circle round to the top: shove-it. A full circle: 360 shove-it.
4. While rolling, hold the right stick **about half way back** for a moment: manual. **Half way forward**: nose manual.
   Balance it with the left stick. Let the right stick go and the manual ends.
5. From the manual, pull the right stick all the way back, then flick it up: you pop out of the manual.

## Gamepad, Feet (Controls: Feet)

1. The hint reads "A push · LT/RT turn · B brake · right stick down, then left stick up …".
2. **A** pushes. **LT** / **RT** turn. The left stick does not steer, push or brake.
3. Ollie: right stick down, then left stick up. Kickflip: up-left. Heelflip: up-right. Shove-its: right stick half or
   full circle.
4. **LB**: manual. Hold **LT** or **RT** as you pop: spin.

## Gamepad, Buttons (Controls: Buttons)

1. The hint reads "Left stick forward push · left stick steer (back: brake) · A ollie (hold: higher) · …".
2. Left stick forward pushes, and back brakes.
3. **A**: pressing alone does nothing, and the ollie pops on release. Holding it longer pops higher.
4. In the air: **X + left**: kickflip. **X + right**: heelflip. **X + down**: shove-it. **X + up**: 360 shove-it.
   **X** on the ground does nothing.
5. **LB**: manual. **Y** gets off.

## One device at a time

1. With **Input: Keyboard**, press A on the pad while riding: nothing happens.
2. With **Input: Gamepad**, W and Space do nothing.
3. With **Input: Auto**, the hint follows the device you touched last.
